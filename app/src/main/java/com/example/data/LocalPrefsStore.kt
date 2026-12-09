package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.AudioQuality

class LocalPrefsStore(context: Context) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  var autoRecordCalls: Boolean
    get() = prefs.getBoolean(KEY_AUTO_RECORD, true)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_RECORD, value).apply()

  var autoSpeakerDuringCall: Boolean
    get() = prefs.getBoolean(KEY_AUTO_SPEAKER, false)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_SPEAKER, value).apply()

  var autoUploadToWebsite: Boolean
    get() = prefs.getBoolean(KEY_AUTO_UPLOAD, true)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_UPLOAD, value).apply()

  var webhookUrl: String
    get() = prefs.getString(KEY_WEBHOOK_URL, "") ?: ""
    set(value) = prefs.edit().putString(KEY_WEBHOOK_URL, value).apply()

  var webhookAuthToken: String
    get() = prefs.getString(KEY_WEBHOOK_TOKEN, "") ?: ""
    set(value) = prefs.edit().putString(KEY_WEBHOOK_TOKEN, value).apply()

  var audioQuality: AudioQuality
    get() = AudioQuality.safeValueOf(prefs.getString(KEY_AUDIO_QUALITY, AudioQuality.HIGH.name))
    set(value) = prefs.edit().putString(KEY_AUDIO_QUALITY, value.name).apply()

  var pendingDialedNumber: String
    get() = prefs.getString(KEY_PENDING_NUMBER, "") ?: ""
    set(value) = prefs.edit().putString(KEY_PENDING_NUMBER, value).apply()

  var pendingDialedName: String
    get() = prefs.getString(KEY_PENDING_NAME, "") ?: ""
    set(value) = prefs.edit().putString(KEY_PENDING_NAME, value).apply()

  var pendingDialedTimestampMs: Long
    get() = prefs.getLong(KEY_PENDING_TIME, 0L)
    set(value) = prefs.edit().putLong(KEY_PENDING_TIME, value).apply()

  fun savePendingDial(number: String, contactName: String) {
    prefs
      .edit()
      .putString(KEY_PENDING_NUMBER, number.trim())
      .putString(KEY_PENDING_NAME, contactName.trim())
      .putLong(KEY_PENDING_TIME, System.currentTimeMillis())
      .apply()
  }

  fun consumeRecentDialIfFresh(maxAgeMs: Long = 120_000L): Pair<String, String>? {
    val ts = pendingDialedTimestampMs
    val num = pendingDialedNumber
    val name = pendingDialedName
    if (num.isBlank() || System.currentTimeMillis() - ts > maxAgeMs) return null
    prefs
      .edit()
      .remove(KEY_PENDING_NUMBER)
      .remove(KEY_PENDING_NAME)
      .remove(KEY_PENDING_TIME)
      .apply()
    return num to name
  }

  fun saveDefaultCallDetails(phoneNumber: String, directionName: String) {
    prefs
      .edit()
      .putString(KEY_SCREENED_NUMBER, phoneNumber.trim())
      .putString(KEY_SCREENED_DIRECTION, directionName)
      .putLong(KEY_SCREENED_TIME, System.currentTimeMillis())
      .apply()
  }

  fun consumeDefaultCallDetails(maxAgeMs: Long = 180_000L): Pair<String, String>? {
    val ts = prefs.getLong(KEY_SCREENED_TIME, 0L)
    if (System.currentTimeMillis() - ts > maxAgeMs) return null
    val num = prefs.getString(KEY_SCREENED_NUMBER, "").orEmpty()
    val dir = prefs.getString(KEY_SCREENED_DIRECTION, "").orEmpty()
    if (num.isBlank() && dir.isBlank()) return null
    prefs
      .edit()
      .remove(KEY_SCREENED_NUMBER)
      .remove(KEY_SCREENED_DIRECTION)
      .remove(KEY_SCREENED_TIME)
      .apply()
    return num to dir
  }

  companion object {
    private const val PREFS_NAME = "callsync_prefs"
    private const val KEY_AUTO_RECORD = "auto_record_calls"
    private const val KEY_AUTO_SPEAKER = "auto_speaker_during_call"
    private const val KEY_AUTO_UPLOAD = "auto_upload_website"
    private const val KEY_WEBHOOK_URL = "webhook_url"
    private const val KEY_WEBHOOK_TOKEN = "webhook_auth_token"
    private const val KEY_AUDIO_QUALITY = "audio_quality"
    private const val KEY_PENDING_NUMBER = "pending_dialed_number"
    private const val KEY_PENDING_NAME = "pending_dialed_name"
    private const val KEY_PENDING_TIME = "pending_dialed_time"
    private const val KEY_SCREENED_NUMBER = "screened_call_number"
    private const val KEY_SCREENED_DIRECTION = "screened_call_direction"
    private const val KEY_SCREENED_TIME = "screened_call_time"
  }
}
