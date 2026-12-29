package com.bykyo.sparknote

import android.content.Context
import androidx.compose.ui.graphics.Color
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

enum class AgendaKind(val tr: String, val en: String) {
    EVENT("Etkinlik", "Event"),
    TASK("Görev", "Task"),
    REMINDER("Hatırlatıcı", "Reminder"),
    HABIT("Alışkanlık", "Habit"),
    DEADLINE("Son Tarih", "Deadline")
}

enum class AgendaPriority(val tr: String, val en: String, val color: Color) {
    LOW("Düşük", "Low", Color(0xFF64D2FF)),
    MEDIUM("Orta", "Medium", Color(0xFFFFDD00)),
    HIGH("Yüksek", "High", Color(0xFFFF9F0A)),
    URGENT("Acil", "Urgent", Color(0xFFFF453A))
}

enum class AgendaCategory(val tr: String, val en: String, val color: Color) {
    PERSONAL("Kişisel", "Personal", Color(0xFFFFDD00)),
    WORK("İş", "Work", Color(0xFF5E9EFF)),
    STUDY("Eğitim", "Study", Color(0xFFBF5AF2)),
    HEALTH("Sağlık", "Health", Color(0xFF30D158)),
    FINANCE("Finans", "Finance", Color(0xFFFF9F0A)),
    OTHER("Diğer", "Other", Color(0xFF9A9AA6))
}

enum class AgendaRecurrence(val tr: String, val en: String) {
    NONE("Tekrar yok", "Does not repeat"),
    DAILY("Her gün", "Daily"),
    WEEKDAYS("Hafta içi", "Weekdays"),
    WEEKLY("Her hafta", "Weekly"),
    MONTHLY("Her ay", "Monthly")
}

data class AgendaSubtask(
    val id: String = UUID.randomUUID().toString().take(8),
    val text: String,
    val done: Boolean = false
)

data class AgendaItem(
    val id: Long = UUID.randomUUID().mostSignificantBits.and(Long.MAX_VALUE),
    val title: String = "",
    val description: String = "",
    val date: String = LocalDate.now().toString(), // yyyy-MM-dd
    val allDay: Boolean = false,
    val startMinutes: Int = 9 * 60,
    val endMinutes: Int = 10 * 60,
    val kind: AgendaKind = AgendaKind.EVENT,
    val priority: AgendaPriority = AgendaPriority.MEDIUM,
    val category: AgendaCategory = AgendaCategory.PERSONAL,
    val recurrence: AgendaRecurrence = AgendaRecurrence.NONE,
    val completed: Boolean = false,
    val completedDates: Set<String> = emptySet(),
    val linkedNoteId: Long = 0L,
    val subtasks: List<AgendaSubtask> = emptyList(),
    val location: String = "",
    val reminderMinutesBefore: Int = 15,
    val modified: Long = System.currentTimeMillis()
) {
    fun localDate(): LocalDate = runCatching { LocalDate.parse(date) }.getOrDefault(LocalDate.now())

    fun occursOn(target: LocalDate): Boolean {
        val start = localDate()
        if (target.isBefore(start)) return false
        return when (recurrence) {
            AgendaRecurrence.NONE -> target == start
            AgendaRecurrence.DAILY -> true
            AgendaRecurrence.WEEKDAYS -> target.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
            AgendaRecurrence.WEEKLY -> target.dayOfWeek == start.dayOfWeek
            AgendaRecurrence.MONTHLY -> target.dayOfMonth == start.dayOfMonth ||
                (start.dayOfMonth > target.lengthOfMonth() && target.dayOfMonth == target.lengthOfMonth())
        }
    }

    fun isCompletedOn(target: LocalDate): Boolean {
        return if (recurrence == AgendaRecurrence.NONE) completed
        else target.toString() in completedDates
    }

    fun toggleCompletedOn(target: LocalDate): AgendaItem {
        return if (recurrence == AgendaRecurrence.NONE) {
            copy(completed = !completed, modified = System.currentTimeMillis())
        } else {
            val key = target.toString()
            val next = if (key in completedDates) completedDates - key else completedDates + key
            copy(completedDates = next, modified = System.currentTimeMillis())
        }
    }

    fun formattedTimeRange(): String {
        if (allDay) return tx("Tüm gün", "All day")
        return "%02d:%02d – %02d:%02d".format(
            startMinutes / 60, startMinutes % 60,
            endMinutes / 60, endMinutes % 60
        )
    }

    fun formattedStart(): String {
        if (allDay) return tx("Tüm gün", "All day")
        return "%02d:%02d".format(startMinutes / 60, startMinutes % 60)
    }
}

