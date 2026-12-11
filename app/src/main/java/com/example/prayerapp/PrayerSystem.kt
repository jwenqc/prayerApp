package com.example.prayerapp

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class Prayer(
    val id: Int,
    val name: String,
    val hour: Int,
    val minute: Int,
    val audioName: String = "",
    val enabled: Boolean = true,
    val text: String = ""
) {
    val timeText: String
        get() {
            val h12 = if (hour % 12 == 0) 12 else hour % 12
            val ampm = if (hour < 12) "AM" else "PM"
            return "%d:%02d %s".format(h12, minute, ampm)
        }
}

// The starter list. Used only the first time the app runs.
val defaultPrayers = listOf(
    Prayer(1, "Angelus", 6, 0, "angelus"),
    Prayer(2, "Morning Offering & Angel of God", 9, 0, "morning_offering"),
    Prayer(3, "Angelus", 12, 0, "angelus"),
    Prayer(4, "Divine Mercy Chaplet", 15, 0, "divine_mercy"),
    Prayer(5, "Angelus", 18, 0, "angelus"),
    Prayer(6, "Rosary (Mystery of the Day)", 21, 0, "rosary")
)

// Saves the user's prayer list on the phone
object PrayerStore {
    private const val PREFS = "prayer_store"
    private const val KEY = "prayers_json"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): List<Prayer> {
        val json = prefs(context).getString(KEY, null)
        if (json == null) {
            val starter = migrateFromOldSettings(context)
            save(context, starter)
            return starter
        }
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Prayer(
                    id = o.getInt("id"),
                    name = o.getString("name"),
                    hour = o.getInt("hour"),
                    minute = o.getInt("minute"),
                    audioName = o.optString("audio", ""),
                    enabled = o.optBoolean("enabled", true),
                    text = o.optString("text", "")
                )
            }
        } catch (e: Exception) {
            defaultPrayers
        }
    }

    fun save(context: Context, list: List<Prayer>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("hour", p.hour)
                    put("minute", p.minute)
                    put("audio", p.audioName)
                    put("enabled", p.enabled)
                    put("text", p.text)
                }
            )
        }
        prefs(context).edit().putString(KEY, arr.toString()).apply()
    }

    // New prayers get ids starting at 100 (ids 1-6 are the starter list, 99 is the test)
    fun nextId(list: List<Prayer>): Int =
        maxOf(100, (list.maxOfOrNull { it.id } ?: 0) + 1)

    // Keeps the times and switches you set in the previous version
    private fun migrateFromOldSettings(context: Context): List<Prayer> {
        val old = context.getSharedPreferences("prayer_settings", Context.MODE_PRIVATE)
        return defaultPrayers.map { p ->
            p.copy(
                hour = old.getInt("hour_${p.id}", p.hour),
                minute = old.getInt("minute_${p.id}", p.minute),
                enabled = old.getBoolean("enabled_${p.id}", true)
            )
        }
    }
}

const val BELL_LEAD_MS = 15_000L

object BellSettings {
    fun getVolume(context: Context): Float =
        prefs(context).getFloat("bell_volume", 1.0f)

    // Length of the bell sound, so the prayer starts right on time
    // How long before the prayer the bell rings (default 1 minute)
    fun leadMs(context: Context): Long =
        prefs(context).getLong("bell_lead_ms", 60_000L)

    fun setLeadMs(context: Context, ms: Long) {
        prefs(context).edit().putLong("bell_lead_ms", ms).apply()
    }
    fun setVolume(context: Context, volume: Float) {
        prefs(context).edit().putFloat("bell_volume", volume).apply()
    }
    private fun prefs(context: Context) =
        context.getSharedPreferences("bell_settings", Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean("bell_enabled", true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("bell_enabled", enabled).apply()
    }
}
object MasterSettings {
    private fun prefs(context: Context) =
        context.getSharedPreferences("master_settings", Context.MODE_PRIVATE)

    fun isOn(context: Context): Boolean =
        prefs(context).getBoolean("master_on", true)

    fun setOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("master_on", on).apply()
    }
    fun silentUntil(context: Context): Long =
        prefs(context).getLong("silent_until", 0L)

    fun setSilentUntil(context: Context, until: Long) {
        prefs(context).edit().putLong("silent_until", until).apply()
    }

    // True when the master switch is off, or a timed silence is still running
    fun isSilent(context: Context): Boolean =
        !isOn(context) || System.currentTimeMillis() < silentUntil(context)
}
object PrayerScheduler {

    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    fun nextTriggerMillis(prayer: Prayer): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, prayer.hour)
            set(Calendar.MINUTE, prayer.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    private fun prayerIntent(context: Context, prayer: Prayer): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java)
            .putExtra("prayerId", prayer.id)
        return PendingIntent.getBroadcast(
            context, prayer.id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun bellIntent(context: Context, prayer: Prayer): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java)
            .putExtra("prayerId", prayer.id)
            .putExtra("bellOnly", true)
            .putExtra("name", "Church bell")
        return PendingIntent.getBroadcast(
            context, prayer.id + 10_000, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(
        context: Context,
        prayer: Prayer,
        triggerAt: Long = nextTriggerMillis(prayer)
    ) {
        if (!canScheduleExact(context)) return
        val am = context.getSystemService(AlarmManager::class.java)

        // The prayer itself, exactly at the scheduled time
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, prayerIntent(context, prayer))

        // The early church bell, with its own alarm
        val bellPi = bellIntent(context, prayer)
        val bellAt = triggerAt - BellSettings.leadMs(context)
        if (BellSettings.isEnabled(context) && bellAt > System.currentTimeMillis()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, bellAt, bellPi)
        } else {
            am.cancel(bellPi)
        }
    }

    fun cancel(context: Context, prayer: Prayer) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(prayerIntent(context, prayer))
        am.cancel(bellIntent(context, prayer))
    }

    fun scheduleAll(context: Context) {
        PrayerStore.load(context).forEach { p ->
            if (p.enabled) schedule(context, p) else cancel(context, p)
        }
    }
}

