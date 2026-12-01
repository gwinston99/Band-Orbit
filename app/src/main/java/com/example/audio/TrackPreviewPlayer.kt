package com.example.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import com.example.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AudioPlaybackState(
  val currentTrack: Track? = null,
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val progress: Float = 0f,
  val errorMessage: String? = null,
)

class TrackPreviewPlayer(
  private val scope: CoroutineScope,
) {
  private val _state = MutableStateFlow(AudioPlaybackState())
  val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

  private var mediaPlayer: MediaPlayer? = null
  private var progressJob: Job? = null

  fun togglePlay(track: Track) {
    val previewUrl = track.previewUrl
    if (previewUrl.isNullOrBlank()) {
      _state.update { it.copy(errorMessage = "No 30s preview available for ${track.title}") }
      return
    }

    val current = _state.value
    if (current.currentTrack?.id == track.id && mediaPlayer != null) {
      if (current.isPlaying) {
        runCatching { mediaPlayer?.pause() }
        progressJob?.cancel()
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
      } else if (!current.isBuffering) {
        runCatching { mediaPlayer?.start() }
        _state.update { it.copy(isPlaying = true, errorMessage = null) }
        startProgressTicker()
      }
      return
    }

    playFresh(track, previewUrl)
  }

  private fun playFresh(track: Track, previewUrl: String) {
    releasePlayer()
    _state.value = AudioPlaybackState(
      currentTrack = track,
      isPlaying = false,
      isBuffering = true,
      progress = 0f,
      errorMessage = null,
    )

    try {
      val player = MediaPlayer().apply {
        setAudioAttributes(
          AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build()
        )
        setDataSource(previewUrl)
        setOnPreparedListener { mp ->
          mp.start()
          _state.update { it.copy(isPlaying = true, isBuffering = false, errorMessage = null) }
          startProgressTicker()
        }
        setOnCompletionListener {
          progressJob?.cancel()
          _state.update { it.copy(isPlaying = false, isBuffering = false, progress = 1f) }
        }
        setOnErrorListener { _, _, _ ->
          progressJob?.cancel()
          _state.update {
            it.copy(
              isPlaying = false,
              isBuffering = false,
              errorMessage = "Could not stream preview",
            )
          }
          true
        }
        prepareAsync()
      }
      mediaPlayer = player
    } catch (e: Exception) {
      _state.update {
        it.copy(
          isPlaying = false,
          isBuffering = false,
          errorMessage = "Preview playback failed",
        )
      }
    }
  }

  private fun startProgressTicker() {
    progressJob?.cancel()
    progressJob = scope.launch {
      while (isActive) {
        val player = mediaPlayer ?: break
        val ratio = runCatching {
          val duration = player.duration.coerceAtLeast(1)
          (player.currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        }.getOrDefault(0f)
        _state.update { it.copy(progress = ratio) }
        delay(150L)
      }
    }
  }

  fun stop() {
    releasePlayer()
    _state.value = AudioPlaybackState()
  }

  fun release() {
    releasePlayer()
  }

  private fun releasePlayer() {
    progressJob?.cancel()
    progressJob = null
    mediaPlayer?.let { player ->
      runCatching {
        if (player.isPlaying) player.stop()
        player.reset()
        player.release()
      }
    }
    mediaPlayer = null
  }
}
