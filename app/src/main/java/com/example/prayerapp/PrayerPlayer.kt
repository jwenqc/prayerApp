package com.example.prayerapp

import android.content.Context
import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

data class QueuedPrayer(val name: String, val audioName: String, val bell: Boolean, val text: String = "")
object PrayerPlayer {
    private var mediaPlayer: MediaPlayer? = null

    var currentName by mutableStateOf<String?>(null)
        private set
    var currentText by mutableStateOf("")
        private set
    var isPlaying by mutableStateOf(false)
        private set

    var onFinished: (() -> Unit)? = null
    var onStateChanged: (() -> Unit)? = null

    val queue = mutableStateListOf<QueuedPrayer>()
    var isBell by mutableStateOf(false)
        private set
    private var appContext: Context? = null

    fun isBusy(): Boolean = mediaPlayer != null
    fun position(): Int = try { mediaPlayer?.currentPosition ?: 0 } catch (e: Exception) { 0 }
    fun duration(): Int = try { mediaPlayer?.duration ?: 0 } catch (e: Exception) { 0 }
    fun seekTo(ms: Int) { try { mediaPlayer?.seekTo(ms) } catch (e: Exception) { } }

    private var focusRequest: AudioFocusRequest? = null
    private var pausedByFocus = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            // A call, alarm, or navigation prompt: pause now, resume when it ends
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (mediaPlayer != null && isPlaying) {
                    pausedByFocus = true
                    pause()
                }
            }
            // The interruption is over
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (pausedByFocus) resume()
            }
            // Another app took over (for example a music app): pause, and let the user decide
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByFocus = false
                pause()
            }
        }
    }

    private fun requestFocus(context: Context): Int {
        val am = context.getSystemService(AudioManager::class.java)
        val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
            .also { focusRequest = it }
        return am.requestAudioFocus(request)
    }

    private fun abandonFocus() {
        val request = focusRequest ?: return
        appContext?.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(request)
        pausedByFocus = false
    }
    private fun release() {
        mediaPlayer?.release()
        mediaPlayer = null
        currentName = null
        isPlaying = false
        isBell = false
        pausedByFocus = false
        currentText = ""
    }

    private fun createPlayer(context: Context, rawName: String): MediaPlayer? {
        val audioName = RosaryAudio.resolve(context, rawName)
        return try {
            if (AudioFiles.isCustom(audioName)) {
                val file = AudioFiles.fileFor(context, audioName)
                if (!file.exists()) return null
                val mp = MediaPlayer()
                try {
                    mp.setDataSource(file.absolutePath)
                    mp.prepare()
                    mp
                } catch (e: Exception) {
                    mp.release()
                    null
                }
            } else {
                val resId = context.resources.getIdentifier(
                    resolveAudio(audioName), "raw", context.packageName
                )
                if (resId == 0) null else MediaPlayer.create(context.applicationContext, resId)
            }
        } catch (e: Exception) {
            null
        }
    }

    // Shows which mystery is playing when the prayer is the Rosary
    fun displayName(name: String, audioName: String): String =
        if (audioName == "rosary") "Rosary - ${RosaryAudio.label(RosaryAudio.todaysSet())}" else name
    fun start(context: Context, name: String, audioName: String, text: String = ""): Boolean {
        val app = context.applicationContext
        appContext = app
        val mp = createPlayer(app, audioName) ?: return false
        release()
        mp.setOnCompletionListener { finishCurrent() }
        // If a call is in progress, the prayer waits (shown as paused) and starts when it ends
        val delayed = requestFocus(app) == AudioManager.AUDIOFOCUS_REQUEST_DELAYED
        if (delayed) pausedByFocus = true else mp.start()
        mediaPlayer = mp
        currentName = displayName(name, audioName)
        currentText = text
        isPlaying = !delayed
        return true
    }

    // Rings the church bell, then plays the prayer as soon as the bell ends
    fun startWithBell(context: Context, name: String, audioName: String, text: String = ""): Boolean {
        val app = context.applicationContext
        appContext = app
        val bell = createPlayer(app, "church_bell")
            ?: return start(app, name, audioName, text)
        val v = BellSettings.getVolume(app)
        bell.setVolume(v, v)
        release()
        bell.setOnCompletionListener {
            if (!start(app, name, audioName, text)) finishCurrent()
        }
        val delayed = requestFocus(app) == AudioManager.AUDIOFOCUS_REQUEST_DELAYED
        if (delayed) pausedByFocus = true else bell.start()
        mediaPlayer = bell
        currentName = displayName(name, audioName)
        currentText = text
        isPlaying = !delayed
        isBell = true
        return true
    }
    fun pause() {
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            mp.pause()
            isPlaying = false
            onStateChanged?.invoke()
        }
    }

    fun resume() {
        val mp = mediaPlayer ?: return
        if (!mp.isPlaying) {
            pausedByFocus = false
            appContext?.let { requestFocus(it) } // take sound focus back
            mp.start()
            isPlaying = true
            onStateChanged?.invoke()
        }
    }

    // Runs when a prayer ends by itself or the user taps Stop.
    // If prayers are waiting, the next one starts; otherwise playback is over.
    private fun finishCurrent() {
        release()
        val app = appContext
        while (queue.isNotEmpty() && app != null) {
            val next = queue.removeAt(0)
            val ok = if (next.bell) startWithBell(app, next.name, next.audioName, next.text)
            else start(app, next.name, next.audioName, next.text)
            if (ok) {
                onStateChanged?.invoke()
                return
            }
        }
        onFinished?.invoke()
        abandonFocus()
    }

    fun stop() = finishCurrent()

    // Stops everything and forgets the waiting prayers
    fun stopAll() {
        queue.clear()
        finishCurrent()
    }

    // A scheduled prayer arrived while something is playing: line it up next
    fun enqueue(item: QueuedPrayer) {
        if (queue.none { it.name == item.name && it.audioName == item.audioName }) {
            queue.add(item)
        }
        onStateChanged?.invoke()
    }

    fun clearQueue() {
        queue.clear()
        onStateChanged?.invoke()
    }

    // Plays just the bell, for testing the volume
    fun playBellOnly(context: Context): Boolean {
        val app = context.applicationContext
        appContext = app
        val bell = createPlayer(app, "church_bell") ?: return false
        val v = BellSettings.getVolume(app)
        bell.setVolume(v, v)
        release()
        bell.setOnCompletionListener { finishCurrent() }
        val delayed = requestFocus(app) == AudioManager.AUDIOFOCUS_REQUEST_DELAYED
        if (delayed) pausedByFocus = true else bell.start()
        mediaPlayer = bell
        currentName = "Church bell"
        isPlaying = !delayed
        isBell = true
        return true
    }

    // A scheduled prayer is due while the bell still rings: drop the bell, no callbacks
    fun cutBell() {
        if (isBell) release()
    }

    // Lets the volume slider change a ringing bell live
    fun applyBellVolume(v: Float) {
        if (isBell) {
            try { mediaPlayer?.setVolume(v, v) } catch (e: Exception) { }
        }
    }
}