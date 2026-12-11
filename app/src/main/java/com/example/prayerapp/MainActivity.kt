package com.example.prayerapp

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.layout.heightIn

fun playPrayer(context: Context, name: String, audioName: String, text: String = "") {
    if (audioName.isBlank()) {
        Toast.makeText(context, "No audio added yet for '$name'", Toast.LENGTH_SHORT).show()
        return
    }
    val intent = Intent(context, PrayerService::class.java)
        .putExtra("name", name)
        .putExtra("audio", audioName)
        .putExtra("text", text)
        .putExtra("manual", true)
    ContextCompat.startForegroundService(context, intent)
}

fun pickTime(context: Context, hour: Int, minute: Int, onPicked: (Int, Int) -> Unit) {
    TimePickerDialog(context, { _, h, m -> onPicked(h, m) }, hour, minute, false).show()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PrayerTheme {
                PrayerListScreen()
            }
        }
    }
}

@Composable
fun NowPlayingBar() {
    val name = PrayerPlayer.currentName ?: return
    val playing = PrayerPlayer.isPlaying
    val ringing = PrayerPlayer.isBell
    val queued = PrayerPlayer.queue

    var position by remember { mutableStateOf(0) }
    var duration by remember { mutableStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    val prayerText = PrayerPlayer.currentText
    var showText by remember { mutableStateOf(true) }

    LaunchedEffect(name, ringing) {
        while (true) {
            duration = PrayerPlayer.duration()
            if (!dragging) position = PrayerPlayer.position()
            delay(250)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                if (ringing) "Church bell" else if (playing) "Now playing" else "Paused",
                style = MaterialTheme.typography.labelMedium
            )
            Text(name, style = MaterialTheme.typography.titleMedium)

            if (ringing) {
                Text(
                    "The prayer begins after the bell.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                val maxValue = maxOf(duration, 1).toFloat()
                Slider(
                    value = position.toFloat().coerceIn(0f, maxValue),
                    onValueChange = { dragging = true; position = it.toInt() },
                    onValueChangeFinished = {
                        PrayerPlayer.seekTo(position)
                        dragging = false
                    },
                    valueRange = 0f..maxValue
                )
                Text(
                    "${formatTime(position)} / ${formatTime(duration)}",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    if (playing) PrayerPlayer.pause() else PrayerPlayer.resume()
                }) { Text(if (playing) "Pause" else "Resume") }
                OutlinedButton(onClick = { PrayerPlayer.stop() }) { Text("Stop") }
            }
            if (prayerText.isNotBlank()) {
                TextButton(onClick = { showText = !showText }) {
                    Text(if (showText) "Hide prayer text" else "Show prayer text")
                }
                if (showText) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(prayerText, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (queued.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Up next: ${
                        PrayerPlayer.displayName(
                            queued.first().name,
                            queued.first().audioName
                        )
                    }" +
                            if (queued.size > 1) " (+${queued.size - 1} more)" else "",
                    style = MaterialTheme.typography.bodyMedium
                )
                TextButton(onClick = { PrayerPlayer.clearQueue() }) { Text("Clear queue") }
            }
        }
    }
}

@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirmText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(60) },
                singleLine = true,
                label = { Text("Prayer name") }
            )
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) {
                Text(confirmText)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PrayerCard(
    prayer: Prayer,
    onToggle: (Boolean) -> Unit,
    onChangeTime: () -> Unit,
    onChooseAudio: () -> Unit,
    onRecord: () -> Unit,
    onMysteryAudio: () -> Unit,
    onEditText: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }

    val rosaryReady = remember(RosaryAudio.version) {
        RosaryAudio.hasAudio(context, RosaryAudio.todaysSet())
    }
    val audioStatus = when {
        prayer.id == RosaryAudio.ROSARY_ID ->
            "Today: ${RosaryAudio.label(RosaryAudio.todaysSet())}" +
                    if (rosaryReady) "" else " (no audio yet)"

        prayer.audioName.isBlank() -> "No audio added yet"
        AudioFiles.isCustom(prayer.audioName) -> "Your own audio"
        else -> "Sample audio (built-in)"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(prayer.name, style = MaterialTheme.typography.titleMedium)
                    Text(prayer.timeText, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        audioStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = prayer.enabled, onCheckedChange = onToggle)
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        ThreeDots(MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Change time") },
                            onClick = { menuOpen = false; onChangeTime() }
                        )
                        if (prayer.id != RosaryAudio.ROSARY_ID) {
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                onClick = { menuOpen = false; onRename() }
                            )
                        }
                        if (prayer.id == RosaryAudio.ROSARY_ID) {
                            DropdownMenuItem(
                                text = { Text("Mystery audio") },
                                onClick = { menuOpen = false; onMysteryAudio() }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Choose audio") },
                                onClick = { menuOpen = false; onChooseAudio() }
                            )
                            DropdownMenuItem(
                                text = { Text("Record audio") },
                                onClick = { menuOpen = false; onRecord() }
                            )
                            DropdownMenuItem(
                                text = { Text(if (prayer.text.isBlank()) "Add prayer text" else "Edit prayer text") },
                                onClick = { menuOpen = false; onEditText() }
                            )


                        }
                        if (prayer.id != RosaryAudio.ROSARY_ID) {
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                onClick = { menuOpen = false; onDelete() }
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = { playPrayer(context, prayer.name, prayer.audioName, prayer.text) }) {
                Text("Play")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrayerListScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var prayers by remember { mutableStateOf(PrayerStore.load(context)) }
    var renameTarget by remember { mutableStateOf<Prayer?>(null) }
    var deleteTarget by remember { mutableStateOf<Prayer?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var pickTargetId by rememberSaveable { mutableStateOf<Int?>(null) }
    var masterOn by remember { mutableStateOf(MasterSettings.isOn(context)) }
    var silentUntil by remember { mutableStateOf(MasterSettings.silentUntil(context)) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var showSilenceChoice by remember { mutableStateOf(false) }

    // Keeps the top card honest when a timed silence runs out
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000)
        }
    }
    val timedSilence = masterOn && nowMs < silentUntil
    val remindersActive = masterOn && !timedSilence

    // until = 0 means silent until the user turns it back on
    fun applySilence(until: Long) {
        masterOn = until != 0L
        silentUntil = until
        MasterSettings.setOn(context, until != 0L)
        MasterSettings.setSilentUntil(context, until)
        PrayerPlayer.stopAll()
        Toast.makeText(context, "Scheduled prayers silenced", Toast.LENGTH_SHORT).show()
    }
    var showSettings by remember { mutableStateOf(false) }

    val reminderStatus = when {
        !masterOn -> "Silent until you turn it back on"
        timedSilence -> "Silent until ${clockText(silentUntil)}"
        else -> "Prayer reminders are on"
    }

    fun turnRemindersOn() {
        masterOn = true
        silentUntil = 0L
        MasterSettings.setOn(context, true)
        MasterSettings.setSilentUntil(context, 0L)
        Toast.makeText(context, "Prayer reminders on", Toast.LENGTH_SHORT).show()
    }
    var showHelp by remember { mutableStateOf(false) }
    var alarmsAllowed by remember { mutableStateOf(PrayerScheduler.canScheduleExact(context)) }

    // Every time the app comes back to the screen (for example from the alarm settings page),
    // re-check the permission and schedule the prayers if it is now allowed
    DisposableEffect(Unit) {
        val lifecycle = (context as ComponentActivity).lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val allowed = PrayerScheduler.canScheduleExact(context)
                if (allowed) PrayerScheduler.scheduleAll(context)
                alarmsAllowed = allowed
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var recordTarget by remember { mutableStateOf<Prayer?>(null) }
    var pendingRecordId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showMystery by remember { mutableStateOf(false) }
    var textTarget by remember { mutableStateOf<Prayer?>(null) }
    var pickRosarySet by rememberSaveable { mutableStateOf<String?>(null) }
    var rosaryRecordSet by remember { mutableStateOf<String?>(null) }
    var pendingRosarySet by rememberSaveable { mutableStateOf<String?>(null) }
    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val id = pendingRecordId
        pendingRecordId = null
        val set = pendingRosarySet
        pendingRosarySet = null
        if (granted && id != null) {
            recordTarget = prayers.find { it.id == id }
        } else if (granted && set != null) {
            rosaryRecordSet = set
        } else if (!granted) {
            Toast.makeText(context, "Microphone permission is needed to record", Toast.LENGTH_LONG)
                .show()
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (PrayerScheduler.canScheduleExact(context)) {
            PrayerScheduler.scheduleAll(context)
        }
    }

    fun saveAll(newList: List<Prayer>) {
        prayers = newList
        PrayerStore.save(context, newList)
    }

    fun reschedule(p: Prayer) {
        if (p.enabled && PrayerScheduler.canScheduleExact(context)) {
            PrayerScheduler.schedule(context, p)
        } else {
            PrayerScheduler.cancel(context, p)
        }
    }

    fun update(updated: Prayer) {
        saveAll(prayers.map { if (it.id == updated.id) updated else it })
        reschedule(updated)
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val id = pickTargetId
        pickTargetId = null
        if (uri != null && id != null) {
            Toast.makeText(context, "Adding audio...", Toast.LENGTH_SHORT).show()
            scope.launch {
                val newAudio = withContext(Dispatchers.IO) { AudioFiles.copyIn(context, uri, id) }
                val current = prayers.find { it.id == id }
                when {
                    newAudio == null -> Toast.makeText(
                        context, "That file couldn't be used. Please pick an audio file.",
                        Toast.LENGTH_LONG
                    ).show()

                    current == null -> AudioFiles.delete(context, newAudio)
                    else -> {
                        val oldAudio = current.audioName
                        update(current.copy(audioName = newAudio))
                        AudioFiles.delete(context, oldAudio)
                        Toast.makeText(context, "Audio added", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
    val rosaryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val set = pickRosarySet
        pickRosarySet = null
        if (uri != null && set != null) {
            Toast.makeText(context, "Adding audio...", Toast.LENGTH_SHORT).show()
            scope.launch {
                val newAudio = withContext(Dispatchers.IO) {
                    AudioFiles.copyIn(context, uri, RosaryAudio.ROSARY_ID)
                }
                if (newAudio == null) {
                    Toast.makeText(
                        context, "That file couldn't be used. Please pick an audio file.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val old = RosaryAudio.getSlot(context, set)
                    RosaryAudio.setSlot(context, set, newAudio)
                    AudioFiles.delete(context, old)
                    Toast.makeText(context, "Audio added", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Daily Prayers : Cibus Animae") },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Text(
                            "\u2699\uFE0E",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                    IconButton(onClick = { showHelp = true }) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .border(1.5.dp, MaterialTheme.colorScheme.onPrimary, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "?",
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { showAdd = true }) {
                Text("Add prayer")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { NowPlayingBar() }
            if (!alarmsAllowed) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "Alarms are not allowed, so prayers can't play at their scheduled times.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = { openAlarmSettings(context) }) { Text("Allow alarms") }
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (remindersActive) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            reminderStatus,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (remindersActive) {
                            TextButton(onClick = { showSilenceChoice = true }) { Text("Silence") }
                        } else {
                            TextButton(onClick = { turnRemindersOn() }) { Text("Turn on") }
                        }
                    }
                }
            }
            items(prayers.sortedBy { it.hour * 60 + it.minute }, key = { it.id }) { prayer ->
                PrayerCard(
                    prayer = prayer,
                    onToggle = { on ->
                        if (on && !PrayerScheduler.canScheduleExact(context)) {
                            Toast.makeText(context, "Tap 'Allow alarms' first", Toast.LENGTH_LONG)
                                .show()
                        }
                        update(prayer.copy(enabled = on))
                    },
                    onChangeTime = {
                        pickTime(context, prayer.hour, prayer.minute) { h, m ->
                            update(prayer.copy(hour = h, minute = m))
                        }
                    },
                    onChooseAudio = {
                        pickTargetId = prayer.id
                        audioPicker.launch("audio/*")
                    },
                    onRecord = {
                        if (PrayerPlayer.currentName != null) PrayerPlayer.stopAll()
                        if (ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            recordTarget = prayer
                        } else {
                            pendingRecordId = prayer.id
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onMysteryAudio = {
                        // If an earlier test attached a single file to the Rosary, switch back to weekday mode
                        if (prayer.audioName != "rosary") {
                            AudioFiles.delete(context, prayer.audioName)
                            update(prayer.copy(audioName = "rosary"))
                        }
                        showMystery = true
                    },
                    onEditText = { textTarget = prayer },
                    onRename = { renameTarget = prayer },
                    onDelete = { deleteTarget = prayer }
                )
            }
        }
    }

    renameTarget?.let { target ->
        NameDialog(
            title = "Rename prayer",
            initial = target.name,
            confirmText = "Save",
            onConfirm = { newName ->
                update(target.copy(name = newName))
                renameTarget = null
            },
            onDismiss = { renameTarget = null }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete prayer?") },
            text = { Text("\"${target.name}\" will be removed and its alarm cancelled.") },
            confirmButton = {
                TextButton(onClick = {
                    PrayerScheduler.cancel(context, target)
                    AudioFiles.delete(context, target.audioName)
                    if (target.id == RosaryAudio.ROSARY_ID) RosaryAudio.clearAll(context)
                    saveAll(prayers.filter { it.id != target.id })
                    deleteTarget = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
    recordTarget?.let { target ->
        RecordDialog(
            prayer = target,
            onSaved = { newAudio ->
                val current = prayers.find { it.id == target.id }
                if (current != null) {
                    val oldAudio = current.audioName
                    update(current.copy(audioName = newAudio))
                    AudioFiles.delete(context, oldAudio)
                    Toast.makeText(context, "Recording saved", Toast.LENGTH_SHORT).show()
                } else {
                    AudioFiles.delete(context, newAudio)
                }
                recordTarget = null
            },
            onDismiss = { recordTarget = null }
        )
    }
    if (showMystery) {
        MysteryAudioDialog(
            onChoose = { set ->
                pickRosarySet = set
                rosaryPicker.launch("audio/*")
            },
            onRecord = { set ->
                if (PrayerPlayer.currentName != null) PrayerPlayer.stopAll()
                if (ContextCompat.checkSelfPermission(
                        context, Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    rosaryRecordSet = set
                } else {
                    pendingRosarySet = set
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onDismiss = { showMystery = false }
        )
    }

    rosaryRecordSet?.let { set ->
        RecordDialog(
            prayer = Prayer(RosaryAudio.ROSARY_ID, RosaryAudio.label(set), 0, 0),
            onSaved = { newAudio ->
                val old = RosaryAudio.getSlot(context, set)
                RosaryAudio.setSlot(context, set, newAudio)
                AudioFiles.delete(context, old)
                Toast.makeText(context, "Recording saved", Toast.LENGTH_SHORT).show()
                rosaryRecordSet = null
            },
            onDismiss = { rosaryRecordSet = null }
        )
    }
    if (showHelp) {
        HelpDialog(onDismiss = { showHelp = false })
    }
    if (showSilenceChoice) {
        AlertDialog(
            onDismissRequest = { showSilenceChoice = false },
            title = { Text("Silence scheduled prayers") },
            text = { Text("How long should the prayers and the bell stay silent?") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = {
                        showSilenceChoice = false
                        applySilence(System.currentTimeMillis() + 60 * 60 * 1000L)
                    }) { Text("1 hour") }
                    TextButton(onClick = {
                        showSilenceChoice = false
                        applySilence(System.currentTimeMillis() + 3 * 60 * 60 * 1000L)
                    }) { Text("3 hours") }
                    TextButton(onClick = {
                        showSilenceChoice = false
                        applySilence(startOfTomorrow())
                    }) { Text("Until tomorrow") }
                    TextButton(onClick = {
                        showSilenceChoice = false
                        applySilence(0L)
                    }) { Text("Until I turn it on") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showSilenceChoice = false }) { Text("Cancel") }
            }
        )
    }
    textTarget?.let { target ->
        PrayerTextDialog(
            prayer = target,
            onSave = { newText ->
                update(target.copy(text = newText))
                textTarget = null
            },
            onDismiss = { textTarget = null }
        )
    }
    if (showSettings) {
        SettingsDialog(
            remindersActive = remindersActive,
            reminderStatus = reminderStatus,
            onReminderSwitch = { on ->
                if (on) turnRemindersOn() else showSilenceChoice = true
            },
            alarmsAllowed = alarmsAllowed,
            onClose = { showSettings = false }
        )
    }
    if (showAdd) {
        NameDialog(
            title = "New prayer",
            initial = "",
            confirmText = "Next: pick time",
            onConfirm = { name ->
                showAdd = false
                pickTime(context, 12, 0) { h, m ->
                    val p = Prayer(PrayerStore.nextId(prayers), name, h, m)
                    saveAll(prayers + p)
                    reschedule(p)
                }
            },
            onDismiss = { showAdd = false }
        )
    }
}

private const val PREVIEW_NAME = "Preview of your recording"

@Composable
fun RecordDialog(
    prayer: Prayer,
    onSaved: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var state by remember { mutableStateOf("ready") } // ready, recording, done
    var seconds by remember { mutableStateOf(0) }
    var recordedName by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    val previewing = PrayerPlayer.isPlaying && PrayerPlayer.currentName == PREVIEW_NAME

    LaunchedEffect(state) {
        if (state == "recording") {
            seconds = 0
            while (true) {
                delay(1000)
                seconds++
            }
        }
    }

    // Clean up if the dialog closes for any reason
    DisposableEffect(Unit) {
        onDispose {
            AudioRecorder.cancel()
            if (PrayerPlayer.currentName == PREVIEW_NAME) PrayerPlayer.stop()
            if (!saved) recordedName?.let { AudioFiles.delete(context, it) }
        }
    }

    AlertDialog(
        onDismissRequest = { if (state != "recording") onDismiss() },
        title = { Text("Record: ${prayer.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (state) {
                    "ready" -> Text(
                        "Find a quiet spot and hold the phone a hand's width from your mouth. Tap Start when ready."
                    )

                    "recording" -> {
                        Text(
                            "Recording...  %d:%02d".format(seconds / 60, seconds % 60),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("Pray at a calm pace. Tap Stop when you finish.")
                    }

                    else -> {
                        Text(
                            "Recorded %d:%02d. Listen to it, then save or record again.".format(
                                seconds / 60,
                                seconds % 60
                            )
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                if (previewing) PrayerPlayer.stop()
                                else recordedName?.let {
                                    PrayerPlayer.start(
                                        context,
                                        PREVIEW_NAME,
                                        it
                                    )
                                }
                            }) { Text(if (previewing) "Stop preview" else "Preview") }
                            OutlinedButton(onClick = {
                                if (PrayerPlayer.currentName == PREVIEW_NAME) PrayerPlayer.stop()
                                recordedName?.let { AudioFiles.delete(context, it) }
                                recordedName = null
                                state = "ready"
                            }) { Text("Re-record") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                "ready" -> TextButton(onClick = {
                    val name = AudioRecorder.start(context, prayer.id)
                    if (name == null) {
                        Toast.makeText(
                            context,
                            "Couldn't start recording. Is another app using the microphone?",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        recordedName = name
                        state = "recording"
                    }
                }) { Text("Start") }

                "recording" -> TextButton(onClick = {
                    if (AudioRecorder.stop()) {
                        state = "done"
                    } else {
                        recordedName = null
                        state = "ready"
                        Toast.makeText(
                            context,
                            "Recording was too short. Please try again.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }) { Text("Stop") }

                else -> TextButton(onClick = {
                    val name = recordedName
                    if (name != null) {
                        if (PrayerPlayer.currentName == PREVIEW_NAME) PrayerPlayer.stop()
                        saved = true
                        onSaved(name)
                    }
                }) { Text("Save") }
            }
        },
        dismissButton = {
            if (state != "recording") {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

fun formatTime(ms: Int): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@Composable
fun ThreeDots(color: Color) {
    Canvas(modifier = Modifier.size(24.dp)) {
        val radius = size.width * 0.09f
        listOf(0.2f, 0.5f, 0.8f).forEach { fraction ->
            drawCircle(
                color = color,
                radius = radius,
                center = Offset(size.width / 2, size.height * fraction)
            )
        }
    }
}

@Composable
fun MysteryAudioDialog(
    onChoose: (String) -> Unit,
    onRecord: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rosary audio") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Today plays: ${RosaryAudio.label(RosaryAudio.todaysSet())}",
                    style = MaterialTheme.typography.bodyMedium
                )
                RosaryAudio.sets.forEach { set ->
                    val hasCustom = RosaryAudio.getSlot(context, set).isNotBlank()
                    Column {
                        Text(RosaryAudio.label(set), style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${RosaryAudio.days(set)} - ${RosaryAudio.statusOf(context, set)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row {
                            val pad = PaddingValues(horizontal = 8.dp)
                            TextButton(contentPadding = pad, onClick = {
                                val ok = PrayerPlayer.start(
                                    context, RosaryAudio.label(set),
                                    RosaryAudio.effectiveFor(context, set)
                                )
                                if (!ok) {
                                    Toast.makeText(
                                        context,
                                        "No audio for this set yet",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }) { Text("Play") }
                            TextButton(
                                contentPadding = pad,
                                onClick = { onChoose(set) }) { Text("Choose") }
                            TextButton(
                                contentPadding = pad,
                                onClick = { onRecord(set) }) { Text("Record") }
                            if (hasCustom) {
                                TextButton(contentPadding = pad, onClick = {
                                    val old = RosaryAudio.getSlot(context, set)
                                    RosaryAudio.setSlot(context, set, "")
                                    AudioFiles.delete(context, old)
                                }) { Text("Clear") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun HelpSection(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Welcome to Daily Prayers") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                HelpSection(
                    "What this app does",
                    "It plays your own prayer recordings at the times you choose, even when the phone is " +
                            "locked. A church bell can ring just before each prayer."
                )
                HelpSection(
                    "Getting started",
                    "1. Allow notifications when asked.\n" +
                            "2. If you see an Allow alarms button, tap it and switch the permission on, then go back.\n" +
                            "3. On each prayer, tap the three dots, then choose Choose audio (pick a file from your phone) " +
                            "or Record audio (record your own voice).\n" +
                            "4. Check the time with Change time, and keep the switch on."
                )
                HelpSection(
                    "Everyday use",
                    "\u2022 The switch on a prayer turns just that prayer on or off.\n" +
                            "\u2022 Play listens right now. Use the player at the top to pause, stop, or drag the progress bar.\n" +
                            "\u2022 If a prayer comes due while another is playing, it waits and plays next. " +
                            "You will see \"Up next\" in the player.\n" +
                            "\u2022 Prayer reminders (top card) silences scheduled prayers. Switch it off and choose " +
                            "1 hour, 3 hours, until tomorrow, or until you turn it back on.\n" +
                            "\u2022 In a prayer's menu, Add prayer text lets you type or paste the words, " +
                            "and they show in the player while it plays.\n" +
                            "\u2022 Settings (the gear at the top) holds the reminders switch, the alarm permission, " +
                            "and the church bell options.\n" +
                            "\u2022 Add prayer lets you create your own prayers."
                )
                HelpSection(
                    "The Rosary",
                    "On the Rosary, tap the three dots, then Mystery audio, and add audio for each set of " +
                            "mysteries. The app plays the right one for the day: Joyful on Monday and Saturday, " +
                            "Sorrowful on Tuesday and Friday, Glorious on Wednesday and Sunday, and Luminous on Thursday."
                )
                HelpSection(
                    "If a prayer does not play",
                    "Check that the prayer's switch and Prayer reminders are on, audio has been added, " +
                            "alarms are allowed, and the media volume is up. On some phones (Oppo, Samsung, Xiaomi) " +
                            "also allow the app to auto-start, set its battery use to unrestricted, and lock it in the " +
                            "recent apps list."
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } }
    )
}

fun startOfTomorrow(): Long {
    val cal = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

fun clockText(ms: Long): String {
    val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))
    val today = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = ms }
    val sameDay = today.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            today.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    return if (sameDay) time else "tomorrow $time"
}

@Composable
fun PrayerTextDialog(
    prayer: Prayer,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(prayer.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Text: ${prayer.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Type or paste the prayer. It shows in the player while this prayer plays.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(20000) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 320.dp),
                    label = { Text("Prayer text") }
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
val bellLeadOptions = listOf(15L, 30L, 60L, 120L, 180L, 300L, 600L, 900L, 1200L, 1800L)

fun leadLabel(seconds: Long): String = when {
    seconds < 60 -> "$seconds seconds"
    seconds == 60L -> "1 minute"
    else -> "${seconds / 60} minutes"
}

fun openAlarmSettings(context: Context) {
    context.startActivity(
        Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:${context.packageName}")
        )
    )
}

@Composable
fun SettingsDialog(
    remindersActive: Boolean,
    reminderStatus: String,
    onReminderSwitch: (Boolean) -> Unit,
    alarmsAllowed: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var bellOn by remember { mutableStateOf(BellSettings.isEnabled(context)) }
    var bellVolume by remember { mutableStateOf(BellSettings.getVolume(context)) }
    var bellLeadIdx by remember {
        mutableStateOf(bellLeadOptions.indexOf(BellSettings.leadMs(context) / 1000).coerceAtLeast(0))
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Settings") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Prayer reminders", style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            reminderStatus,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(checked = remindersActive, onCheckedChange = onReminderSwitch)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Alarms", style = MaterialTheme.typography.titleSmall)
                    if (alarmsAllowed) {
                        Text(
                            "Allowed \u2713",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text(
                            "Needed so prayers play at their exact times.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(onClick = { openAlarmSettings(context) }) { Text("Allow alarms") }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Church bell", style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Ring before each prayer",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(
                            checked = bellOn,
                            onCheckedChange = { on ->
                                bellOn = on
                                BellSettings.setEnabled(context, on)
                                if (PrayerScheduler.canScheduleExact(context)) {
                                    PrayerScheduler.scheduleAll(context)
                                }
                            }
                        )
                    }

                    Text(
                        "Volume: ${(bellVolume * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Slider(
                            value = bellVolume,
                            onValueChange = {
                                bellVolume = it
                                PrayerPlayer.applyBellVolume(it)
                            },
                            onValueChangeFinished = {
                                BellSettings.setVolume(context, bellVolume)
                            },
                            enabled = bellOn,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            enabled = bellOn,
                            onClick = {
                                if (PrayerPlayer.isBusy() && !PrayerPlayer.isBell) {
                                    Toast.makeText(context, "Stop the current prayer first", Toast.LENGTH_SHORT).show()
                                } else if (!PrayerPlayer.playBellOnly(context)) {
                                    Toast.makeText(context, "Add church_bell.mp3 to res/raw first", Toast.LENGTH_LONG).show()
                                }
                            }
                        ) { Text("Test bell") }
                    }

                    Text(
                        "Rings ${leadLabel(bellLeadOptions[bellLeadIdx])} before each prayer",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = bellLeadIdx.toFloat(),
                        onValueChange = { bellLeadIdx = Math.round(it) },
                        onValueChangeFinished = {
                            BellSettings.setLeadMs(context, bellLeadOptions[bellLeadIdx] * 1000L)
                            if (PrayerScheduler.canScheduleExact(context)) {
                                PrayerScheduler.scheduleAll(context)
                            }
                        },
                        valueRange = 0f..(bellLeadOptions.size - 1).toFloat(),
                        steps = bellLeadOptions.size - 2,
                        enabled = bellOn
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } }
    )
}