package com.example.recording

import android.media.MediaPlayer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackState(
  val activeRecordingId: String? = null,
  val playing: Boolean = false,
  val positionMs: Int = 0,
  val durationMs: Int = 0,
  val error: String? = null,
)

class AudioPlaybackManager(private val scope: CoroutineScope) {
  private var player: MediaPlayer? = null
  private var progressJob: Job? = null

  private val _state = MutableStateFlow(PlaybackState())
  val state: StateFlow<PlaybackState> = _state.asStateFlow()

  fun togglePlay(recordingId: String, filePath: String) {
    val current = _state.value
    if (current.activeRecordingId == recordingId && player != null) {
      val mp = player ?: return
      if (mp.isPlaying) {
        mp.pause()
        progressJob?.cancel()
        _state.value = current.copy(playing = false, positionMs = mp.currentPosition)
      } else {
        mp.start()
        startProgressLoop()
        _state.value = current.copy(playing = true)
      }
      return
    }

    stop()
    val file = File(filePath)
    if (!file.exists() || file.length() <= 0L) {
      _state.value =
        PlaybackState(
          activeRecordingId = recordingId,
          playing = false,
          error = "এই ডিভাইসে অডিও ফাইলটি সংরক্ষিত নেই",
        )
      return
    }

    try {
      val mp =
        MediaPlayer().apply {
          setDataSource(file.absolutePath)
          prepare()
          setOnCompletionListener {
            progressJob?.cancel()
            _state.value =
              PlaybackState(
                activeRecordingId = null,
                playing = false,
                positionMs = 0,
                durationMs = 0,
              )
            releasePlayerOnly()
          }
          start()
        }
      player = mp
      _state.value =
        PlaybackState(
          activeRecordingId = recordingId,
          playing = true,
          positionMs = 0,
          durationMs = mp.duration.coerceAtLeast(1),
        )
      startProgressLoop()
    } catch (e: Exception) {
      releasePlayerOnly()
      _state.value =
        PlaybackState(
          activeRecordingId = recordingId,
          playing = false,
          error = e.localizedMessage ?: "অডিও চালু করা যায়নি",
        )
    }
  }

  fun seekTo(positionMs: Int) {
    val mp = player ?: return
    val clamped = positionMs.coerceIn(0, mp.duration.coerceAtLeast(0))
    mp.seekTo(clamped)
    _state.value = _state.value.copy(positionMs = clamped)
  }

  fun stop() {
    progressJob?.cancel()
    releasePlayerOnly()
    _state.value = PlaybackState()
  }

  private fun startProgressLoop() {
    progressJob?.cancel()
    progressJob =
      scope.launch(Dispatchers.Main) {
        while (isActive) {
          val mp = player ?: break
          if (mp.isPlaying) {
            _state.value =
              _state.value.copy(
                positionMs = mp.currentPosition,
                durationMs = mp.duration.coerceAtLeast(1),
                playing = true,
              )
          }
          delay(200L)
        }
      }
  }

  private fun releasePlayerOnly() {
    try {
      player?.stop()
    } catch (_: Exception) {}
    try {
      player?.release()
    } catch (_: Exception) {}
    player = null
  }
}
