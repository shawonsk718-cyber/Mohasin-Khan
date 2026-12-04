package com.example.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import com.example.model.MusicTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AudioPlaybackState(
    val currentTrack: MusicTrack? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isLooping: Boolean = false,
    val errorMessage: String? = null
)

object MusicPlayerEngine {
    private const val TAG = "MusicPlayerEngine"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private var currentPlaylist: List<MusicTrack> = emptyList()

    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    fun updatePlaylist(tracks: List<MusicTrack>) {
        currentPlaylist = tracks.filter { it.active }
    }

    fun playTrack(track: MusicTrack, playlist: List<MusicTrack> = currentPlaylist) {
        if (playlist.isNotEmpty()) {
            currentPlaylist = playlist.filter { it.active }
        }
        val activeState = _state.value
        if (activeState.currentTrack?.id == track.id && mediaPlayer != null && !activeState.isBuffering) {
            togglePlayPause()
            return
        }
        releasePlayer()
        _state.update {
            it.copy(
                currentTrack = track,
                isPlaying = false,
                isBuffering = true,
                positionMs = 0L,
                durationMs = 0L,
                errorMessage = null
            )
        }

        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                isLooping = _state.value.isLooping
                setDataSource(track.streamUrl)
                setOnPreparedListener { mp ->
                    mp.start()
                    _state.update {
                        it.copy(
                            isPlaying = true,
                            isBuffering = false,
                            durationMs = mp.duration.takeIf { d -> d > 0 }?.toLong() ?: 0L,
                            errorMessage = null
                        )
                    }
                    startProgressTicker()
                }
                setOnCompletionListener {
                    if (!_state.value.isLooping) {
                        val playedNext = playNextInternal()
                        if (!playedNext) {
                            _state.update { it.copy(isPlaying = false, positionMs = 0L) }
                        }
                    }
                }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            errorMessage = "Unable to stream this audio URL."
                        )
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaPlayer", e)
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = e.localizedMessage ?: "Audio stream failed."
                )
            }
        }
    }

    fun togglePlayPause() {
        val player = mediaPlayer ?: run {
            val first = _state.value.currentTrack ?: currentPlaylist.firstOrNull()
            if (first != null) playTrack(first, currentPlaylist)
            return
        }
        if (_state.value.isBuffering) return
        try {
            if (player.isPlaying) {
                player.pause()
                _state.update { it.copy(isPlaying = false) }
            } else {
                player.start()
                _state.update { it.copy(isPlaying = true, errorMessage = null) }
                startProgressTicker()
            }
        } catch (e: Exception) {
            Log.w(TAG, "togglePlayPause failed", e)
        }
    }

    fun playNext() {
        playNextInternal()
    }

    private fun playNextInternal(): Boolean {
        val list = currentPlaylist
        if (list.isEmpty()) return false
        val currentId = _state.value.currentTrack?.id
        val idx = list.indexOfFirst { it.id == currentId }
        val nextTrack = if (idx == -1 || idx + 1 >= list.size) list.first() else list[idx + 1]
        playTrack(nextTrack, list)
        return true
    }

    fun playPrevious() {
        val list = currentPlaylist
        if (list.isEmpty()) return
        val currentId = _state.value.currentTrack?.id
        val idx = list.indexOfFirst { it.id == currentId }
        val prevTrack = if (idx <= 0) list.last() else list[idx - 1]
        playTrack(prevTrack, list)
    }

    fun seekTo(positionMs: Long) {
        val player = mediaPlayer ?: return
        if (_state.value.isBuffering) return
        try {
            player.seekTo(positionMs.toInt().coerceAtLeast(0))
            _state.update { it.copy(positionMs = positionMs) }
        } catch (e: Exception) {
            Log.w(TAG, "seekTo failed", e)
        }
    }

    fun toggleLoop() {
        val nextLoop = !_state.value.isLooping
        try {
            mediaPlayer?.isLooping = nextLoop
        } catch (_: Exception) {
        }
        _state.update { it.copy(isLooping = nextLoop) }
    }

    fun stop() {
        releasePlayer()
        _state.value = AudioPlaybackState()
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val player = mediaPlayer
                if (player != null && _state.value.isPlaying) {
                    try {
                        val pos = player.currentPosition.toLong().coerceAtLeast(0L)
                        val dur = player.duration.takeIf { d -> d > 0 }?.toLong() ?: _state.value.durationMs
                        _state.update { it.copy(positionMs = pos, durationMs = dur) }
                    } catch (_: Exception) {
                    }
                }
                delay(450L)
            }
        }
    }

    private fun releasePlayer() {
        progressJob?.cancel()
        progressJob = null
        try {
            mediaPlayer?.reset()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }
}
