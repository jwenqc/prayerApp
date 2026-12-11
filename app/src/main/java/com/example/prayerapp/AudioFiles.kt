package com.example.prayerapp

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

// Handles audio files the user picks. They are copied into the app's private storage.
object AudioFiles {
    private const val PREFIX = "file:"
    private const val DIR = "audio"

    fun isCustom(audioName: String): Boolean = audioName.startsWith(PREFIX)

    fun fileFor(context: Context, audioName: String): File =
        File(File(context.filesDir, DIR), audioName.removePrefix(PREFIX))

    fun delete(context: Context, audioName: String) {
        if (isCustom(audioName)) fileFor(context, audioName).delete()
    }

    // Copies the chosen file in. Returns the new audio name, or null if it failed
    // or the file is not playable audio.
    fun copyIn(context: Context, uri: Uri, prayerId: Int): String? {
        val dir = File(context.filesDir, DIR)
        dir.mkdirs()
        val fileName = "prayer_${prayerId}_${System.currentTimeMillis()}.${extensionOf(context, uri)}"
        val out = File(dir, fileName)
        try {
            val input = context.contentResolver.openInputStream(uri)
            if (input == null) return null
            input.use { inp ->
                out.outputStream().use { outp -> inp.copyTo(outp) }
            }
        } catch (e: Exception) {
            out.delete()
            return null
        }
        val audioName = PREFIX + fileName
        if (!isPlayable(context, audioName)) {
            out.delete()
            return null
        }
        return audioName
    }

    private fun isPlayable(context: Context, audioName: String): Boolean {
        val mp = MediaPlayer()
        return try {
            mp.setDataSource(fileFor(context, audioName).absolutePath)
            mp.prepare()
            true
        } catch (e: Exception) {
            false
        } finally {
            mp.release()
        }
    }

    private fun extensionOf(context: Context, uri: Uri): String {
        var name: String? = null
        try {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) name = c.getString(0) }
        } catch (e: Exception) {
            // ignore, we fall back to mp3
        }
        val ext = name?.substringAfterLast('.', "")?.lowercase()?.filter { it.isLetterOrDigit() } ?: ""
        return if (ext.isBlank() || ext.length > 5) "mp3" else ext
    }
}
