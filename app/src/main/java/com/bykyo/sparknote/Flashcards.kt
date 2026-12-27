package com.bykyo.sparknote

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

enum class FlashcardKind {
    QA,
    TOGGLE,
    DEFINITION,
    HEADING,
    CLOZE
}

data class Flashcard(
    val id: String,
    val front: String,
    val back: String,
    val kind: FlashcardKind
)

object FlashcardEngine {
    private const val PREFS = "sparknote_flashcards"
    private val qaQuestionRegex = Regex("""^(?:S|Soru|Q|Question)\s*[:\-–—]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val qaAnswerRegex = Regex("""^(?:C|Cevap|A|Answer)\s*[:\-–—]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val defRegex = Regex("""^([^:–—=]{2,72}?)\s*(?:::|—|–|:\s+|=)\s*(.{3,})$""")
    private val timePrefixRegex = Regex("""^\d{1,2}[:.]\d{2}\b""")
    private val urlPrefixRegex = Regex("""^https?://""", RegexOption.IGNORE_CASE)
    private val linkRegex = Regex("""\[\[([^\]\n]+)]]""")
    private val codeRegex = Regex("""`([^`\n]{2,48})`""")

    fun extract(title: String, body: String, en: Boolean): List<Flashcard> {
        val rawLines = body.lines()
        val cards = ArrayList<Flashcard>()
        val seen = HashSet<String>()

        fun addCard(front: String, back: String, kind: FlashcardKind) {
            val f = front.trim().trimStart('•', '-', '*', '☐', '☑', '→', '○', '●', ' ').trim()
            val b = back.trim()
            if (f.length < 2 || b.length < 2 || f.equals(b, ignoreCase = true)) return
            val key = "${f.lowercase()}|${b.lowercase()}"
            if (seen.add(key)) {
                cards.add(Flashcard(id = key.hashCode().toString(), front = f, back = b, kind = kind))
            }
        }

        // 1. Pass: Toggle blocks, explicit Q/A pairs, Question? + answer lines, and Definition lines
        var i = 0
        while (i < rawLines.size) {
            val line = rawLines[i].trim()
            if (line.isEmpty()) {
                i++
                continue
            }

            // SparkNote Toggle block: "▸ Term | Explanation"
            if (line.startsWith("▸ ") && line.contains(" | ")) {
                val term = line.drop(2).substringBefore(" | ")
                val explanation = line.substringAfter(" | ")
                addCard(term, explanation, FlashcardKind.TOGGLE)
                i++
                continue
            }

            // Explicit S:/C: or Soru:/Cevap: or Q:/A:
            val qMatch = qaQuestionRegex.matchEntire(line)
            if (qMatch != null) {
                val question = qMatch.groupValues[1].trim()
                val answerLines = ArrayList<String>()
                var j = i + 1
                while (j < rawLines.size) {
                    val next = rawLines[j].trim()
                    if (next.isEmpty()) break
                    val aMatch = qaAnswerRegex.matchEntire(next)
                    if (aMatch != null) {
                        answerLines.add(aMatch.groupValues[1].trim())
                        j++
                        break
                    } else if (qaQuestionRegex.matches(next) || next.startsWith("#")) {
                        break
                    } else {
                        answerLines.add(next)
                        j++
                    }
                }
                if (answerLines.isNotEmpty()) {
                    addCard(question, answerLines.joinToString("\n"), FlashcardKind.QA)
                    i = j
                    continue
                }
            }

            // Line ending with '?' followed by answer line(s)
            val cleanedLine = line.trimStart('•', '-', '*', '☐', '☑', '→', ' ').trim()
            if (cleanedLine.endsWith("?") && cleanedLine.length >= 6 && !cleanedLine.startsWith("#")) {
                var j = i + 1
                while (j < rawLines.size && rawLines[j].isBlank()) j++
                if (j < rawLines.size) {
                    val next = rawLines[j].trim()
                    if (!next.startsWith("#") && !next.endsWith("?")) {
                        val aMatch = qaAnswerRegex.matchEntire(next)
                        val ans = aMatch?.groupValues?.get(1)?.trim() ?: next.trimStart('•', '-', '*', '→', ' ').trim()
                        addCard(cleanedLine, ans, FlashcardKind.QA)
                        i = j + 1
                        continue
                    }
                }
            }

            // Definition lines: "Term: Explanation", "Term :: Explanation", "Term — Explanation"
            if (!cleanedLine.startsWith("#") &&
                !cleanedLine.startsWith(">") &&
                !timePrefixRegex.containsMatchIn(cleanedLine) &&
                !urlPrefixRegex.containsMatchIn(cleanedLine)
            ) {
                val defMatch = defRegex.matchEntire(cleanedLine)
                if (defMatch != null) {
                    val left = defMatch.groupValues[1].trim()
                    val right = defMatch.groupValues[2].trim()
                    val wordCount = left.split(Regex("""\s+""")).size
                    if (wordCount <= 7 && !left.equals("http", true) && !left.equals("https", true) && !right.startsWith("//")) {
                        addCard(left, right, FlashcardKind.DEFINITION)
                    }
                }
            }

            i++
        }

        // 2. Pass: Markdown headings + section content
        var hIdx = 0
        while (hIdx < rawLines.size) {
            val line = rawLines[hIdx].trim()
            if (line.startsWith("# ") || line.startsWith("## ") || line.startsWith("### ")) {
                val heading = line.trimStart('#').trim()
                val contentLines = ArrayList<String>()
                var j = hIdx + 1
                while (j < rawLines.size) {
                    val sub = rawLines[j].trim()
                    if (sub.startsWith("# ") || sub.startsWith("## ") || sub.startsWith("### ")) break
                    if (sub.isNotEmpty() && !sub.startsWith("▸ ")) {
                        contentLines.add(sub)
                    }
                    j++
                }
                if (heading.isNotEmpty() && contentLines.isNotEmpty()) {
                    val joined = contentLines.take(5).joinToString("\n").take(360)
                    addCard(heading, joined, FlashcardKind.HEADING)
                }
                hIdx = j
            } else {
                hIdx++
            }
        }

        // 3. Pass: Cloze cards for [[linked terms]] and `code` tokens
        for (raw in rawLines) {
            val line = raw.trim()
            if (line.length < 18 || line.startsWith("#")) continue
            val linkMatch = linkRegex.find(line)
            if (linkMatch != null) {
                val term = linkMatch.groupValues[1].trim()
                val masked = line.replace(linkMatch.value, "______")
                if (term.isNotEmpty() && masked != "______") {
                    addCard(masked, term, FlashcardKind.CLOZE)
                }
            } else {
                val codeMatch = codeRegex.find(line)
                if (codeMatch != null) {
                    val term = codeMatch.groupValues[1].trim()
                    val masked = line.replace(codeMatch.value, "______")
                    if (term.isNotEmpty() && masked != "______") {
                        addCard(masked, term, FlashcardKind.CLOZE)
                    }
                }
            }
        }

        // 4. Fallback: If note has prose paragraphs but no explicit syntax yet, create title/paragraph cards
        if (cards.isEmpty() && body.isNotBlank()) {
            val sentences = body
                .replace("\r\n", "\n")
                .split(Regex("""(?<=[.!?])\s+|\n+"""))
                .map { it.trim().trimStart('•', '-', '*', '☐', '☑', ' ').trim() }
                .filter { it.length >= 20 && !it.startsWith("#") }

            sentences.take(8).forEach { sentence ->
                val words = sentence.split(Regex("""\s+"""))
                val keyword = words
                    .map { it.trim(',', '.', ';', ':', '!', '?', '"', '\'', '(', ')') }
                    .filter { it.length >= 6 && it.any(Char::isLetter) }
                    .maxByOrNull { it.length }
                if (keyword != null) {
                    val prompt = sentence.replaceFirst(keyword, "______")
                    addCard(prompt, keyword, FlashcardKind.CLOZE)
                }
            }
            if (cards.isEmpty() && title.isNotBlank()) {
                val prompt = if (en) "Key notes for: $title" else "$title hakkında temel notlar"
                addCard(prompt, body.trim().take(360), FlashcardKind.HEADING)
            }
        }

        return cards.take(40)
    }

    fun loadMastered(context: Context, noteId: Long): Set<String> {
        val prefs = context.getSharedPreferences(PREFS, 0)
        return prefs.getStringSet("mastered_$noteId", emptySet()).orEmpty().toSet()
    }

    fun saveMastered(context: Context, noteId: Long, mastered: Set<String>) {
        val prefs = context.getSharedPreferences(PREFS, 0)
        prefs.edit().putStringSet("mastered_$noteId", mastered).apply()
    }
}

@Composable
fun Library.FlashcardsControls(
    note: Note,
    readOnly: Boolean,
    change: (Note) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Action(
        icon = Icons.Rounded.Style,
        hint = t("Çalışma kartları", "Study flashcards"),
        tint = Paper
    ) {
        open = true
    }
    if (open) {
        FlashcardsDialog(
            note = note,
            readOnly = readOnly,
            change = change,
            onDismiss = { open = false }
        )
    }
}

@Composable
fun Library.FlashcardsDialog(
    note: Note,
    readOnly: Boolean,
    change: (Note) -> Unit,
    onDismiss: () -> Unit
) {
    val baseCards = remember(note.title, note.body, en) {
        FlashcardEngine.extract(note.title, note.body, en)
    }
    var deck by remember(baseCards) { mutableStateOf(baseCards) }
    var mastered by remember(note.id) { mutableStateOf(FlashcardEngine.loadMastered(context, note.id)) }
    var reviewQueue by remember(baseCards) { mutableStateOf(baseCards.indices.toList()) }
    var cursor by remember(baseCards) { mutableIntStateOf(0) }
    var flipped by remember { mutableStateOf(false) }
    var swapped by remember { mutableStateOf(false) }
    var listMode by remember { mutableStateOf(false) }
    var addDialog by remember { mutableStateOf(false) }
    var sessionKnown by remember(baseCards) { mutableIntStateOf(0) }
    var sessionAgain by remember(baseCards) { mutableIntStateOf(0) }

    fun updateMastered(next: Set<String>) {
        mastered = next
        FlashcardEngine.saveMastered(context, note.id, next)
    }

    fun restart(onlyUnmastered: Boolean = false) {
        val indices = if (onlyUnmastered) {
            deck.indices.filter { deck[it].id !in mastered }.ifEmpty { deck.indices.toList() }
        } else {
            deck.indices.toList()
        }
        reviewQueue = indices
        cursor = 0
        flipped = false
        sessionKnown = 0
        sessionAgain = 0
    }

    fun kindBadge(kind: FlashcardKind): String = when (kind) {
        FlashcardKind.QA -> t("Soru · Cevap", "Q · A")
        FlashcardKind.TOGGLE -> t("Katlanır Kart", "Toggle Card")
        FlashcardKind.DEFINITION -> t("Tanım", "Definition")
        FlashcardKind.HEADING -> t("Bölüm", "Section")
        FlashcardKind.CLOZE -> t("Boşluk Doldurma", "Cloze")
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
                    .widthIn(max = 540.dp)
                    .fillMaxWidth()
                    .clip(Round)
                    .background(CardBg)
                    .border(1.dp, Line, Round)
                    .padding(16.dp)
            ) {
                // Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.School, null, tint = Gold, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            t("Çalışma Kartları", "Study Flashcards"),
                            style = Heading.copy(fontSize = 18.sp, lineHeight = 22.sp),
                            color = Paper
                        )
                        val masteredCount = deck.count { it.id in mastered }
                        Text(
                            t(
                                "${deck.size} kart  ·  $masteredCount öğrenildi",
                                "${deck.size} cards  ·  $masteredCount mastered"
                            ),
                            style = Small,
                            color = Meta
                        )
                    }
                    if (!readOnly) {
                        Action(Icons.Rounded.Add, t("Kart ekle", "Add card"), Gold) { addDialog = true }
                    }
                    Action(
                        icon = if (listMode) Icons.Rounded.ViewCarousel else Icons.Rounded.ViewList,
                        hint = if (listMode) t("Çalışma görünümü", "Study view") else t("Tüm kartlar", "All cards"),
                        tint = Paper
                    ) { listMode = !listMode }
                    Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
                }

                Spacer(Modifier.height(10.dp))

                if (deck.isEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Ink)
                            .border(1.dp, Line, RoundedCornerShape(14.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Style, null, tint = Gold, modifier = Modifier.size(38.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            t("Bu nottan henüz kart çıkarılamadı", "No flashcards generated yet"),
                            style = Body.copy(fontWeight = FontWeight.Bold),
                            color = Paper,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            t(
                                "Notta 'Kavram: Açıklama', 'Soru: ... / Cevap: ...', '# Başlık' veya '▸ Soru | Cevap' biçiminde satırlar yazdığında kartlar otomatik oluşur.",
                                "Write lines like 'Term: Definition', 'Q: ... / A: ...', '# Heading', or '▸ Front | Back' to auto-generate flashcards."
                            ),
                            style = Small.copy(lineHeight = 18.sp),
                            color = Meta,
                            textAlign = TextAlign.Center
                        )
                        if (!readOnly) {
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = { addDialog = true },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                            ) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(t("İlk Kartı Ekle", "Add First Card"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else if (listMode) {
                    LazyColumn(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(deck, key = { idx, c -> "${c.id}_$idx" }) { idx, card ->
                            val isKnown = card.id in mastered
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Lift)
                                    .border(1.dp, if (isKnown) Gold.copy(alpha = 0.45f) else Line, RoundedCornerShape(12.dp))
                                    .clickable {
                                        updateMastered(if (isKnown) mastered - card.id else mastered + card.id)
                                    }
                                    .padding(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${idx + 1}. ${kindBadge(card.kind)}",
                                        style = Small,
                                        color = Gold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        null,
                                        tint = if (isKnown) Gold else Meta.copy(alpha = 0.4f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(card.front, style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold), color = Paper)
                                Spacer(Modifier.height(4.dp))
                                Text(card.back, style = Small.copy(fontSize = 13.sp, lineHeight = 18.sp), color = Meta)
                            }
                        }
                    }
                } else {
                    // Study Controls Strip
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val totalSteps = reviewQueue.size.coerceAtLeast(1)
                        val doneSteps = cursor.coerceAtMost(totalSteps)
                        Text(
                            t("Kart $doneSteps / $totalSteps", "Card $doneSteps / $totalSteps"),
                            style = Small,
                            color = Meta
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (swapped) Gold else Lift)
                                    .clickable { swapped = !swapped; flipped = false }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, null, tint = if (swapped) Ink else Paper, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(t("Ters", "Swap"), style = Small, color = if (swapped) Ink else Paper)
                            }
                            Row(
                                Modifier
                                    .clip(CircleShape)
                                    .background(Lift)
                                    .clickable {
                                        deck = deck.shuffled()
                                        restart(false)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Shuffle, null, tint = Gold, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(t("Karıştır", "Shuffle"), style = Small, color = Paper)
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (reviewQueue.isEmpty()) 1f
                            else (cursor.toFloat() / reviewQueue.size.toFloat()).coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = Gold,
                        trackColor = Lift
                    )

                    Spacer(Modifier.height(14.dp))

                    if (cursor >= reviewQueue.size) {
                        // Session complete screen
                        val totalRated = (sessionKnown + sessionAgain).coerceAtLeast(1)
                        val accuracy = ((sessionKnown * 100f) / totalRated).toInt()
                        val remainingUnmastered = deck.count { it.id !in mastered }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Ink)
                                .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = Gold, modifier = Modifier.size(44.dp))
                            Spacer(Modifier.height(10.dp))
                            Text(
                                t("Oturum Tamamlandı!", "Session Complete!"),
                                style = Heading.copy(fontSize = 20.sp),
                                color = Paper
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                t(
                                    "Biliyorum: $sessionKnown  ·  Tekrar: $sessionAgain  ·  Başarı: %$accuracy",
                                    "Known: $sessionKnown  ·  Again: $sessionAgain  ·  Accuracy: $accuracy%"
                                ),
                                style = Small,
                                color = Meta,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            if (remainingUnmastered > 0) {
                                Button(
                                    onClick = { restart(onlyUnmastered = true) },
                                    modifier = Modifier.fillMaxWidth().height(44.dp),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                                ) {
                                    Text(
                                        t("Kalan $remainingUnmastered Kartı Tekrar Et", "Review $remainingUnmastered Remaining Cards"),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            TextButton(onClick = { restart(onlyUnmastered = false) }) {
                                Icon(Icons.Rounded.Refresh, null, tint = Gold, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(t("Tüm Desteyi Baştan Çalış", "Restart Full Deck"), color = Paper)
                            }
                        }
                    } else {
                        val card = deck[reviewQueue[cursor]]
                        val frontText = if (swapped) card.back else card.front
                        val backText = if (swapped) card.front else card.back
                        val isKnown = card.id in mastered
                        val scale by animateFloatAsState(
                            targetValue = if (flipped) 1f else 0.99f,
                            animationSpec = tween(180),
                            label = "cardScale"
                        )

                        // Interactive Flashcard Surface
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 210.dp, max = 300.dp)
                                .graphicsLayer { scaleX = scale; scaleY = scale }
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (flipped) Lift else Ink)
                                .border(
                                    width = 1.5.dp,
                                    color = if (flipped) Gold else Line,
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .clickable { flipped = !flipped }
                                .padding(18.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = (if (flipped) t("CEVAP", "ANSWER") else t("SORU", "PROMPT")) +
                                        "  ·  " + kindBadge(card.kind),
                                    style = Small.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                                    color = if (flipped) Gold else Meta
                                )
                                if (isKnown) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = Gold, modifier = Modifier.size(16.dp))
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            Text(
                                text = if (flipped) backText else frontText,
                                style = if (flipped) {
                                    Body.copy(fontSize = 16.sp, lineHeight = 24.sp)
                                } else {
                                    Heading.copy(fontSize = 19.sp, lineHeight = 26.sp)
                                },
                                color = Paper,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(Modifier.height(14.dp))

                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Flip, null, tint = Meta, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (flipped) t("Soruyu görmek için dokun", "Tap to view prompt")
                                    else t("Cevabı görmek için dokun", "Tap to reveal answer"),
                                    style = Small,
                                    color = Meta
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        if (!flipped) {
                            Button(
                                onClick = { flipped = true },
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                            ) {
                                Icon(Icons.Rounded.Flip, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(t("Cevabı Göster", "Show Answer"), fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Again (re-queue card later)
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .clip(CircleShape)
                                        .background(Danger.copy(alpha = 0.16f))
                                        .border(1.dp, Danger.copy(alpha = 0.6f), CircleShape)
                                        .clickable {
                                            sessionAgain++
                                            updateMastered(mastered - card.id)
                                            val currentCardIdx = reviewQueue[cursor]
                                            reviewQueue = reviewQueue + currentCardIdx
                                            cursor++
                                            flipped = false
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(t("Tekrar Et", "Again"), style = Small.copy(fontWeight = FontWeight.Bold), color = Danger)
                                }

                                // Hard (advance without marking mastered)
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .clip(CircleShape)
                                        .background(Lift)
                                        .border(1.dp, Line, CircleShape)
                                        .clickable {
                                            sessionAgain++
                                            updateMastered(mastered - card.id)
                                            cursor++
                                            flipped = false
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(t("Zor", "Hard"), style = Small.copy(fontWeight = FontWeight.Bold), color = Paper)
                                }

                                // Known (mark mastered)
                                Box(
                                    Modifier
                                        .weight(1.2f)
                                        .height(46.dp)
                                        .clip(CircleShape)
                                        .background(Gold)
                                        .clickable {
                                            sessionKnown++
                                            updateMastered(mastered + card.id)
                                            cursor++
                                            flipped = false
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(t("Biliyorum ✓", "Known ✓"), style = Small.copy(fontWeight = FontWeight.Bold), color = Ink)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (addDialog) {
        var front by remember { mutableStateOf("") }
        var back by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addDialog = false },
            title = { Text(t("Yeni Çalışma Kartı", "New Flashcard")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = front,
                        onValueChange = { front = it },
                        label = { Text(t("Ön yüz (Soru / Kavram)", "Front (Question / Term)")) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = back,
                        onValueChange = { back = it },
                        label = { Text(t("Arka yüz (Cevap / Açıklama)", "Back (Answer / Explanation)")) },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        t("Kart nota '▸ Soru | Cevap' biçiminde eklenir.", "Saved to note as '▸ Front | Back'."),
                        style = Small,
                        color = Meta
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val f = front.trim().replace("|", "-")
                        val b = back.trim().replace("\n", " ")
                        val line = "▸ $f | $b"
                        val nextBody = if (note.body.isBlank()) line else "${note.body}\n$line"
                        change(note.copy(body = nextBody))
                        addDialog = false
                        toast(t("Kart nota eklendi", "Card added to note"))
                    },
                    enabled = front.isNotBlank() && back.isNotBlank()
                ) {
                    Text(t("Ekle", "Add"), color = Gold)
                }
            },
            dismissButton = {
                TextButton(onClick = { addDialog = false }) {
                    Text(t("İptal", "Cancel"))
                }
            }
        )
    }
}
