package com.bykyo.sparknote

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

@Composable
internal fun Library.AgendaScreen(
    back: () -> Unit,
    openLinkedNote: (Note) -> Unit
) {
    val today = remember { LocalDate.now() }
    var selectedDate by remember { mutableStateOf(today) }
    var currentMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var viewMode by remember { mutableIntStateOf(0) } // 0: Month, 1: Week, 2: Day Timeline
    var kindFilter by remember { mutableStateOf<AgendaKind?>(null) }
    var highPriorityOnly by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AgendaItem?>(null) }
    var creating by remember { mutableStateOf(false) }
    var createHour by remember { mutableIntStateOf(9) }

    val dayItems = remember(agenda, selectedDate, kindFilter, highPriorityOnly) {
        agenda
            .filter { it.occursOn(selectedDate) }
            .filter { kindFilter == null || it.kind == kindFilter }
            .filter { !highPriorityOnly || it.priority == AgendaPriority.HIGH || it.priority == AgendaPriority.URGENT }
            .sortedWith(compareBy<AgendaItem> { it.isCompletedOn(selectedDate) }.thenBy { if (it.allDay) -1 else it.startMinutes })
    }
    val allDayItemsForDate = remember(agenda, selectedDate) { agenda.filter { it.occursOn(selectedDate) } }
    val doneCount = remember(allDayItemsForDate, selectedDate) { allDayItemsForDate.count { it.isCompletedOn(selectedDate) } }
    val totalCount = allDayItemsForDate.size
    val progress = if (totalCount == 0) 0f else doneCount.toFloat() / totalCount.toFloat()

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            // Header
            Row(
                Modifier.fillMaxWidth().height(64.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Action(Icons.AutoMirrored.Rounded.ArrowBack, t("Geri", "Back"), click = back)
                Column(Modifier.weight(1f)) {
                    Text(t("Ajanda", "Agenda"), style = Heading.copy(fontSize = 22.sp), maxLines = 1)
                    Text(formatAgendaDateHeader(selectedDate, en), style = Small, color = Gold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (selectedDate != today) {
                    TextButton({
                        selectedDate = today
                        currentMonth = YearMonth.from(today)
                    }) {
                        Text(t("Bugün", "Today"), color = Gold, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Gold)
                        .clickable {
                            createHour = 9
                            creating = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Add, t("Yeni plan ekle", "Add agenda item"), tint = OnGold)
                }
            }

            // View Mode Tabs (Month / Week / Day)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(CardBg)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    t("Ay", "Month"),
                    t("Hafta", "Week"),
                    t("Günlük Akış", "Day Timeline")
                ).forEachIndexed { idx, label ->
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (viewMode == idx) Gold else Color.Transparent)
                            .clickable { viewMode = idx }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            style = Small.copy(fontWeight = FontWeight.Bold),
                            color = if (viewMode == idx) OnGold else Paper,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Daily Summary & Progress Card
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(Round)
                    .background(CardBg)
                    .border(1.dp, Line, Round)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (totalCount == 0) t("Bu gün için plan yok", "No plans for this day")
                            else t("{0} / {1} tamamlandı", "{0} / {1} completed", doneCount, totalCount),
                            style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                            color = Paper
                        )
                        if (totalCount > 0 && doneCount == totalCount) {
                            Icon(Icons.Rounded.Verified, null, tint = Gold, modifier = Modifier.size(16.dp))
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = Gold,
                        trackColor = Lift
                    )
                }
                Text(
                    "${(progress * 100).toInt()}%",
                    style = Heading.copy(fontSize = 18.sp),
                    color = Gold
                )
            }

            Spacer(Modifier.height(10.dp))

            // Calendar Strip / Grid depending on viewMode
            if (viewMode == 0) {
                AgendaMonthGrid(
                    month = currentMonth,
                    selected = selectedDate,
                    today = today,
                    items = agenda,
                    en = en,
                    onPrevMonth = { currentMonth = currentMonth.minusMonths(1) },
                    onNextMonth = { currentMonth = currentMonth.plusMonths(1) },
                    onSelect = {
                        selectedDate = it
                        currentMonth = YearMonth.from(it)
                    }
                )
                Spacer(Modifier.height(10.dp))
            } else if (viewMode == 1) {
                AgendaWeekStrip(
                    selected = selectedDate,
                    today = today,
                    items = agenda,
                    en = en,
                    onSelect = {
                        selectedDate = it
                        currentMonth = YearMonth.from(it)
                    }
                )
                Spacer(Modifier.height(10.dp))
            }

            // Kind & Priority Filter Row
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AgendaFilterChip(t("Tümü", "All"), kindFilter == null && !highPriorityOnly) {
                    kindFilter = null; highPriorityOnly = false
                }
                AgendaFilterChip(t("Yüksek Öncelik", "High Priority"), highPriorityOnly) {
                    highPriorityOnly = !highPriorityOnly
                }
                AgendaKind.entries.forEach { k ->
                    AgendaFilterChip(t(k.tr, k.en), kindFilter == k) {
                        kindFilter = if (kindFilter == k) null else k
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Content Area
            if (viewMode == 2) {
                AgendaDayTimeline(
                    selectedDate = selectedDate,
                    items = dayItems,
                    onToggle = { toggleAgendaDone(it, selectedDate) },
                    onEdit = { editing = it },
                    onOpenNote = { noteId -> find(noteId)?.let(openLinkedNote) },
                    onTapHour = { hour ->
                        createHour = hour
                        creating = true
                    }
                )
            } else {
                if (dayItems.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.EventAvailable, null, tint = Meta, modifier = Modifier.size(44.dp))
                            Text(t("Günün boş görünüyor", "Your day is clear"), style = Body.copy(fontWeight = FontWeight.Bold), color = Paper)
                            Text(t("Yeni etkinlik, görev veya alışkanlık eklemek için + tuşuna dokun.", "Tap + to add an event, task or habit."), style = Small, color = Meta)
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = { createHour = 9; creating = true },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = OnGold)
                            ) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(t("Plan Ekle", "Add Plan"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(dayItems, key = { it.id }) { item ->
                            AgendaItemCard(
                                item = item,
                                date = selectedDate,
                                linkedNote = find(item.linkedNoteId),
                                onToggle = { toggleAgendaDone(item, selectedDate) },
                                onEdit = { editing = item },
                                onOpenNote = { find(item.linkedNoteId)?.let(openLinkedNote) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (creating || editing != null) {
        AgendaEditorDialog(
            initial = editing ?: AgendaItem(
                date = selectedDate.toString(),
                startMinutes = createHour * 60,
                endMinutes = ((createHour + 1).coerceAtMost(23)) * 60
            ),
            isNew = editing == null,
            onSave = { saved ->
                saveAgenda(saved)
                editing = null
                creating = false
                toast(t("Ajandaya kaydedildi", "Saved to agenda"))
            },
            onDelete = { id ->
                deleteAgenda(id)
                editing = null
                creating = false
                toast(t("Plan silindi", "Plan deleted"))
            },
            onDismiss = {
                editing = null
                creating = false
            }
        )
    }
}

@Composable
private fun AgendaFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (selected) Gold else Lift)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(label, style = Small.copy(fontWeight = FontWeight.Bold), color = if (selected) OnGold else Paper)
    }
}

@Composable
private fun AgendaMonthGrid(
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
    items: List<AgendaItem>,
    en: Boolean,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelect: (LocalDate) -> Unit
) {
    val locale = appLocale(en)
    val firstOfMonth = month.atDay(1)
    val offset = (firstOfMonth.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
    val daysInMonth = month.lengthOfMonth()
    val totalCells = ((offset + daysInMonth + 6) / 7) * 7

    Column(
        Modifier
            .fillMaxWidth()
            .clip(Round)
            .background(CardBg)
            .border(1.dp, Line, Round)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onPrevMonth, Modifier.size(34.dp)) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, tint = Paper)
            }
            Text(
                formatAgendaMonthYear(firstOfMonth, en),
                style = Body.copy(fontWeight = FontWeight.Bold),
                color = Paper,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            IconButton(onNextMonth, Modifier.size(34.dp)) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Paper)
            }
        }

        // Weekday headers Mon..Sun
        Row(Modifier.fillMaxWidth()) {
            val days = listOf(
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY
            )
            days.forEach { dow ->
                Text(
                    dow.getDisplayName(TextStyle.SHORT, locale).take(3),
                    style = Small.copy(fontSize = 11.sp),
                    color = if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) Gold.copy(alpha = 0.8f) else Meta,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }

        // Weeks
        for (row in 0 until totalCells / 7) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val cellIndex = row * 7 + col
                    val dayNum = cellIndex - offset + 1
                    if (dayNum < 1 || dayNum > daysInMonth) {
                        Spacer(Modifier.weight(1f).height(38.dp))
                    } else {
                        val d = month.atDay(dayNum)
                        val isSelected = d == selected
                        val isToday = d == today
                        val dayEvents = items.filter { it.occursOn(d) }
                        Column(
                            Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isSelected -> Gold
                                        isToday -> Lift
                                        else -> Color.Transparent
                                    }
                                )
                                .border(
                                    width = if (isToday && !isSelected) 1.dp else 0.dp,
                                    color = if (isToday && !isSelected) Gold else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelect(d) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                dayNum.toString(),
                                style = Small.copy(
                                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.5.sp
                                ),
                                color = if (isSelected) OnGold else Paper
                            )
                            if (dayEvents.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    dayEvents.take(3).forEach { ev ->
                                        Box(
                                            Modifier
                                                .size(4.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) OnGold else ev.category.color)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaWeekStrip(
    selected: LocalDate,
    today: LocalDate,
    items: List<AgendaItem>,
    en: Boolean,
    onSelect: (LocalDate) -> Unit
) {
    val locale = appLocale(en)
    val startOfWeek = selected.minusDays(((selected.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7).toLong())
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Round)
            .background(CardBg)
            .border(1.dp, Line, Round)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton({ onSelect(selected.minusWeeks(1)) }, Modifier.size(30.dp)) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, tint = Meta)
        }
        for (i in 0..6) {
            val d = startOfWeek.plusDays(i.toLong())
            val isSel = d == selected
            val isToday = d == today
            val count = items.count { it.occursOn(d) }
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSel) Gold else if (isToday) Lift else Color.Transparent)
                    .clickable { onSelect(d) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).take(2),
                    style = Small.copy(fontSize = 10.sp),
                    color = if (isSel) OnGold else Meta
                )
                Text(
                    d.dayOfMonth.toString(),
                    style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    color = if (isSel) OnGold else Paper
                )
                Box(
                    Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (count > 0) (if (isSel) OnGold else Gold) else Color.Transparent)
                )
            }
        }
        IconButton({ onSelect(selected.plusWeeks(1)) }, Modifier.size(30.dp)) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Meta)
        }
    }
}

