package com.example.prayerapp

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Calendar

// Keeps one audio file per set of mysteries and picks the right one by weekday
object RosaryAudio {
    const val ROSARY_ID = 6
    val sets = listOf("joyful", "sorrowful", "glorious", "luminous")

    // Changes whenever a slot changes, so screens showing slot info refresh
    var version by mutableStateOf(0)
        private set

    private fun prefs(context: Context) =
        context.getSharedPreferences("rosary_audio", Context.MODE_PRIVATE)

    fun label(set: String): String = set.replaceFirstChar { it.uppercase() } + " Mysteries"

    fun days(set: String): String = when (set) {
        "joyful" -> "Mon & Sat"
        "sorrowful" -> "Tue & Fri"
        "glorious" -> "Wed & Sun"
        else -> "Thu"
    }

    fun todaysSet(): String = when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY, Calendar.SATURDAY -> "joyful"
        Calendar.TUESDAY, Calendar.FRIDAY -> "sorrowful"
        Calendar.WEDNESDAY, Calendar.SUNDAY -> "glorious"
        else -> "luminous" // Thursday
    }

    fun getSlot(context: Context, set: String): String {
        if (version < 0) return "" // never true; reading it makes screens refresh on change
        return prefs(context).getString("slot_$set", "") ?: ""
    }

    fun setSlot(context: Context, set: String, audioName: String) {
        prefs(context).edit().putString("slot_$set", audioName).apply()
        version++
    }

    fun clearAll(context: Context) {
        sets.forEach { set ->
            AudioFiles.delete(context, getSlot(context, set))
            prefs(context).edit().putString("slot_$set", "").apply()
        }
        version++
    }

    // The audio that really plays for a set: the user's file, or the built-in sample
    fun effectiveFor(context: Context, set: String): String {
        val custom = getSlot(context, set)
        if (custom.isNotBlank() && AudioFiles.fileFor(context, custom).exists()) return custom
        return "rosary_$set"
    }

    fun statusOf(context: Context, set: String): String {
        val custom = getSlot(context, set)
        return when {
            custom.isNotBlank() && AudioFiles.fileFor(context, custom).exists() -> "Your audio"
            context.resources.getIdentifier("rosary_$set", "raw", context.packageName) != 0 -> "Sample audio"
            else -> "No audio yet"
        }
    }

    fun hasAudio(context: Context, set: String): Boolean =
        statusOf(context, set) != "No audio yet"

    // Turns the "rosary" marker into today's real audio
    fun resolve(context: Context, audioName: String): String =
        if (audioName == "rosary") effectiveFor(context, todaysSet()) else audioName
}

