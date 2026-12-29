package com.bykyo.sparknote

import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun Library.ScheduleControls(note: Note) {
    var open by remember { mutableStateOf(false) }
    Action(Icons.Rounded.AlarmAdd, t("Alarm veya Takvim","Alarm or Calendar"), Paper) {
        open = true
    }
    if (open) {
        ScheduleDialog(note = note, onDismiss = { open = false })
    }
}

@Composable
fun Library.ScheduleDialog(note: Note, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) } // 0: System Alarm, 1: Google Calendar
    val now = remember { LocalDateTime.now().plusMinutes(30) }
    var alarmHour by remember { mutableIntStateOf(now.hour) }
    var alarmMinute by remember { mutableIntStateOf(now.minute) }
    var titleText by remember(note.id) { mutableStateOf(label(note).take(80)) }
    var descText by remember(note.id) { mutableStateOf(note.body.take(800)) }
    var calPreset by remember { mutableIntStateOf(0) } // 0:+1h, 1:Tonight 20:00, 2:Tomorrow 09:00, 3:Tomorrow 14:00

    fun launchAlarm(h: Int, m: Int, msg: String) {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, h)
            putExtra(AlarmClock.EXTRA_MINUTES, m)
            putExtra(AlarmClock.EXTRA_MESSAGE, msg.ifBlank { "SparkNote" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        runCatching { ctx.startActivity(intent) }
            .onSuccess {
                toast(t("Saat uygulaması açıldı","Clock app opened"))
                onDismiss()
            }
            .onFailure {
                toast(t("Sistem alarm uygulaması bulunamadı","System clock app unavailable"))
            }
    }

    fun calendarStartTime(preset: Int): LocalDateTime {
        val base = LocalDateTime.now()
        return when (preset) {
            0 -> base.plusHours(1).withMinute(0).withSecond(0).withNano(0)
            1 -> {
                val tonight = base.withHour(20).withMinute(0).withSecond(0).withNano(0)
                if (tonight.isAfter(base)) tonight else tonight.plusDays(1)
            }
            2 -> base.plusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0)
            else -> base.plusDays(1).withHour(14).withMinute(0).withSecond(0).withNano(0)
        }
    }

    fun launchCalendar(start: LocalDateTime, title: String, desc: String) {
        val startMs = start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val endMs = start.plusHours(1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.ifBlank { "SparkNote" })
            if (desc.isNotBlank()) putExtra(CalendarContract.Events.DESCRIPTION, desc)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
        }
        runCatching { ctx.startActivity(intent) }
            .onSuccess {
                toast(t("Takvim açıldı","Calendar opened"))
                onDismiss()
            }
            .onFailure {
                toast(t("Takvim uygulaması bulunamadı","Calendar app unavailable"))
            }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clip(Round)
                .background(CardBg)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (tab == 0) Icons.Rounded.Alarm else Icons.Rounded.CalendarMonth,
                    null,
                    tint = Gold,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    t("Alarm & Takvim","Alarm & Calendar"),
                    style = Heading.copy(fontSize = 18.sp),
                    modifier = Modifier.weight(1f)
                )
                Action(Icons.Rounded.Close, t("Kapat","Close"), Meta, onDismiss)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    t("Sistem Alarmı","System Alarm"),
                    t("Google Takvim","Google Calendar")
                ).forEachIndexed { idx, label ->
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (tab == idx) Gold else Lift)
                            .clickable { tab = idx }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            style = Small.copy(fontWeight = FontWeight.Bold),
                            color = if (tab == idx) OnGold else Paper
                        )
                    }
                }
            }

            OutlinedTextField(
                value = titleText,
                onValueChange = { titleText = it.take(100) },
                label = { Text(if (tab == 0) t("Alarm etiketi","Alarm label") else t("Etkinlik / Görev başlığı","Event / Task title")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (tab == 0) {
                // Quick alarm presets
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val base = LocalDateTime.now()
                    val presets = listOf(
                        t("+15 dk","+15 min") to base.plusMinutes(15),
                        t("+30 dk","+30 min") to base.plusMinutes(30),
                        t("+1 saat","+1 hour") to base.plusHours(1),
                        "09:00" to base.withHour(9).withMinute(0),
                        "20:00" to base.withHour(20).withMinute(0)
                    )
                    presets.forEach { (chip, dt) ->
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(Lift)
                                .clickable {
                                    alarmHour = dt.hour
                                    alarmMinute = dt.minute
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(chip, style = Small, color = Gold)
                        }
                    }
                }

                // Hour & Minute stepper
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Lift)
                        .padding(vertical = 10.dp, horizontal = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("Saat","Hour"), style = Small, color = Meta)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ alarmHour = (alarmHour + 23) % 24 }) {
                                Icon(Icons.Rounded.Remove, null, tint = Paper)
                            }
                            Text("%02d".format(alarmHour), style = Heading.copy(fontSize = 26.sp), color = Gold)
                            IconButton({ alarmHour = (alarmHour + 1) % 24 }) {
                                Icon(Icons.Rounded.Add, null, tint = Paper)
                            }
                        }
                    }
                    Text(":", style = Heading.copy(fontSize = 26.sp), color = Meta)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("Dakika","Minute"), style = Small, color = Meta)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ alarmMinute = (alarmMinute + 55) % 60 }) {
                                Icon(Icons.Rounded.Remove, null, tint = Paper)
                            }
                            Text("%02d".format(alarmMinute), style = Heading.copy(fontSize = 26.sp), color = Gold)
                            IconButton({ alarmMinute = (alarmMinute + 5) % 60 }) {
                                Icon(Icons.Rounded.Add, null, tint = Paper)
                            }
                        }
                    }
                }

                Button(
                    onClick = { launchAlarm(alarmHour, alarmMinute, titleText) },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = OnGold)
                ) {
                    Icon(Icons.Rounded.AlarmAdd, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        t("Sisteme Alarm Kur (%02d:%02d)","Set System Alarm (%02d:%02d)").format(alarmHour, alarmMinute),
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                OutlinedTextField(
                    value = descText,
                    onValueChange = { descText = it.take(1000) },
                    label = { Text(t("Açıklama (isteğe bağlı)","Description (optional)")) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                val calLabels = listOf(
                    t("1 saat sonra","In 1 hour"),
                    t("Bu akşam 20:00","Tonight 20:00"),
                    t("Yarın 09:00","Tomorrow 09:00"),
                    t("Yarın 14:00","Tomorrow 14:00")
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    calLabels.forEachIndexed { i, label ->
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(if (calPreset == i) Gold else Lift)
                                .clickable { calPreset = i }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(label, style = Small, color = if (calPreset == i) OnGold else Paper)
                        }
                    }
                }

                val selectedStart = remember(calPreset) { calendarStartTime(calPreset) }
                Text(
                    t("Seçili zaman: ","Selected time: ") +
                        selectedStart.format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm")),
                    style = Small,
                    color = Meta
                )

                Button(
                    onClick = { launchCalendar(selectedStart, titleText, descText) },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = OnGold)
                ) {
                    Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        t("Google Takvim'e Ekle","Add to Google Calendar"),
                        fontWeight = FontWeight.Bold
                    )
                }

                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        saveAgenda(
                            AgendaItem(
                                title = titleText.ifBlank { label(note) },
                                description = descText,
                                date = selectedStart.toLocalDate().toString(),
                                allDay = false,
                                startMinutes = selectedStart.hour * 60 + selectedStart.minute,
                                endMinutes = ((selectedStart.hour + 1).coerceAtMost(23)) * 60 + selectedStart.minute,
                                kind = AgendaKind.EVENT,
                                linkedNoteId = note.id
                            )
                        )
                        toast(t("Ajandaya kaydedildi", "Saved to agenda"))
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = CircleShape
                ) {
                    Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp), tint = Gold)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        t("SparkNote Ajanda'ya Ekle", "Add to SparkNote Agenda"),
                        color = Gold,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
