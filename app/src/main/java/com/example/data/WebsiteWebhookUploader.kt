package com.example.data

import android.os.Build
import com.example.model.CallRecording
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class UploadOutcome(
  val success: Boolean,
  val httpCode: Int,
  val message: String,
  val durationMs: Long,
  val blobUrl: String = "",
)

class WebsiteWebhookUploader(
  private val client: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .writeTimeout(60, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .build()
) {

  suspend fun uploadRecording(
    file: File,
    recording: CallRecording,
    recordingId: String,
    webhookUrl: String,
    authToken: String,
  ): UploadOutcome =
    withContext(Dispatchers.IO) {
      val trimmedUrl = webhookUrl.trim()
      if (!isValidHttpUrl(trimmedUrl)) {
        return@withContext UploadOutcome(
          success = false,
          httpCode = 0,
          message = "সঠিক https:// বা http:// ওয়েবসাইট URL প্রদান করুন",
          durationMs = 0L,
        )
      }
      if (!file.exists() || file.length() <= 0L) {
        return@withContext UploadOutcome(
          success = false,
          httpCode = 0,
          message = "অডিও ফাইল পাওয়া যায়নি",
          durationMs = 0L,
        )
      }

      val startNs = System.nanoTime()
      try {
        val audioMediaType =
          recording.audioMimeType.trim().ifBlank { "audio/mp4" }.toMediaType()
        val multipartBody =
          MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("recordingId", recordingId)
            .addFormDataPart("phoneNumber", recording.phoneNumber)
            .addFormDataPart("contactName", recording.contactName)
            .addFormDataPart("callDirection", recording.callDirection)
            .addFormDataPart("durationSeconds", recording.durationSeconds.toString())
            .addFormDataPart("fileSizeBytes", recording.fileSizeBytes.toString())
            .addFormDataPart("recordedAtEpochMs", System.currentTimeMillis().toString())
            .addFormDataPart("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}")
            .addFormDataPart("notes", recording.notes)
            .addFormDataPart(
              "audio",
              recording.fileName.ifBlank { file.name },
              file.asRequestBody(audioMediaType),
            )
            .build()

        val requestBuilder = Request.Builder().url(trimmedUrl).post(multipartBody)
        if (authToken.isNotBlank()) {
          requestBuilder.addHeader("Authorization", "Bearer ${authToken.trim()}")
        }
        requestBuilder.addHeader("X-CallSync-Source", "android-app")

        client.newCall(requestBuilder.build()).execute().use { response ->
          val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
          val rawBody = response.body?.string()?.trim().orEmpty()
          val parsedBlobUrl =
            try {
              if (response.isSuccessful && rawBody.startsWith("{")) {
                JSONObject(rawBody).optString("blobUrl", "").takeIf {
                  it.startsWith("https://") || it.startsWith("http://")
                } ?: ""
              } else {
                ""
              }
            } catch (_: Exception) {
              ""
            }
          val bodySnippet = rawBody.take(420)
          val msg =
            when {
              response.isSuccessful -> bodySnippet.ifBlank { "HTTP ${response.code} OK" }
              response.code == 413 ->
                "HTTP 413: ফাইল সাইজ সার্ভার সীমার (Vercel 4.5MB) চেয়ে বড়"
              else -> "HTTP ${response.code}: ${bodySnippet.ifBlank { response.message }}"
            }
          UploadOutcome(
            success = response.isSuccessful,
            httpCode = response.code,
            message = msg.take(480),
            durationMs = durationMs.coerceAtLeast(1L),
            blobUrl = parsedBlobUrl.take(1000),
          )
        }
      } catch (e: Exception) {
        val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
        UploadOutcome(
          success = false,
          httpCode = 0,
          message = (e.localizedMessage ?: "নেটওয়ার্ক ত্রুটি").take(480),
          durationMs = durationMs.coerceAtLeast(0L),
        )
      }
    }

  suspend fun testConnection(webhookUrl: String, authToken: String): UploadOutcome =
    withContext(Dispatchers.IO) {
      val trimmedUrl = webhookUrl.trim()
      if (!isValidHttpUrl(trimmedUrl)) {
        return@withContext UploadOutcome(
          success = false,
          httpCode = 0,
          message = "সঠিক https:// বা http:// ওয়েবসাইট URL দিন",
          durationMs = 0L,
        )
      }
      val startNs = System.nanoTime()
      try {
        val payload =
          JSONObject()
            .apply {
              put("event", "callsync_connection_test")
              put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
              put("timestamp", System.currentTimeMillis())
            }
            .toString()
        val requestBuilder =
          Request.Builder()
            .url(trimmedUrl)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
        if (authToken.isNotBlank()) {
          requestBuilder.addHeader("Authorization", "Bearer ${authToken.trim()}")
        }
        client.newCall(requestBuilder.build()).execute().use { response ->
          val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
          val snippet = response.body?.string()?.take(300)?.trim().orEmpty()
          UploadOutcome(
            success = response.isSuccessful,
            httpCode = response.code,
            message =
              if (response.isSuccessful) snippet.ifBlank { "সংযোগ সফল (HTTP ${response.code})" }
              else "HTTP ${response.code}: ${snippet.ifBlank { response.message }}",
            durationMs = durationMs.coerceAtLeast(1L),
          )
        }
      } catch (e: Exception) {
        val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
        UploadOutcome(
          success = false,
          httpCode = 0,
          message = (e.localizedMessage ?: "ওয়েবসাইটে সংযোগ করা যায়নি").take(480),
          durationMs = durationMs.coerceAtLeast(0L),
        )
      }
    }

  companion object {
    fun isValidHttpUrl(url: String): Boolean {
      val lower = url.trim().lowercase()
      return (lower.startsWith("https://") || lower.startsWith("http://")) && lower.length > 10
    }
  }
}