// Runs when an alarm goes off
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("prayerId", -1)
        val bellOnly = intent.getBooleanExtra("bellOnly", false)

        // A deleted prayer must not play
        val saved = PrayerStore.load(context).find { it.id == id } ?: return

        if (bellOnly) {
            if (!saved.enabled || !BellSettings.isEnabled(context)) return
            if (MasterSettings.isSilent(context)) return
            if (saved.audioName.isBlank()) return
            val bellIntent = Intent(context, PrayerService::class.java)
                .putExtra("bellOnly", true)
                .putExtra("name", "Church bell")
            ContextCompat.startForegroundService(context, bellIntent)
            return
        }

        // Schedule the same prayer (and its bell) again for tomorrow
        if (saved.enabled) PrayerScheduler.schedule(context, saved)

        // Silent, or nothing to play
        if (MasterSettings.isSilent(context)) return
        if (saved.audioName.isBlank()) return

        val serviceIntent = Intent(context, PrayerService::class.java)
            .putExtra("name", saved.name)
            .putExtra("audio", saved.audioName)
            .putExtra("text", saved.text)
        ContextCompat.startForegroundService(context, serviceIntent)
    }
}

// Reschedules everything after the phone restarts
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            PrayerScheduler.scheduleAll(context)
        }
    }
}

// Plays the audio, even when the phone is locked
class PrayerService : Service() {

    companion object {
        const val ACTION_PAUSE = "prayerapp.PAUSE"
        const val ACTION_RESUME = "prayerapp.RESUME"
        const val ACTION_STOP = "prayerapp.STOP"
        private const val CHANNEL_ID = "prayer_channel"
    }

    private var prayerName = "Prayer"

    override fun onBind(intent: Intent?): IBinder? = null

    private fun actionIntent(action: String, code: Int): PendingIntent {
        val i = Intent(this, PrayerService::class.java).setAction(action)
        return PendingIntent.getService(
            this, code, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
    private fun openAppIntent(): PendingIntent {
        val i = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this, 0, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
    private fun buildNotification(): Notification {
        val playing = PrayerPlayer.isPlaying
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Prayer time")
            .setContentText(PrayerPlayer.currentName ?: prayerName)
            .setSubText(PrayerPlayer.queue.firstOrNull()?.let { "Up next: ${PrayerPlayer.displayName(it.name, it.audioName)}" })
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setContentIntent(openAppIntent())
            .addAction(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Resume",
                actionIntent(if (playing) ACTION_PAUSE else ACTION_RESUME, 1)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                actionIntent(ACTION_STOP, 2)
            )
            .build()
    }

    private fun refreshNotification() {
        getSystemService(NotificationManager::class.java).notify(1, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> { PrayerPlayer.pause(); return START_NOT_STICKY }
            ACTION_RESUME -> { PrayerPlayer.resume(); return START_NOT_STICKY }
            ACTION_STOP -> {
                PrayerPlayer.stop()
                if (!PrayerPlayer.isBusy()) stopSelf()
                return START_NOT_STICKY
            }
        }

        prayerName = intent?.getStringExtra("name") ?: "Prayer"
        val audio = intent?.getStringExtra("audio") ?: ""
        val text = intent?.getStringExtra("text") ?: ""

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Prayer time", NotificationManager.IMPORTANCE_LOW)
        )

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(1, buildNotification())
        }

        PrayerPlayer.onFinished = { stopSelf() }
        PrayerPlayer.onStateChanged = { refreshNotification() }

        val withBell = intent?.getBooleanExtra("bell", false) ?: false
        val manual = intent?.getBooleanExtra("manual", false) ?: false

        // Early church bell: ring it only if nothing else is playing
        if (intent?.getBooleanExtra("bellOnly", false) == true) {
            if (!PrayerPlayer.isBusy() && !PrayerPlayer.playBellOnly(this)) stopSelf()
            return START_NOT_STICKY
        }

        // The bell never holds up a prayer: if it still rings at the scheduled time, cut it
        if (!manual) PrayerPlayer.cutBell()
        // A scheduled prayer arriving while something plays is queued next.
        // A prayer you start yourself with Play replaces the current one, as before.
        if (PrayerPlayer.isBusy() && !manual) {
            PrayerPlayer.enqueue(QueuedPrayer(prayerName, audio, withBell, text))
            return START_NOT_STICKY
        }
        val started = if (withBell) {
            PrayerPlayer.startWithBell(this, prayerName, audio, text)
        } else {
            PrayerPlayer.start(this, prayerName, audio, text)
        }
        if (!started) stopSelf()
        return START_NOT_STICKY
    }
}

fun resolveAudio(audioName: String): String {
    if (audioName != "rosary") return audioName
    return "rosary_" + RosaryAudio.todaysSet()
}