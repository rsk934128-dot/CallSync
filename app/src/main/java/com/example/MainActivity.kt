package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.data.AppCheckInitializer
import com.example.model.CallDirection
import com.example.recording.CallRecorderService
import com.example.ui.AuthenticatedCallSyncShell
import com.example.ui.auth.AuthScreen
import com.example.ui.theme.CallSyncTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    AppCheckInitializer.configureAppCheck(this, intent)
    enableEdgeToEdge()
    handleAutoStartIntent(intent)
    setContent {
      CallSyncTheme {
        AppRoot()
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleAutoStartIntent(intent)
  }

  private fun handleAutoStartIntent(intent: Intent?) {
    if (intent?.getBooleanExtra(CallRecorderService.EXTRA_AUTO_START_FROM_NOTIF, false) == true) {
      intent.removeExtra(CallRecorderService.EXTRA_AUTO_START_FROM_NOTIF)
      val phone = intent.getStringExtra(CallRecorderService.EXTRA_PHONE_NUMBER).orEmpty().ifBlank { "ডিফল্ট কল" }
      val name = intent.getStringExtra(CallRecorderService.EXTRA_CONTACT_NAME).orEmpty()
      val dir = CallDirection.safeValueOf(intent.getStringExtra(CallRecorderService.EXTRA_CALL_DIRECTION))
      CallRecorderService.startRecording(this, phone, name, dir)
    }
  }
}

@Composable
fun AppRoot() {
  var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

  DisposableEffect(Unit) {
    val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
    Firebase.auth.addAuthStateListener(listener)
    onDispose { Firebase.auth.removeAuthStateListener(listener) }
  }

  val user = currentUser
  if (user == null) {
    AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
  } else {
    key(user.uid) {
      AuthenticatedCallSyncShell(currentUser = user)
    }
  }
}
