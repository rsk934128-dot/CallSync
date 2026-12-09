package com.example.recording

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection

class PhoneStateReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

    val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
    @Suppress("DEPRECATION")
    val legacyIncomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty().trim()

    when (stateStr) {
      TelephonyManager.EXTRA_STATE_RINGING -> {
        if (legacyIncomingNumber.isNotBlank()) {
          val resolvedName = CallDetailsResolver.resolveContactName(context, legacyIncomingNumber)
          LocalPrefsStore(context).saveDefaultCallDetails(
            phoneNumber = legacyIncomingNumber,
            directionName = CallDirection.INCOMING.name,
            contactName = resolvedName,
          )
          CallStateCoordinator.onRinging(legacyIncomingNumber, resolvedName)
        } else {
          CallStateCoordinator.onRinging()
        }
      }
      TelephonyManager.EXTRA_STATE_OFFHOOK -> {
        CallStateCoordinator.onOffhook(context, "PhoneStateReceiver")
      }
      TelephonyManager.EXTRA_STATE_IDLE -> {
        CallStateCoordinator.onIdle(context, "PhoneStateReceiver")
      }
    }
  }
}