object AgendaStore {
    private const val FILE_NAME = "agenda_v1.enc"

    private fun file(ctx: Context): File = File(ctx.filesDir, FILE_NAME)

    fun load(ctx: Context): List<AgendaItem> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return runCatching {
            val raw = Vault.decode(f.readText())
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    add(fromJson(arr.getJSONObject(i)))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(ctx: Context, items: List<AgendaItem>) {
        runCatching {
            val arr = JSONArray()
            items.forEach { arr.put(toJson(it)) }
            val encoded = Vault.encode(arr.toString())
            val tmp = File(ctx.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(encoded)
            tmp.renameTo(file(ctx))
        }
    }

    internal fun toJson(item: AgendaItem): JSONObject = JSONObject().apply {
        put("id", item.id)
        put("title", item.title)
        put("description", item.description)
        put("date", item.date)
        put("allDay", item.allDay)
        put("startMinutes", item.startMinutes)
        put("endMinutes", item.endMinutes)
        put("kind", item.kind.name)
        put("priority", item.priority.name)
        put("category", item.category.name)
        put("recurrence", item.recurrence.name)
        put("completed", item.completed)
        put("completedDates", JSONArray(item.completedDates.toList()))
        put("linkedNoteId", item.linkedNoteId)
        put("subtasks", JSONArray().apply {
            item.subtasks.forEach { st ->
                put(JSONObject().apply {
                    put("id", st.id)
                    put("text", st.text)
                    put("done", st.done)
                })
            }
        })
        put("location", item.location)
        put("reminderMinutesBefore", item.reminderMinutesBefore)
        put("modified", item.modified)
    }

    internal fun fromJson(o: JSONObject): AgendaItem {
        val completedArr = o.optJSONArray("completedDates")
        val completedSet = buildSet {
            if (completedArr != null) {
                for (i in 0 until completedArr.length()) add(completedArr.getString(i))
            }
        }
        val subArr = o.optJSONArray("subtasks")
        val subs = buildList {
            if (subArr != null) {
                for (i in 0 until subArr.length()) {
                    val so = subArr.getJSONObject(i)
                    add(AgendaSubtask(so.optString("id"), so.optString("text"), so.optBoolean("done", false)))
                }
            }
        }
        return AgendaItem(
            id = o.optLong("id", UUID.randomUUID().mostSignificantBits.and(Long.MAX_VALUE)),
            title = o.optString("title", ""),
            description = o.optString("description", ""),
            date = o.optString("date", LocalDate.now().toString()),
            allDay = o.optBoolean("allDay", false),
            startMinutes = o.optInt("startMinutes", 9 * 60),
            endMinutes = o.optInt("endMinutes", 10 * 60),
            kind = runCatching { AgendaKind.valueOf(o.optString("kind")) }.getOrDefault(AgendaKind.EVENT),
            priority = runCatching { AgendaPriority.valueOf(o.optString("priority")) }.getOrDefault(AgendaPriority.MEDIUM),
            category = runCatching { AgendaCategory.valueOf(o.optString("category")) }.getOrDefault(AgendaCategory.PERSONAL),
            recurrence = runCatching { AgendaRecurrence.valueOf(o.optString("recurrence")) }.getOrDefault(AgendaRecurrence.NONE),
            completed = o.optBoolean("completed", false),
            completedDates = completedSet,
            linkedNoteId = o.optLong("linkedNoteId", 0L),
            subtasks = subs,
            location = o.optString("location", ""),
            reminderMinutesBefore = o.optInt("reminderMinutesBefore", 15),
            modified = o.optLong("modified", System.currentTimeMillis())
        )
    }
}

fun formatAgendaDateHeader(date: LocalDate, en: Boolean): String {
    val locale = appLocale(en)
    return date.format(DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", locale))
}

fun formatAgendaMonthYear(date: LocalDate, en: Boolean): String {
    val locale = appLocale(en)
    return date.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
        .replaceFirstChar { it.titlecase(locale) }
}
