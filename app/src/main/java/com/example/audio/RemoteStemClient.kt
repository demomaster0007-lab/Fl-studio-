package com.example.audio

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Optional HTTP client for an external user-hosted Demucs / neural stem separation server.
 * Expected JSON response: { "stems": { "vocals": "<base64 wav>", "drums": "<base64 wav>", ... } }
 * By default PulseRack separates stems fully offline on-device via STFT + HPSS + Wiener soft-masking.
 */
object RemoteStemClient {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    suspend fun separateViaExternalDemucsServer(
        serverUrl: String,
        wavFile: File,
        mode: StemSeparationMode,
        targetSampleRate: Int,
        outputDir: File,
        onProgress: (Float, String) -> Unit
    ): StemSeparationReport = withContext(Dispatchers.IO) {
        val cleanUrl = serverUrl.trim().trimEnd('/')
        require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            "Enter a valid http:// or https:// Demucs endpoint URL"
        }
        require(wavFile.exists()) { "Source WAV file not found" }

        onProgress(0.15f, "Uploading audio to external Demucs server...")
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("mode", mode.name)
            .addFormDataPart(
                "audio",
                wavFile.name,
                wavFile.asRequestBody("audio/wav".toMediaType())
            )
            .build()

        val req = Request.Builder()
            .url(cleanUrl)
            .post(body)
            .build()

        val respBody = client.newCall(req).execute().use { resp ->
            coroutineContext.ensureActive()
            if (!resp.isSuccessful) {
                error("Remote stem server returned HTTP ${resp.code}: ${resp.message}")
            }
            resp.body?.string() ?: error("Empty response from remote stem server")
        }

        onProgress(0.75f, "Decoding separated stems...")
        val json = JSONObject(respBody)
        val stemsObj = json.optJSONObject("stems")
            ?: error("Response JSON missing 'stems' object")

        val results = ArrayList<SeparatedStemResult>()
        val keys = stemsObj.keys()
        var idx = 0
        outputDir.mkdirs()
        while (keys.hasNext()) {
            coroutineContext.ensureActive()
            val stemKey = keys.next()
            val b64 = stemsObj.getString(stemKey)
            val wavBytes = Base64.decode(b64, Base64.DEFAULT)
            val decoded = AudioCodecUtil.parseWavBytes(wavBytes, targetSampleRate)
                ?: continue
            val displayName = stemKey.replaceFirstChar { it.uppercase() }
            val outFile = File(outputDir, "demucs_${stemKey}_${System.currentTimeMillis()}_${idx++}.wav")
            AudioCodecUtil.writeMonoWav(outFile, decoded.samplesMono, targetSampleRate)
            results.add(
                SeparatedStemResult(
                    stemName = displayName,
                    samplesMono = decoded.samplesMono,
                    peaks = decoded.waveformPeaks,
                    outputFile = outFile
                )
            )
        }
        require(results.isNotEmpty()) { "No valid WAV stems returned by server" }
        onProgress(1.0f, "Remote Demucs separation complete")
        StemSeparationReport(
            mode = mode,
            engineUsed = "External Demucs Server ($cleanUrl)",
            stems = results,
            sampleRate = targetSampleRate,
            durationSec = results.first().samplesMono.size.toFloat() / targetSampleRate
        )
    }
}
