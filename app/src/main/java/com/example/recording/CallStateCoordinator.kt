package com.example.recording

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection

/**
 * Coordinates call-state transitions from both [PhoneStateReceiver] and [CallMonitorService]
 * so calls placed or received via the device's default Phone app are recorded once per call.
 */
object CallStateCoordinator {
  private const val TAG = "CallStateCoord"
  private const val DEDUPE_WINDOW_MS = 1_500L

  private val lock = Any()
  @Volatile private var activeCallTriggeredRecording: Boolean = false
  @Volatile private var lastSeenDirection: CallDirection? = null
  @Volatile private var lastOffhookAtElapsedMs: Long = 0L

  fun handleTelephonyState(context: Context, state: Int, source: String) {
    when (state) {
      TelephonyManager.CALL_STATE_RINGING -> onRinging()
      TelephonyManager.CALL_STATE_OFFHOOK -> onOffhook(context, source)
      TelephonyManager.CALL_STATE_IDLE -> onIdle(context, source)
    }
  }

  fun onRinging() {
    synchronized(lock) {
      lastSeenDirection = CallDirection.INCOMING
    }
  }

  fun onOffhook(context: Context, source: String) {
    val appCtx = context.applicationContext
    val prefs = LocalPrefsStore(appCtx)
    if (!prefs.autoRecordCalls) return

    val hasAudio =
      ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasAudio) return

    val phoneNumber: String
    val contactName: String
    val direction: CallDirection

    synchronized(lock) {
      val now = SystemClock.elapsedRealtime()
      if (activeCallTriggeredRecording || RecorderStateHolder.state.value.activeRecording) {
        return
      }
      if (now - lastOffhookAtElapsedMs < DEDUPE_WINDOW_MS) {
        return
      }
      lastOffhookAtElapsedMs = now

      val recentDial = prefs.consumeRecentDialIfFresh()
      val screenedCall = prefs.consumeDefaultCallDetails()
      val inferredDirection =
        when {
          recentDial != null -> CallDirection.OUTGOING
          screenedCall != null && screenedCall.second.isNotBlank() ->
            CallDirection.safeValueOf(screenedCall.second)
          lastSeenDirection != null -> lastSeenDirection!!
          else -> CallDirection.OUTGOING
        }

      phoneNumber =
        when {
          recentDial != null -> recentDial.first
          screenedCall != null && screenedCall.first.isNotBlank() -> screenedCall.first
          inferredDirection == CallDirection.INCOMING -> "ইনকামিং কল"
          else -> "ডিফল্ট কল"
        }
      contactName = recentDial?.second.orEmpty()
      direction = inferredDirection
      lastSeenDirection = null
      activeCallTriggeredRecording = true
    }

    Log.d(TAG, "Starting auto call recording via $source: $phoneNumber ($direction)")
    CallRecorderService.startRecording(
      context = appCtx,
      phoneNumber = phoneNumber,
      contactName = contactName,
      direction = direction,
    )
  }

  fun onIdle(context: Context, source: String) {
    val shouldStop: Boolean
    synchronized(lock) {
      lastSeenDirection = null
      shouldStop = activeCallTriggeredRecording || RecorderStateHolder.state.value.activeRecording
      activeCallTriggeredRecording = false
    }
    if (shouldStop) {
      Log.d(TAG, "Stopping call recording on IDLE via $source")
      CallRecorderService.stopRecording(context.applicationContext)
    }
  }
}