@Composable
private fun Library.AgendaDayTimeline(
    selectedDate: LocalDate,
    items: List<AgendaItem>,
    onToggle: (AgendaItem) -> Unit,
    onEdit: (AgendaItem) -> Unit,
    onOpenNote: (Long) -> Unit,
    onTapHour: (Int) -> Unit
) {
    val allDay = items.filter { it.allDay }
    val timed = items.filterNot { it.allDay }

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 84.dp)
    ) {
        if (allDay.isNotEmpty()) {
            item {
                Text(t("Tüm Gün", "All Day"), style = Small.copy(fontWeight = FontWeight.Bold), color = Gold)
            }
            items(allDay, key = { "ad_${it.id}" }) { item ->
                AgendaItemCard(
                    item = item,
                    date = selectedDate,
                    linkedNote = find(item.linkedNoteId),
                    onToggle = { onToggle(item) },
                    onEdit = { onEdit(item) },
                    onOpenNote = { onOpenNote(item.linkedNoteId) }
                )
            }
            item { Spacer(Modifier.height(6.dp)) }
        }

        items((6..23).toList(), key = { "hr_$it" }) { hour ->
            val hourItems = timed.filter { it.startMinutes / 60 == hour }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onTapHour(hour) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    "%02d:00".format(hour),
                    style = Small.copy(fontWeight = FontWeight.Bold),
                    color = Meta,
                    modifier = Modifier.width(50.dp).padding(top = 4.dp)
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = Line.copy(alpha = 0.6f))
                    if (hourItems.isEmpty()) {
                        Spacer(Modifier.height(22.dp))
                    } else {
                        hourItems.forEach { item ->
                            AgendaItemCard(
                                item = item,
                                date = selectedDate,
                                linkedNote = find(item.linkedNoteId),
                                onToggle = { onToggle(item) },
                                onEdit = { onEdit(item) },
                                onOpenNote = { onOpenNote(item.linkedNoteId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Library.AgendaItemCard(
    item: AgendaItem,
    date: LocalDate,
    linkedNote: Note?,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onOpenNote: () -> Unit
) {
    val done = item.isCompletedOn(date)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (done) CardBg.copy(alpha = 0.6f) else CardBg)
            .border(1.dp, if (done) Line.copy(alpha = 0.5f) else item.category.color.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(onClick = onEdit)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Category color stripe
        Box(
            Modifier
                .width(4.dp)
                .height(44.dp)
                .clip(CircleShape)
                .background(if (done) Meta.copy(alpha = 0.4f) else item.category.color)
        )

        // Check circle
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (done) Gold else Color.Transparent)
                .border(2.dp, if (done) Gold else Meta, CircleShape)
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            if (done) Icon(Icons.Rounded.Check, null, tint = OnGold, modifier = Modifier.size(16.dp))
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    item.title.ifBlank { t("Başlıksız plan", "Untitled plan") },
                    style = Body.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (done) Meta else Paper,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(item.priority.color.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(t(item.priority.tr, item.priority.en), style = Small.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = item.priority.color)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.formattedTimeRange(), style = Small, color = Gold)
                Text("·", style = Small, color = Meta)
                Text(t(item.kind.tr, item.kind.en), style = Small, color = Meta)
                if (item.recurrence != AgendaRecurrence.NONE) {
                    Icon(Icons.Rounded.Repeat, null, tint = Meta, modifier = Modifier.size(13.dp))
                }
            }

            if (item.description.isNotBlank()) {
                Text(item.description, style = Small, color = Meta, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }

            if (item.location.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.Place, null, tint = Meta, modifier = Modifier.size(13.dp))
                    Text(item.location, style = Small, color = Meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (item.subtasks.isNotEmpty()) {
                val subDone = item.subtasks.count { it.done }
                Text(
                    t("Alt görevler: {0}/{1}", "Subtasks: {0}/{1}", subDone, item.subtasks.size),
                    style = Small,
                    color = if (subDone == item.subtasks.size) Gold else Meta
                )
            }

            if (linkedNote != null) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(Lift)
                        .clickable(onClick = onOpenNote)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Description, null, tint = Gold, modifier = Modifier.size(13.dp))
                    Text(label(linkedNote), style = Small, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun Library.AgendaEditorDialog(
    initial: AgendaItem,
    isNew: Boolean,
    onSave: (AgendaItem) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var description by remember { mutableStateOf(initial.description) }
    var location by remember { mutableStateOf(initial.location) }
    var date by remember { mutableStateOf(initial.localDate()) }
    var allDay by remember { mutableStateOf(initial.allDay) }
    var startHour by remember { mutableIntStateOf(initial.startMinutes / 60) }
    var startMin by remember { mutableIntStateOf(initial.startMinutes % 60) }
    var endHour by remember { mutableIntStateOf(initial.endMinutes / 60) }
    var endMin by remember { mutableIntStateOf(initial.endMinutes % 60) }
    var kind by remember { mutableStateOf(initial.kind) }
    var priority by remember { mutableStateOf(initial.priority) }
    var category by remember { mutableStateOf(initial.category) }
    var recurrence by remember { mutableStateOf(initial.recurrence) }
    var subtasks by remember { mutableStateOf(initial.subtasks) }
    var newSubtask by remember { mutableStateOf("") }
    var linkedNoteId by remember { mutableLongStateOf(initial.linkedNoteId) }
    var notePickerOpen by remember { mutableStateOf(false) }

    val availableNotes = remember(notes) {
        notes.filter { it.trash == 0L && it.kind == Kind.PAGE }.sortedByDescending { it.modified }.take(30)
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .clip(Round)
                .background(CardBg)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.EventNote, null, tint = Gold)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isNew) t("Yeni Plan", "New Plan") else t("Planı Düzenle", "Edit Plan"),
                    style = Heading.copy(fontSize = 19.sp),
                    modifier = Modifier.weight(1f)
                )
                Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(120) },
                label = { Text(t("Başlık", "Title")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Kind selector
            Text(t("Tür", "Type"), style = Small, color = Gold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AgendaKind.entries.forEach { k ->
                    AgendaFilterChip(t(k.tr, k.en), kind == k) { kind = k }
                }
            }

            // Date selector
            Text(t("Tarih", "Date"), style = Small, color = Gold)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lift).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton({ date = date.minusDays(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, tint = Paper) }
                Text(
                    formatAgendaDateHeader(date, en),
                    style = Body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                IconButton({ date = date.plusDays(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Paper) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val today = LocalDate.now()
                listOf(
                    t("Bugün", "Today") to today,
                    t("Yarın", "Tomorrow") to today.plusDays(1),
                    t("+3 gün", "+3 days") to today.plusDays(3),
                    t("+1 hafta", "+1 week") to today.plusWeeks(1)
                ).forEach { (lbl, d) ->
                    AgendaFilterChip(lbl, date == d) { date = d }
                }
            }

            // All day & Time
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(t("Tüm gün", "All day"), modifier = Modifier.weight(1f))
                Switch(allDay, { allDay = it })
            }
            if (!allDay) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Lift).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(t("Başlangıç", "Start"), style = Small, color = Meta)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ startHour = (startHour + 23) % 24 }, Modifier.size(28.dp)) { Icon(Icons.Rounded.Remove, null, tint = Paper) }
                            Text("%02d:%02d".format(startHour, startMin), style = Body.copy(fontWeight = FontWeight.Bold), color = Gold)
                            IconButton({ startHour = (startHour + 1) % 24 }, Modifier.size(28.dp)) { Icon(Icons.Rounded.Add, null, tint = Paper) }
                        }
                        TextButton({ startMin = (startMin + 15) % 60 }) { Text("+15 dk", style = Small, color = Meta) }
                    }
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Lift).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(t("Bitiş", "End"), style = Small, color = Meta)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ endHour = (endHour + 23) % 24 }, Modifier.size(28.dp)) { Icon(Icons.Rounded.Remove, null, tint = Paper) }
                            Text("%02d:%02d".format(endHour, endMin), style = Body.copy(fontWeight = FontWeight.Bold), color = Gold)
                            IconButton({ endHour = (endHour + 1) % 24 }, Modifier.size(28.dp)) { Icon(Icons.Rounded.Add, null, tint = Paper) }
                        }
                        TextButton({ endMin = (endMin + 15) % 60 }) { Text("+15 dk", style = Small, color = Meta) }
                    }
                }
            }

            // Priority
            Text(t("Öncelik", "Priority"), style = Small, color = Gold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AgendaPriority.entries.forEach { p ->
                    val sel = priority == p
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(if (sel) p.color else Lift)
                            .clickable { priority = p }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(t(p.tr, p.en), style = Small.copy(fontWeight = FontWeight.Bold), color = if (sel) Ink else Paper)
                    }
                }
            }

            // Category
            Text(t("Kategori", "Category"), style = Small, color = Gold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AgendaCategory.entries.forEach { c ->
                    val sel = category == c
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(if (sel) c.color.copy(alpha = 0.25f) else Lift)
                            .border(1.dp, if (sel) c.color else Color.Transparent, CircleShape)
                            .clickable { category = c }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(c.color))
                        Text(t(c.tr, c.en), style = Small, color = Paper)
                    }
                }
            }

            // Recurrence
            Text(t("Tekrarlama", "Recurrence"), style = Small, color = Gold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AgendaRecurrence.entries.forEach { r ->
                    AgendaFilterChip(t(r.tr, r.en), recurrence == r) { recurrence = r }
                }
            }

            OutlinedTextField(
                value = location,
                onValueChange = { location = it.take(120) },
                label = { Text(t("Konum (isteğe bağlı)", "Location (optional)")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it.take(1000) },
                label = { Text(t("Açıklama (isteğe bağlı)", "Description (optional)")) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            // Subtasks
            Text(t("Alt Görevler", "Subtasks"), style = Small, color = Gold)
            subtasks.forEachIndexed { idx, st ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(st.done, { checked ->
                        subtasks = subtasks.toMutableList().also { it[idx] = st.copy(done = checked) }
                    })
                    Text(st.text, Modifier.weight(1f), style = Body.copy(fontSize = 14.sp))
                    IconButton({ subtasks = subtasks.filterNot { it.id == st.id } }) {
                        Icon(Icons.Rounded.Close, null, tint = Meta, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = newSubtask,
                    onValueChange = { newSubtask = it.take(100) },
                    placeholder = { Text(t("Alt görev ekle…", "Add subtask…")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton({
                    if (newSubtask.isNotBlank()) {
                        subtasks = subtasks + AgendaSubtask(text = newSubtask.trim())
                        newSubtask = ""
                    }
                }) {
                    Icon(Icons.Rounded.AddCircle, t("Ekle", "Add"), tint = Gold)
                }
            }

            // Linked Note
            val linked = find(linkedNoteId)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Link, null, tint = Gold, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    linked?.let { label(it) } ?: t("Bağlı not yok", "No linked note"),
                    style = Small,
                    color = if (linked != null) Paper else Meta,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (linked != null) {
                    TextButton({ linkedNoteId = 0L }) { Text(t("Kaldır", "Remove"), color = Danger) }
                }
                TextButton({ notePickerOpen = !notePickerOpen }) { Text(t("Not bağla", "Link note"), color = Gold) }
            }
            if (notePickerOpen) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lift).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (availableNotes.isEmpty()) {
                        Text(t("Bağlanacak not yok", "No notes available"), style = Small, color = Meta)
                    } else {
                        availableNotes.take(8).forEach { n ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                                    linkedNoteId = n.id
                                    notePickerOpen = false
                                }.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Description, null, tint = Gold, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(label(n), style = Small, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // Save & Delete buttons
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isNew) {
                    OutlinedButton(
                        onClick = { onDelete(initial.id) },
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(t("Sil", "Delete"))
                    }
                }
                Button(
                    onClick = {
                        val sMin = startHour * 60 + startMin
                        val eMin = (endHour * 60 + endMin).coerceAtLeast(sMin + 15)
                        onSave(
                            initial.copy(
                                title = title.trim().ifBlank { t("Başlıksız plan", "Untitled plan") },
                                description = description.trim(),
                                location = location.trim(),
                                date = date.toString(),
                                allDay = allDay,
                                startMinutes = sMin,
                                endMinutes = eMin,
                                kind = kind,
                                priority = priority,
                                category = category,
                                recurrence = recurrence,
                                subtasks = subtasks,
                                linkedNoteId = linkedNoteId
                            )
                        )
                    },
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = OnGold)
                ) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t("Kaydet", "Save"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
