package com.example.prayerapp

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

object AudioRecorder {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null

    // Starts recording. Returns the new audio name, or null if it couldn't start.
    @Suppress("DEPRECATION")
    fun start(context: Context, prayerId: Int): String? {
        cancel()
        val dir = File(context.filesDir, "audio")
        dir.mkdirs()
        val fileName = "prayer_${prayerId}_${System.currentTimeMillis()}.m4a"
        val file = File(dir, fileName)
        var r: MediaRecorder? = null
        return try {
            r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(64000)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            currentFile = file
            "file:$fileName"
        } catch (e: Exception) {
            try { r?.release() } catch (e2: Exception) { }
            file.delete()
            null
        }
    }

    // Stops recording. Returns false if the recording was too short or failed.
    fun stop(): Boolean {
        val r = recorder ?: return false
        recorder = null
        return try {
            r.stop()
            currentFile = null
            true
        } catch (e: Exception) {
            currentFile?.delete()
            currentFile = null
            false
        } finally {
            r.release()
        }
    }

    // Abandons a recording in progress and deletes its file.
    fun cancel() {
        val r = recorder
        if (r != null) {
            try { r.stop() } catch (e: Exception) { }
            r.release()
            recorder = null
        }
        currentFile?.delete()
        currentFile = null
    }
}

