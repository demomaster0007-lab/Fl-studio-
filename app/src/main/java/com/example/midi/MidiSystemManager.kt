package com.example.midi

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MidiDeviceDescriptor(
    val id: Int,
    val name: String,
    val manufacturer: String,
    val isBluetooth: Boolean,
    val hasOutputFromDevice: Boolean, // sends notes into DAW
    val hasInputToDevice: Boolean,    // receives notes from DAW
    val connected: Boolean
)

data class MidiEventLog(
    val timestampMs: Long,
    val summary: String
)

class MidiSystemManager(private val context: Context) {

    private val midiManager: MidiManager? =
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI)) {
            context.getSystemService(Context.MIDI_SERVICE) as? MidiManager
        } else null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val openDevices = HashMap<Int, MidiDevice>()
    private val openInputPorts = HashMap<Int, MidiInputPort>()
    private val openOutputPorts = HashMap<Int, MidiOutputPort>()

    private val _devices = MutableStateFlow<List<MidiDeviceDescriptor>>(emptyList())
    val devices: StateFlow<List<MidiDeviceDescriptor>> = _devices.asStateFlow()

    private val _lastCcReceived = MutableStateFlow<Int?>(null)
    val lastCcReceived: StateFlow<Int?> = _lastCcReceived.asStateFlow()

    private val _eventLogs = MutableStateFlow<List<MidiEventLog>>(emptyList())
    val eventLogs: StateFlow<List<MidiEventLog>> = _eventLogs.asStateFlow()

    private val _midiSupported = MutableStateFlow(midiManager != null)
    val midiSupported: StateFlow<Boolean> = _midiSupported.asStateFlow()

    var onNoteOn: ((channel: Int, note: Int, velocity: Float) -> Unit)? = null
    var onNoteOff: ((channel: Int, note: Int) -> Unit)? = null
    var onControlChange: ((channel: Int, cc: Int, valueNorm: Float) -> Unit)? = null

    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(device: MidiDeviceInfo) {
            refreshDevices()
            // Auto-connect USB MIDI controllers
            if (device.type == MidiDeviceInfo.TYPE_USB) {
                connectDevice(device)
            }
        }

        override fun onDeviceRemoved(device: MidiDeviceInfo) {
            closeDevice(device.id)
            refreshDevices()
        }
    }

    fun start() {
        val mm = midiManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mm.registerDeviceCallback(MidiManager.TRANSPORT_MIDI_BYTE_STREAM, { it.run() }, deviceCallback)
        } else {
            @Suppress("DEPRECATION")
            mm.registerDeviceCallback(deviceCallback, mainHandler)
        }
        refreshDevices()
    }

    fun stop() {
        val mm = midiManager ?: return
        try {
            mm.unregisterDeviceCallback(deviceCallback)
        } catch (_: Throwable) {}
        openDevices.keys.toList().forEach { closeDevice(it) }
    }

    fun refreshDevices() {
        val mm = midiManager ?: run {
            _devices.value = emptyList()
            return
        }
        val infos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mm.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).toList()
        } else {
            @Suppress("DEPRECATION")
            mm.devices.toList()
        }
        _devices.value = infos.map { info ->
            val props = info.properties
            val name = props.getString(MidiDeviceInfo.PROPERTY_NAME)
                ?: props.getString(MidiDeviceInfo.PROPERTY_PRODUCT)
                ?: "MIDI Device #${info.id}"
            val mfg = props.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER) ?: "Generic"
            MidiDeviceDescriptor(
                id = info.id,
                name = name,
                manufacturer = mfg,
                isBluetooth = info.type == MidiDeviceInfo.TYPE_BLUETOOTH,
                hasOutputFromDevice = info.outputPortCount > 0,
                hasInputToDevice = info.inputPortCount > 0,
                connected = openDevices.containsKey(info.id)
            )
        }
    }

    fun connectDeviceById(deviceId: Int) {
        val mm = midiManager ?: return
        val infos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mm.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM)
        } else {
            @Suppress("DEPRECATION")
            mm.devices.toSet()
        }
        infos.find { it.id == deviceId }?.let { connectDevice(it) }
    }

    fun connectBluetoothMidiDevice(btDevice: BluetoothDevice) {
        val mm = midiManager ?: return
        mm.openBluetoothDevice(btDevice, { dev ->
            if (dev != null) {
                attachOpenedDevice(dev)
                logEvent("Connected BT MIDI: ${btDevice.address}")
            }
        }, mainHandler)
    }

    fun getPairedBluetoothDevices(): List<BluetoothDevice> {
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter? = bm?.adapter
            adapter?.bondedDevices?.toList() ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    private fun connectDevice(info: MidiDeviceInfo) {
        val mm = midiManager ?: return
        mm.openDevice(info, { device ->
            if (device != null) {
                attachOpenedDevice(device)
                val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "Device ${info.id}"
                logEvent("Connected MIDI: $name")
            }
        }, mainHandler)
    }

    private fun attachOpenedDevice(device: MidiDevice) {
        val info = device.info
        openDevices[info.id] = device
        if (info.outputPortCount > 0) {
            val outPort = device.openOutputPort(0)
            if (outPort != null) {
                outPort.connect(object : MidiReceiver() {
                    override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                        parseMidiMessage(msg, offset, count)
                    }
                })
                openOutputPorts[info.id] = outPort
            }
        }
        if (info.inputPortCount > 0) {
            val inPort = device.openInputPort(0)
            if (inPort != null) {
                openInputPorts[info.id] = inPort
            }
        }
        refreshDevices()
    }

    fun closeDevice(deviceId: Int) {
        try { openInputPorts.remove(deviceId)?.close() } catch (_: Throwable) {}
        try { openOutputPorts.remove(deviceId)?.close() } catch (_: Throwable) {}
        try { openDevices.remove(deviceId)?.close() } catch (_: Throwable) {}
        refreshDevices()
    }

    fun sendMidiNoteOut(channel: Int, note: Int, velocity: Int, noteOn: Boolean) {
        val status = ((if (noteOn) 0x90 else 0x80) or (channel and 0x0F)).toByte()
        val msg = byteArrayOf(status, (note and 0x7F).toByte(), (velocity and 0x7F).toByte())
        for (port in openInputPorts.values) {
            try {
                port.send(msg, 0, 3)
            } catch (_: Throwable) {}
        }
    }

    private fun parseMidiMessage(data: ByteArray, offset: Int, count: Int) {
        var i = offset
        val end = offset + count
        while (i < end) {
            val status = data[i].toInt() and 0xFF
            val cmd = status and 0xF0
            val ch = status and 0x0F
            when (cmd) {
                0x90 -> {
                    if (i + 2 < end) {
                        val note = data[i + 1].toInt() and 0x7F
                        val vel = data[i + 2].toInt() and 0x7F
                        if (vel > 0) {
                            onNoteOn?.invoke(ch, note, vel / 127f)
                            logEvent("Note On ch${ch + 1} #$note vel=$vel")
                        } else {
                            onNoteOff?.invoke(ch, note)
                        }
                        i += 3
                    } else break
                }
                0x80 -> {
                    if (i + 2 < end) {
                        val note = data[i + 1].toInt() and 0x7F
                        onNoteOff?.invoke(ch, note)
                        i += 3
                    } else break
                }
                0xB0 -> {
                    if (i + 2 < end) {
                        val cc = data[i + 1].toInt() and 0x7F
                        val val7 = data[i + 2].toInt() and 0x7F
                        _lastCcReceived.value = cc
                        onControlChange?.invoke(ch, cc, val7 / 127f)
                        logEvent("CC #$cc = $val7")
                        i += 3
                    } else break
                }
                else -> i++
            }
        }
    }

    private fun logEvent(text: String) {
        val next = listOf(MidiEventLog(System.currentTimeMillis(), text)) + _eventLogs.value.take(19)
        _eventLogs.value = next
    }
}
