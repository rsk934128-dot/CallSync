package com.example.recording

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection

class PhoneStateReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

    val prefs = LocalPrefsStore(context)
    if (!prefs.autoRecordCalls) return

    val hasAudio =
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasAudio) return

    val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
    when (stateStr) {
      TelephonyManager.EXTRA_STATE_RINGING -> {
        lastSeenDirection = CallDirection.INCOMING
      }
      TelephonyManager.EXTRA_STATE_OFFHOOK -> {
        val recentDial = prefs.consumeRecentDialIfFresh()
        val phoneNumber = recentDial?.first ?: "মোবাইল কল"
        val contactName = recentDial?.second ?: ""
        val direction =
          if (recentDial != null) CallDirection.OUTGOING
          else lastSeenDirection ?: CallDirection.INCOMING
        lastSeenDirection = null
        activeCallTriggeredRecording = true
        CallRecorderService.startRecording(
          context = context,
          phoneNumber = phoneNumber,
          contactName = contactName,
          direction = direction,
        )
      }
      TelephonyManager.EXTRA_STATE_IDLE -> {
        lastSeenDirection = null
        if (activeCallTriggeredRecording) {
          activeCallTriggeredRecording = false
          CallRecorderService.stopRecording(context)
        }
      }
    }
  }

  companion object {
    @Volatile private var activeCallTriggeredRecording: Boolean = false
    @Volatile private var lastSeenDirection: CallDirection? = null
  }
}
