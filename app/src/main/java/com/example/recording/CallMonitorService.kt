package com.example.recording

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LocalPrefsStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Persistent lightweight call-monitor foreground service so TelephonyCallback / PhoneStateListener
 * reliably catches incoming and outgoing calls initiated from the default Calling app.
 */
class CallMonitorService : Service() {

  private var telephonyManager: TelephonyManager? = null
  private var modernCallback: Any? = null
  @Suppress("DEPRECATION")
  private var legacyListener: PhoneStateListener? = null
  private var isListening = false
  private var remoteSyncListener: ListenerRegistration? = null
  private var remoteSyncUid: String? = null

  override fun onCreate() {
    super.onCreate()
    ensureMonitorChannel()
    telephonyManager = getSystemService(TelephonyManager::class.java)
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP_MONITOR) {
      unregisterPhoneListener()
      RecorderStateHolder.setMonitorActive(false)
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return START_NOT_STICKY
    }

    val prefs = LocalPrefsStore(this)
    val hasPhone =
      ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) ==
        PackageManager.PERMISSION_GRANTED
    val hasAudio =
      ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    if (!prefs.autoRecordCalls || !hasPhone || !hasAudio) {
      RecorderStateHolder.setMonitorActive(false)
      stopSelf()
      return START_NOT_STICKY
    }

    try {
      val notification = buildMonitorNotification()
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startForeground(
          MONITOR_NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
      } else {
        startForeground(MONITOR_NOTIFICATION_ID, notification)
      }
    } catch (e: Exception) {
      Log.w(TAG, "Unable to enter foreground for CallMonitorService: ${e.message}")
      RecorderStateHolder.setMonitorActive(false)
      stopSelf()
      return START_NOT_STICKY
    }

    registerPhoneListener()
    ensureRemoteSyncListener()
    RecorderStateHolder.setMonitorActive(true)
    return START_STICKY
  }

  private fun registerPhoneListener() {
    if (isListening) return
    val tm = telephonyManager ?: return
    val hasPhone =
      ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasPhone) return

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        registerModernCallback(tm)
      } else {
        registerLegacyListener(tm)
      }
      isListening = true
    } catch (e: SecurityException) {
      Log.w(TAG, "Missing READ_PHONE_STATE for telephony listener: ${e.message}")
    } catch (e: Exception) {
      Log.w(TAG, "Failed registering telephony listener: ${e.message}")
    }
  }

  @RequiresApi(Build.VERSION_CODES.S)
  private fun registerModernCallback(tm: TelephonyManager) {
    val cb =
      object : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
          CallStateCoordinator.handleTelephonyState(this@CallMonitorService, state, "TelephonyCallback")
        }
      }
    tm.registerTelephonyCallback(mainExecutor, cb)
    modernCallback = cb
  }

  @Suppress("DEPRECATION")
  private fun registerLegacyListener(tm: TelephonyManager) {
    val listener =
      object : PhoneStateListener() {
        @Deprecated("Deprecated in Java")
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
          CallStateCoordinator.handleTelephonyState(
            this@CallMonitorService,
            state,
            "PhoneStateListener",
          )
        }
      }
    tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
    legacyListener = listener
  }

  private fun unregisterPhoneListener() {
    if (!isListening) return
    val tm = telephonyManager ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (modernCallback as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
        modernCallback = null
      } else {
        @Suppress("DEPRECATION")
        legacyListener?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
        legacyListener = null
      }
    } catch (_: Exception) {}
    isListening = false
  }

  private fun ensureMonitorChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      val channel =
        NotificationChannel(
          MONITOR_CHANNEL_ID,
          getString(R.string.notification_monitor_channel_name),
          NotificationManager.IMPORTANCE_MIN,
        ).apply {
          description = getString(R.string.notification_monitor_channel_desc)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun buildMonitorNotification(): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        10,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    return NotificationCompat.Builder(this, MONITOR_CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_btn_speak_now)
      .setContentTitle(getString(R.string.notification_monitor_title))
      .setContentText(getString(R.string.notification_monitor_text))
      .setOngoing(true)
      .setPriority(NotificationCompat.PRIORITY_MIN)
      .setContentIntent(openIntent)
      .build()
  }

  private fun ensureRemoteSyncListener() {
    val uid =
      try {
        Firebase.auth.currentUser?.uid
      } catch (_: Exception) {
        null
      } ?: return
    if (remoteSyncListener != null && remoteSyncUid == uid) return
    remoteSyncListener?.remove()
    remoteSyncUid = uid
    try {
      val dbId = getString(R.string.firestore_database_id)
      val db = FirebaseFirestore.getInstance(dbId)
      remoteSyncListener =
        db.collection("users").document(uid).addSnapshotListener { snap, err ->
          if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
          val nonce = snap.getLong("remoteSyncNonce") ?: 0L
          if (nonce > 0L) {
            DeviceCallFolderImporter.handleRemoteSyncRequestIfNeeded(applicationContext, nonce)
          }
        }
    } catch (e: Exception) {
      Log.w(TAG, "Unable to register remote sync listener: ${e.message}")
    }
  }

  override fun onDestroy() {
    unregisterPhoneListener()
    remoteSyncListener?.remove()
    remoteSyncListener = null
    remoteSyncUid = null
    RecorderStateHolder.setMonitorActive(false)
    super.onDestroy()
  }

  companion object {
    private const val TAG = "CallMonitorService"
    private const val MONITOR_CHANNEL_ID = "callsync_monitor_channel"
    private const val MONITOR_NOTIFICATION_ID = 4011
    private const val ACTION_START_MONITOR = "com.example.recording.ACTION_START_MONITOR"
    private const val ACTION_STOP_MONITOR = "com.example.recording.ACTION_STOP_MONITOR"

    fun start(context: Context) {
      val appCtx = context.applicationContext
      val prefs = LocalPrefsStore(appCtx)
      if (!prefs.autoRecordCalls) return
      val hasPhone =
        ContextCompat.checkSelfPermission(appCtx, Manifest.permission.READ_PHONE_STATE) ==
          PackageManager.PERMISSION_GRANTED
      val hasAudio =
        ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED
      if (!hasPhone || !hasAudio) return

      val intent = Intent(appCtx, CallMonitorService::class.java).apply { action = ACTION_START_MONITOR }
      try {
        ContextCompat.startForegroundService(appCtx, intent)
      } catch (e: Exception) {
        Log.w(TAG, "Cannot start CallMonitorService from current state: ${e.message}")
      }
    }

    fun stop(context: Context) {
      val appCtx = context.applicationContext
      try {
        appCtx.stopService(Intent(appCtx, CallMonitorService::class.java))
      } catch (_: Exception) {}
      RecorderStateHolder.setMonitorActive(false)
    }
  }
}
