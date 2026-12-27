package com.bykyo.sparknote

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class TemplateCategory {
    ALL,
    PLANNING,
    STUDY,
    WORK,
    PERSONAL
}

enum class TemplateApplyMode {
    REPLACE,
    APPEND,
    NEW_NOTE
}

data class NoteTemplate(
    val id: String,
    val name: String,
    val subtitle: String,
    val category: TemplateCategory,
    val defaultTitle: String,
    val body: String,
    val suggestedPattern: Int = 0 // 0=Plain, 1=Ruled, 2=Grid, 3=Dotted
)

object TemplateGallery {
    fun all(en: Boolean, now: LocalDateTime = LocalDateTime.now()): List<NoteTemplate> {
        val locale = if (en) Locale.ENGLISH else Locale.forLanguageTag("tr-TR")
        val dateStr = now.format(DateTimeFormatter.ofPattern("dd MMMM yyyy, EEEE", locale))
        val shortDate = now.format(DateTimeFormatter.ofPattern("dd.MM.yyyy", locale))
        val timeStr = now.format(DateTimeFormatter.ofPattern("HH:mm", locale))

        return if (en) {
            listOf(
                NoteTemplate(
                    id = "agenda",
                    name = "Daily Agenda",
                    subtitle = "Priorities, hourly schedule & daily review",
                    category = TemplateCategory.PLANNING,
                    defaultTitle = "Agenda · $shortDate",
                    suggestedPattern = 1,
                    body = """
                        # Daily Agenda · $dateStr

                        ## Top 3 Priorities
                        ☐ 1.
                        ☐ 2.
                        ☐ 3.

                        ## Hourly Schedule
                        08:00 · Morning routine & planning
                        09:00 · Deep work block
                        12:00 · Lunch break
                        14:00 · Meetings / Tasks
                        17:00 · Wrap-up & review
                        20:00 · Personal time

                        ## Notes & Reminders
                        •

                        ## End-of-Day Review
                        > What went well today:
                        > Carry over to tomorrow:
                        #agenda
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "timetable",
                    name = "Timetable / Class Schedule",
                    subtitle = "Weekly course & study blocks (Mon–Sun)",
                    category = TemplateCategory.STUDY,
                    defaultTitle = "Weekly Timetable",
                    suggestedPattern = 2,
                    body = """
                        # Weekly Timetable

                        ## Monday
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Tuesday
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Wednesday
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Thursday
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Friday
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Weekend Review
                        ☐ Assignments & lab prep
                        ☐ Exam revision
                        #timetable
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "meeting",
                    name = "Meeting Notes",
                    subtitle = "Attendees, agenda, decisions & action items",
                    category = TemplateCategory.WORK,
                    defaultTitle = "Meeting · $shortDate",
                    suggestedPattern = 0,
                    body = """
                        # Meeting Notes
                        Date: $dateStr · $timeStr
                        Attendees:

                        ## Agenda
                        1.
                        2.
                        3.

                        ## Discussion Notes
                        •

                        ## Key Decisions
                        > Decision 1:

                        ## Action Items
                        ☐ [Owner] Task · Due:
                        ☐ [Owner] Task · Due:

                        ## Next Meeting
                        • Date & topics:
                        #meeting
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "cornell",
                    name = "Cornell Notes",
                    subtitle = "Cues, lecture notes & concise summary",
                    category = TemplateCategory.STUDY,
                    defaultTitle = "Cornell · $shortDate",
                    suggestedPattern = 1,
                    body = """
                        # Cornell Notes
                        Course / Topic:
                        Date: $shortDate

                        ## Key Questions & Cues (Flashcard-ready)
                        ▸ Main concept | Core definition or answer
                        ▸ Key question | Short explanation

                        ## Detailed Notes
                        • Main point 1:
                        • Main point 2:
                        • Examples / Formulas:

                        ## Summary (2–3 Sentences)
                        >

                        ## Review Checklist
                        ☐ Review within 24 hours
                        ☐ Test with Study Flashcards
                        #cornell
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "weekly",
                    name = "Weekly Planner",
                    subtitle = "Weekly goals, habits & reflection",
                    category = TemplateCategory.PLANNING,
                    defaultTitle = "Weekly Plan · $shortDate",
                    suggestedPattern = 3,
                    body = """
                        # Weekly Planner · $shortDate

                        ## Main Goal of the Week
                        >

                        ## Key Tasks
                        ☐
                        ☐
                        ☐

                        ## Habit Tracker
                        • Study / Focus:
                        • Exercise:
                        • Reading:

                        ## Weekly Reflection
                        • Wins:
                        • Improvements:
                        #weekly
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "study_deck",
                    name = "Study & Exam Prep",
                    subtitle = "Structured for automatic flashcards",
                    category = TemplateCategory.STUDY,
                    defaultTitle = "Exam Prep · $shortDate",
                    suggestedPattern = 1,
                    body = """
                        # Exam Prep Notes

                        ## Core Definitions
                        ▸ Term 1 | Clear definition
                        ▸ Term 2 | Clear definition

                        ## Practice Q&A
                        Q: What is the key principle here?
                        A:

                        ## Weak Topics to Revisit
                        ☐
                        ☐
                        #study
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "project",
                    name = "Project Brief",
                    subtitle = "Objective, milestones, risks & linked notes",
                    category = TemplateCategory.WORK,
                    defaultTitle = "Project Brief",
                    suggestedPattern = 0,
                    body = """
                        # Project Brief

                        ## Objective
                        >

                        ## Milestones
                        ☐ Phase 1:
                        ☐ Phase 2:
                        ☐ Launch:

                        ## Risks & Dependencies
                        •

                        ## Related Notes
                        • [[Meeting]]
                        #project
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "reading",
                    name = "Book / Article Summary",
                    subtitle = "Core thesis, quotes & takeaways",
                    category = TemplateCategory.PERSONAL,
                    defaultTitle = "Reading Notes",
                    suggestedPattern = 0,
                    body = """
                        # Reading Notes
                        Title & Author:

                        ## Core Thesis
                        >

                        ## Favorite Quotes
                        > ""

                        ## Key Takeaways
                        •
                        •

                        ## Actionable Ideas
                        ☐
                        #reading
                    """.trimIndent()
                )
            )
        } else {
            listOf(
                NoteTemplate(
                    id = "agenda",
                    name = "Günlük Ajanda",
                    subtitle = "Öncelikler, saatlik akış ve gün sonu özeti",
                    category = TemplateCategory.PLANNING,
                    defaultTitle = "Ajanda · $shortDate",
                    suggestedPattern = 1,
                    body = """
                        # Günlük Ajanda · $dateStr

                        ## Günün 3 Önceliği
                        ☐ 1.
                        ☐ 2.
                        ☐ 3.

                        ## Saatlik Plan
                        08:00 · Sabah rutini ve planlama
                        09:00 · Odak çalışma bloğu
                        12:00 · Öğle arası
                        14:00 · Toplantılar / Görevler
                        17:00 · Gün sonu toparlama
                        20:00 · Kişisel zaman / Tekrar

                        ## Hatırlatmalar ve Notlar
                        •

                        ## Gün Sonu Değerlendirmesi
                        > Bugün iyi gidenler:
                        > Yarına devredenler:
                        #ajanda
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "timetable",
                    name = "Ders / Haftalık Program",
                    subtitle = "Pazartesi–Pazar zaman çizelgesi ve ders blokları",
                    category = TemplateCategory.STUDY,
                    defaultTitle = "Haftalık Program",
                    suggestedPattern = 2,
                    body = """
                        # Haftalık Ders & Çalışma Programı

                        ## Pazartesi
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Salı
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Çarşamba
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Perşembe
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Cuma
                        • 09:00 - 10:30 ·
                        • 11:00 - 12:30 ·
                        • 14:00 - 16:00 ·

                        ## Hafta Sonu Tekrarı
                        ☐ Ödev ve proje kontrolleri
                        ☐ Sınav / konu tekrarı
                        #program
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "meeting",
                    name = "Toplantı Notları",
                    subtitle = "Katılımcılar, gündem, kararlar ve aksiyonlar",
                    category = TemplateCategory.WORK,
                    defaultTitle = "Toplantı · $shortDate",
                    suggestedPattern = 0,
                    body = """
                        # Toplantı Notları
                        Tarih: $dateStr · $timeStr
                        Katılımcılar:

                        ## Gündem Maddeleri
                        1.
                        2.
                        3.

                        ## Tartışma Notları
                        •

                        ## Alınan Kararlar
                        > Karar 1:

                        ## Aksiyon Maddeleri
                        ☐ [Sorumlu] Görev · Tarih:
                        ☐ [Sorumlu] Görev · Tarih:

                        ## Sonraki Toplantı
                        • Tarih ve konular:
                        #toplanti
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "cornell",
                    name = "Cornell Not Sistemi",
                    subtitle = "İpuçları, ders notları ve özet bölümü",
                    category = TemplateCategory.STUDY,
                    defaultTitle = "Cornell · $shortDate",
                    suggestedPattern = 1,
                    body = """
                        # Cornell Notu
                        Ders / Konu:
                        Tarih: $shortDate

                        ## Anahtar Sorular ve İpuçları (Kart uyumlu)
                        ▸ Ana kavram | Kısa tanım veya cevap
                        ▸ Kritik soru | Özet açıklama

                        ## Ders / Çalışma Notları
                        • Ana nokta 1:
                        • Ana nokta 2:
                        • Örnekler ve formüller:

                        ## Özet (2–3 Cümle)
                        >

                        ## Tekrar Kontrolü
                        ☐ 24 saat içinde gözden geçir
                        ☐ Çalışma Kartları ile kendini test et
                        #cornell
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "weekly",
                    name = "Haftalık Planlayıcı",
                    subtitle = "Haftanın hedefi, görevler ve alışkanlık takibi",
                    category = TemplateCategory.PLANNING,
                    defaultTitle = "Haftalık Plan · $shortDate",
                    suggestedPattern = 3,
                    body = """
                        # Haftalık Planlayıcı · $shortDate

                        ## Haftanın Ana Hedefi
                        >

                        ## Öncelikli Görevler
                        ☐
                        ☐
                        ☐

                        ## Alışkanlık Takibi
                        • Odak çalışma:
                        • Spor / yürüyüş:
                        • Kitap okuma:

                        ## Hafta Sonu Değerlendirmesi
                        • Başarılar:
                        • Geliştirilecek noktalar:
                        #haftalik
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "study_deck",
                    name = "Sınav & Kart Hazırlığı",
                    subtitle = "Çalışma kartlarıyla birebir uyumlu yapı",
                    category = TemplateCategory.STUDY,
                    defaultTitle = "Sınav Hazırlık · $shortDate",
                    suggestedPattern = 1,
                    body = """
                        # Sınav Hazırlık Notu

                        ## Temel Kavramlar
                        ▸ Kavram 1 | Net tanımı
                        ▸ Kavram 2 | Net tanımı

                        ## Örnek Soru – Cevap
                        Soru: Bu konudaki temel ilke nedir?
                        Cevap:

                        ## Eksik Konular
                        ☐
                        ☐
                        #calisma
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "project",
                    name = "Proje Özeti",
                    subtitle = "Amaç, kilometre taşları, riskler ve bağlantılar",
                    category = TemplateCategory.WORK,
                    defaultTitle = "Proje Özeti",
                    suggestedPattern = 0,
                    body = """
                        # Proje Özeti

                        ## Amaç ve Kapsam
                        >

                        ## Kilometre Taşları
                        ☐ Aşama 1:
                        ☐ Aşama 2:
                        ☐ Teslim:

                        ## Riskler ve Notlar
                        •

                        ## İlgili Notlar
                        • [[Toplantı]]
                        #proje
                    """.trimIndent()
                ),
                NoteTemplate(
                    id = "reading",
                    name = "Kitap / Makale Özeti",
                    subtitle = "Ana fikir, alıntılar ve kişisel çıkarımlar",
                    category = TemplateCategory.PERSONAL,
                    defaultTitle = "Okuma Notu",
                    suggestedPattern = 0,
                    body = """
                        # Okuma Notları
                        Eser ve Yazar:

                        ## Ana Fikir
                        >

                        ## Önemli Alıntılar
                        > ""

                        ## Temel Çıkarımlar
                        •
                        •

                        ## Uygulanacak Fikirler
                        ☐
                        #okuma
                    """.trimIndent()
                )
            )
        }
    }

    fun applyTemplate(current: Note, template: NoteTemplate, mode: TemplateApplyMode): Note {
        return when (mode) {
            TemplateApplyMode.REPLACE -> current.copy(
                title = current.title.ifBlank { template.defaultTitle },
                body = template.body,
                sheet = if (current.sheet.pattern == 0 && template.suggestedPattern != 0) {
                    current.sheet.copy(pattern = template.suggestedPattern)
                } else {
                    current.sheet
                }
            )
            TemplateApplyMode.APPEND -> current.copy(
                title = current.title.ifBlank { template.defaultTitle },
                body = if (current.body.isBlank()) template.body else "${current.body.trimEnd()}\n\n${template.body}"
            )
            TemplateApplyMode.NEW_NOTE -> Note(
                parent = current.parent,
                inbox = current.inbox,
                title = template.defaultTitle,
                body = template.body,
                sheet = Sheet(light = current.sheet.light, pattern = template.suggestedPattern)
            )
        }
    }
}

private fun templateIcon(id: String): ImageVector = when (id) {
    "agenda" -> Icons.Rounded.ViewAgenda
    "timetable" -> Icons.Rounded.CalendarViewWeek
    "meeting" -> Icons.Rounded.Groups
    "cornell" -> Icons.Rounded.School
    "weekly" -> Icons.Rounded.EventNote
    "reading" -> Icons.Rounded.MenuBook
    else -> Icons.Rounded.DashboardCustomize
}

@Composable
internal fun Library.QuickTemplateStrip(
    draft: Note,
    change: (Note) -> Unit,
    onOpenGallery: () -> Unit
) {
    val templates = remember(en) { TemplateGallery.all(en) }
    val featuredIds = remember { listOf("agenda", "timetable", "meeting", "cornell") }
    val featured = remember(templates) { featuredIds.mapNotNull { id -> templates.find { it.id == id } } }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 8.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        featured.forEach { tpl ->
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Lift)
                    .border(1.dp, Line, CircleShape)
                    .clickable {
                        change(TemplateGallery.applyTemplate(draft, tpl, TemplateApplyMode.REPLACE))
                        toast(t("${tpl.name} uygulandı", "${tpl.name} applied"))
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(templateIcon(tpl.id), null, tint = Gold, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text(tpl.name, style = Small, color = Paper)
            }
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(Gold.copy(alpha = 0.14f))
                .border(1.dp, Gold.copy(alpha = 0.45f), CircleShape)
                .clickable { onOpenGallery() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.DashboardCustomize, null, tint = Gold, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(t("Tüm şablonlar", "All templates"), style = Small.copy(fontWeight = FontWeight.Bold), color = Gold)
        }
    }
}

@Composable
fun Library.TemplateControls(
    draft: Note,
    change: (Note) -> Unit,
    onCreateNote: ((Note) -> Unit)? = null
) {
    var open by remember { mutableStateOf(false) }
    Action(
        icon = Icons.Rounded.DashboardCustomize,
        hint = t("Şablon galerisi", "Template gallery"),
        tint = Paper
    ) {
        open = true
    }
    if (open) {
        TemplateGalleryDialog(
            hasExistingContent = draft.body.isNotBlank() || draft.title.isNotBlank(),
            allowNewNote = onCreateNote != null,
            onApply = { template, mode ->
                open = false
                if (mode == TemplateApplyMode.NEW_NOTE && onCreateNote != null) {
                    val created = TemplateGallery.applyTemplate(draft, template, TemplateApplyMode.NEW_NOTE)
                    save(created)
                    toast(t("Yeni şablon notu oluşturuldu", "Created note from template"))
                    onCreateNote(created)
                } else {
                    change(TemplateGallery.applyTemplate(draft, template, mode))
                    toast(t("${template.name} uygulandı", "${template.name} applied"))
                }
            },
            onDismiss = { open = false }
        )
    }
}

@Composable
fun Library.TemplateGalleryDialog(
    hasExistingContent: Boolean,
    allowNewNote: Boolean = false,
    onApply: (NoteTemplate, TemplateApplyMode) -> Unit,
    onDismiss: () -> Unit
) {
    val templates = remember(en) { TemplateGallery.all(en) }
    var category by remember { mutableStateOf(TemplateCategory.ALL) }
    var selected by remember { mutableStateOf<NoteTemplate?>(null) }

    val filtered = remember(templates, category) {
        if (category == TemplateCategory.ALL) templates else templates.filter { it.category == category }
    }

    fun categoryLabel(c: TemplateCategory): String = when (c) {
        TemplateCategory.ALL -> t("Tümü", "All")
        TemplateCategory.PLANNING -> t("Planlama", "Planning")
        TemplateCategory.STUDY -> t("Eğitim", "Study")
        TemplateCategory.WORK -> t("İş", "Work")
        TemplateCategory.PERSONAL -> t("Kişisel", "Personal")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .clip(Round)
                    .background(CardBg)
                    .border(1.dp, Line, Round)
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.DashboardCustomize, null, tint = Gold, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            t("Şablon Galerisi", "Template Gallery"),
                            style = Heading.copy(fontSize = 18.sp, lineHeight = 22.sp),
                            color = Paper
                        )
                        Text(
                            t(
                                "Ajanda, ders programı, toplantı, Cornell ve daha fazlası",
                                "Agenda, timetable, meeting, Cornell and more"
                            ),
                            style = Small,
                            color = Meta,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
                }

                Spacer(Modifier.height(12.dp))

                if (selected == null) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TemplateCategory.entries.forEach { cat ->
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (category == cat) Gold else Lift)
                                    .clickable { category = cat }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    categoryLabel(cat),
                                    style = Small.copy(fontWeight = FontWeight.Bold),
                                    color = if (category == cat) Ink else Paper
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    LazyColumn(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.id }) { tpl ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Lift)
                                    .border(1.dp, Line, RoundedCornerShape(14.dp))
                                    .clickable { selected = tpl }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Gold.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(templateIcon(tpl.id), null, tint = Gold, modifier = Modifier.size(22.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        tpl.name,
                                        style = Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                        color = Paper
                                    )
                                    Text(
                                        tpl.subtitle,
                                        style = Small,
                                        color = Meta,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val tpl = selected!!
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(templateIcon(tpl.id), null, tint = Gold, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            tpl.name,
                            style = Body.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                            color = Paper,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { selected = null }) {
                            Text(t("← Tüm şablonlar", "← All templates"), color = Gold)
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 260.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Ink)
                            .border(1.dp, Line, RoundedCornerShape(12.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            tpl.body,
                            style = Small.copy(fontSize = 13.sp, lineHeight = 19.sp),
                            color = Paper
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    if (!hasExistingContent) {
                        Button(
                            onClick = { onApply(tpl, TemplateApplyMode.REPLACE) },
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                        ) {
                            Text(t("Şablonu Uygula", "Apply Template"), fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = { onApply(tpl, TemplateApplyMode.APPEND) },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                        ) {
                            Text(t("Notun Sonuna Ekle", "Append to Note"), fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onApply(tpl, TemplateApplyMode.REPLACE) },
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = CircleShape
                            ) {
                                Text(t("Üzerine Yaz", "Replace"), color = Paper, maxLines = 1)
                            }
                            if (allowNewNote) {
                                OutlinedButton(
                                    onClick = { onApply(tpl, TemplateApplyMode.NEW_NOTE) },
                                    modifier = Modifier.weight(1f).height(42.dp),
                                    shape = CircleShape
                                ) {
                                    Icon(Icons.Rounded.NoteAdd, null, tint = Gold, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(t("Yeni Not", "New Note"), color = Gold, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = Line)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text(t("Kapat", "Close"), color = Paper)
                    }
                }
            }
        }
    }
}
