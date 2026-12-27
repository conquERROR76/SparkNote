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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale

data class ResolvedNoteLink(
    val rawTitle: String,
    val target: Note?
)

object NoteLinks {
    private val linkRegex = Regex("""\[\[([^\]\n]+)]]""")
    private val openBracketRegex = Regex("""\[\[([^\]\n]*)$""")

    private fun localeFor(en: Boolean): Locale =
        if (en) Locale.ENGLISH else Locale.forLanguageTag("tr-TR")

    fun normalizeTitle(title: String, en: Boolean): String =
        title.trim().replace(Regex("""\s+"""), " ").lowercase(localeFor(en))

    fun extractLinkTitles(body: String): List<String> {
        if (body.isEmpty() || !body.contains("[[")) return emptyList()
        val seen = LinkedHashSet<String>()
        linkRegex.findAll(body).forEach { match ->
            val clean = match.groupValues[1].trim()
            if (clean.isNotEmpty()) seen.add(clean)
        }
        return seen.toList()
    }

    /**
     * Detects an in-progress `[[query` token at the end of the note body (or at the end of any line
     * if it is the last unclosed `[[` token) so the inline autocomplete bar can appear.
     */
    fun activeLinkQuery(body: String): String? {
        if (!body.contains("[[")) return null
        val match = openBracketRegex.find(body) ?: return null
        val query = match.groupValues[1]
        if (query.length > 60) return null
        return query
    }

    fun applyAutocomplete(body: String, targetTitle: String): String {
        val clean = targetTitle.trim()
        if (clean.isEmpty()) return body
        val match = openBracketRegex.find(body) ?: return appendLink(body, clean)
        val prefix = body.substring(0, match.range.first)
        return "$prefix[[$clean]] "
    }

    fun appendLink(body: String, targetTitle: String): String {
        val clean = targetTitle.trim()
        if (clean.isEmpty()) return body
        val token = "[[$clean]]"
        return when {
            body.isEmpty() -> token
            body.endsWith(" ") || body.endsWith("\n") -> "$body$token"
            else -> "$body $token"
        }
    }

    fun resolveLink(
        rawTitle: String,
        notes: List<Note>,
        hidden: Set<Long>,
        en: Boolean
    ): Note? {
        val needle = normalizeTitle(rawTitle, en)
        if (needle.isEmpty()) return null
        return notes.firstOrNull { candidate ->
            candidate.kind == Kind.PAGE &&
                candidate.trash == 0L &&
                candidate.id !in hidden &&
                normalizeTitle(candidate.title, en) == needle
        }
    }

    fun resolveAll(
        body: String,
        currentId: Long,
        notes: List<Note>,
        hidden: Set<Long>,
        en: Boolean
    ): List<ResolvedNoteLink> {
        val pool = notes.filter {
            it.kind == Kind.PAGE && it.trash == 0L && it.id != currentId && it.id !in hidden
        }
        return extractLinkTitles(body).map { raw ->
            ResolvedNoteLink(raw, resolveLink(raw, pool, hidden, en))
        }
    }

    fun suggestTargets(
        query: String,
        currentId: Long,
        notes: List<Note>,
        hidden: Set<Long>,
        en: Boolean,
        limit: Int = 8
    ): List<Note> {
        val q = normalizeTitle(query, en)
        val candidates = notes.filter {
            it.kind == Kind.PAGE &&
                it.trash == 0L &&
                it.id != currentId &&
                it.id !in hidden &&
                it.title.isNotBlank()
        }
        if (q.isEmpty()) return candidates.sortedByDescending { it.modified }.take(limit)
        return candidates
            .mapNotNull { note ->
                val norm = normalizeTitle(note.title, en)
                val rank = when {
                    norm == q -> 0
                    norm.startsWith(q) -> 1
                    norm.contains(q) -> 2
                    else -> return@mapNotNull null
                }
                rank to note
            }
            .sortedWith(compareBy<Pair<Int, Note>> { it.first }.thenByDescending { it.second.modified })
            .take(limit)
            .map { it.second }
    }
}

@Composable
internal fun Library.NoteLinkAutocompleteBar(
    draft: Note,
    hidden: Set<Long>,
    change: (Note) -> Unit,
    onCreateNote: (String) -> Unit
) {
    val activeQuery = remember(draft.body) { NoteLinks.activeLinkQuery(draft.body) } ?: return
    val suggestions = remember(activeQuery, notes, draft.id, hidden, en) {
        NoteLinks.suggestTargets(activeQuery, draft.id, notes, hidden, en, limit = 6)
    }
    val trimmedQuery = activeQuery.trim()
    val hasExact = remember(trimmedQuery, suggestions, en) {
        trimmedQuery.isNotEmpty() && suggestions.any {
            NoteLinks.normalizeTitle(it.title, en) == NoteLinks.normalizeTitle(trimmedQuery, en)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CardBg)
            .border(1.dp, Gold.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Link, null, tint = Gold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (trimmedQuery.isEmpty()) {
                    t("Not bağlantısı ekle [[...]]", "Insert note link [[...]]")
                } else {
                    t("Bağlantı önerileri: \"$trimmedQuery\"", "Link suggestions: \"$trimmedQuery\"")
                },
                style = Small.copy(fontWeight = FontWeight.Bold),
                color = Gold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            suggestions.forEach { target ->
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Lift)
                        .clickable {
                            change(draft.copy(body = NoteLinks.applyAutocomplete(draft.body, target.title)))
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.NorthEast, null, tint = Gold, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = target.title,
                        style = Small,
                        color = Paper,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trimmedQuery.isNotEmpty() && !hasExact) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Gold.copy(alpha = 0.16f))
                        .border(1.dp, Gold.copy(alpha = 0.5f), CircleShape)
                        .clickable {
                            change(draft.copy(body = NoteLinks.applyAutocomplete(draft.body, trimmedQuery)))
                            onCreateNote(trimmedQuery)
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, null, tint = Gold, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = t("Oluştur: $trimmedQuery", "Create: $trimmedQuery"),
                        style = Small.copy(fontWeight = FontWeight.Bold),
                        color = Gold,
                        maxLines = 1
                    )
                }
            }
            if (suggestions.isEmpty() && trimmedQuery.isEmpty()) {
                Text(
                    text = t("Başlıklı başka not yok. Başlık yazıp oluşturabilirsin.", "No other titled notes. Type a title to create."),
                    style = Small,
                    color = Meta
                )
            }
        }
    }
}

@Composable
internal fun Library.NoteLinksStrip(
    draft: Note,
    hidden: Set<Long>,
    onOpenNote: (Note) -> Unit,
    onCreateAndOpen: (String) -> Unit
) {
    val outgoing = remember(draft.body, draft.id, notes, hidden, en) {
        NoteLinks.resolveAll(draft.body, draft.id, notes, hidden, en)
    }
    val backlinks by produceState<List<Note>>(emptyList(), draft.title, draft.id, notes, hidden, en) {
        val cleanTitle = draft.title.trim()
        if (cleanTitle.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        val token = "[[$cleanTitle]]"
        val matchedIds = runCatching { backlinks(token) }.getOrDefault(emptySet())
        value = notes.filter { n ->
            n.id != draft.id &&
                n.kind == Kind.PAGE &&
                n.trash == 0L &&
                n.id !in hidden &&
                n.id in matchedIds
        }.sortedByDescending { it.modified }
    }

    if (outgoing.isEmpty() && backlinks.isEmpty()) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        outgoing.forEach { link ->
            val exists = link.target != null
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (exists) Lift else CardBg)
                    .border(
                        1.dp,
                        if (exists) Gold.copy(alpha = 0.55f) else Line,
                        CircleShape
                    )
                    .clickable {
                        if (link.target != null) onOpenNote(link.target)
                        else onCreateAndOpen(link.rawTitle)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (exists) Icons.Rounded.NorthEast else Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (exists) Gold else Meta,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = link.rawTitle,
                    style = Small.copy(fontWeight = FontWeight.Medium),
                    color = if (exists) Paper else Meta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (backlinks.isNotEmpty()) {
            backlinks.forEach { source ->
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Gold.copy(alpha = 0.12f))
                        .border(1.dp, Gold.copy(alpha = 0.35f), CircleShape)
                        .clickable { onOpenNote(source) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = Gold,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = t("← ${label(source)}", "← ${label(source)}"),
                        style = Small,
                        color = Gold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun Library.NoteLinkControls(
    draft: Note,
    readOnly: Boolean,
    hidden: Set<Long>,
    change: (Note) -> Unit,
    onOpenNote: (Note) -> Unit,
    onCreateAndOpen: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val count = remember(draft.body) { NoteLinks.extractLinkTitles(draft.body).size }
    Action(
        icon = Icons.Rounded.AddLink,
        hint = t("Not bağlantıları [[...]]", "Note links [[...]]"),
        tint = if (count > 0) Gold else Paper
    ) {
        open = true
    }
    if (open) {
        NoteLinksDialog(
            draft = draft,
            readOnly = readOnly,
            hidden = hidden,
            change = change,
            onOpenNote = { target ->
                open = false
                onOpenNote(target)
            },
            onCreateAndOpen = { title ->
                open = false
                onCreateAndOpen(title)
            },
            onDismiss = { open = false }
        )
    }
}

@Composable
private fun Library.NoteLinksDialog(
    draft: Note,
    readOnly: Boolean,
    hidden: Set<Long>,
    change: (Note) -> Unit,
    onOpenNote: (Note) -> Unit,
    onCreateAndOpen: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0: Insert, 1: Outgoing, 2: Backlinks
    var search by remember { mutableStateOf("") }

    val outgoing = remember(draft.body, draft.id, notes, hidden, en) {
        NoteLinks.resolveAll(draft.body, draft.id, notes, hidden, en)
    }
    val backlinks by produceState<List<Note>>(emptyList(), draft.title, draft.id, notes, hidden, en) {
        val cleanTitle = draft.title.trim()
        if (cleanTitle.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        val matchedIds = runCatching { backlinks("[[$cleanTitle]]") }.getOrDefault(emptySet())
        value = notes.filter { n ->
            n.id != draft.id &&
                n.kind == Kind.PAGE &&
                n.trash == 0L &&
                n.id !in hidden &&
                n.id in matchedIds
        }.sortedByDescending { it.modified }
    }
    val suggestions = remember(search, draft.id, notes, hidden, en) {
        NoteLinks.suggestTargets(search, draft.id, notes, hidden, en, limit = 40)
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
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .clip(Round)
                    .background(CardBg)
                    .border(1.dp, Line, Round)
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Hub, null, tint = Gold, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            t("Not Bağlantıları [[başlık]]", "Note Links [[title]]"),
                            style = Heading.copy(fontSize = 18.sp, lineHeight = 22.sp),
                            color = Paper
                        )
                        Text(
                            t(
                                "${outgoing.size} giden  ·  ${backlinks.size} geri bağlantı",
                                "${outgoing.size} outgoing  ·  ${backlinks.size} backlinks"
                            ),
                            style = Small,
                            color = Meta
                        )
                    }
                    Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
                }

                Spacer(Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val tabs = listOf(
                        t("Bağlantı Ekle", "Insert Link"),
                        t("Giden (${outgoing.size})", "Outgoing (${outgoing.size})"),
                        t("Geri (${backlinks.size})", "Backlinks (${backlinks.size})")
                    )
                    tabs.forEachIndexed { idx, label ->
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (tab == idx) Gold else Lift)
                                .clickable { tab = idx }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                style = Small.copy(fontWeight = FontWeight.Bold),
                                color = if (tab == idx) Ink else Paper,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                when (tab) {
                    0 -> {
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Meta) },
                            label = { Text(t("Not ara veya yeni başlık yaz", "Search note or type new title")) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        val trimmed = search.trim()
                        val exactMatch = trimmed.isNotEmpty() && suggestions.any {
                            NoteLinks.normalizeTitle(it.title, en) == NoteLinks.normalizeTitle(trimmed, en)
                        }
                        LazyColumn(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (trimmed.isNotEmpty() && !exactMatch && !readOnly) {
                                item {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Gold.copy(alpha = 0.14f))
                                            .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                            .clickable {
                                                change(draft.copy(body = NoteLinks.appendLink(draft.body, trimmed)))
                                                toast(t("[[$trimmed]] eklendi", "Inserted [[$trimmed]]"))
                                                onDismiss()
                                            }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.Add, null, tint = Gold, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "[[$trimmed]]",
                                                style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                                color = Gold
                                            )
                                            Text(
                                                t("Bağlantı olarak ekle (tıklanınca not oluşturulur)", "Insert link (note created on tap)"),
                                                style = Small,
                                                color = Meta
                                            )
                                        }
                                    }
                                }
                            }
                            if (suggestions.isEmpty() && trimmed.isEmpty()) {
                                item {
                                    Text(
                                        t(
                                            "Henüz başlıklı başka not yok. Yukarıya başlık yazıp [[bağlantı]] ekleyebilir veya editörde [[ yazabilirsin.",
                                            "No other titled notes yet. Type a title above or type [[ in the editor."
                                        ),
                                        style = Body.copy(fontSize = 13.sp),
                                        color = Meta,
                                        modifier = Modifier.padding(vertical = 16.dp)
                                    )
                                }
                            }
                            items(suggestions, key = { it.id }) { target ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Lift)
                                        .clickable(enabled = !readOnly) {
                                            change(draft.copy(body = NoteLinks.appendLink(draft.body, target.title)))
                                            toast(t("[[${target.title}]] eklendi", "Inserted [[${target.title}]]"))
                                            onDismiss()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            target.title,
                                            style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                            color = Paper,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (target.body.isNotBlank()) {
                                            Text(
                                                target.body.replace("\n", " "),
                                                style = Small,
                                                color = Meta,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Icon(Icons.Rounded.AddLink, null, tint = Gold, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    1 -> {
                        if (outgoing.isEmpty()) {
                            Text(
                                t(
                                    "Bu notta henüz [[başlık]] bağlantısı yok. Editörde [[ yazarak anında ekleyebilirsin.",
                                    "No [[title]] links in this note yet. Type [[ in the editor to insert quickly."
                                ),
                                style = Body.copy(fontSize = 13.sp),
                                color = Meta,
                                modifier = Modifier.padding(vertical = 20.dp)
                            )
                        } else {
                            LazyColumn(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(outgoing, key = { it.rawTitle }) { link ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Lift)
                                            .clickable {
                                                if (link.target != null) onOpenNote(link.target)
                                                else onCreateAndOpen(link.rawTitle)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            if (link.target != null) Icons.Rounded.NorthEast else Icons.Rounded.Add,
                                            null,
                                            tint = if (link.target != null) Gold else Meta,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "[[${link.rawTitle}]]",
                                                style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                                color = if (link.target != null) Paper else Gold
                                            )
                                            Text(
                                                if (link.target != null) {
                                                    link.target.body.replace("\n", " ").ifBlank { t("Notu aç", "Open note") }
                                                } else {
                                                    t("Not henüz yok · Dokunarak oluştur ve aç", "Note does not exist · Tap to create & open")
                                                },
                                                style = Small,
                                                color = Meta,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        if (draft.title.isBlank()) {
                            Text(
                                t(
                                    "Geri bağlantıları görmek için bu nota bir başlık ver.",
                                    "Give this note a title to see backlinks."
                                ),
                                style = Body.copy(fontSize = 13.sp),
                                color = Meta,
                                modifier = Modifier.padding(vertical = 20.dp)
                            )
                        } else if (backlinks.isEmpty()) {
                            Text(
                                t(
                                    "Diğer notlardan [[${draft.title.trim()}]] bağlantısı bulunamadı.",
                                    "No other notes link to [[${draft.title.trim()}]] yet."
                                ),
                                style = Body.copy(fontSize = 13.sp),
                                color = Meta,
                                modifier = Modifier.padding(vertical = 20.dp)
                            )
                        } else {
                            LazyColumn(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(backlinks, key = { it.id }) { source ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Lift)
                                            .clickable { onOpenNote(source) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.Hub, null, tint = Gold, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                label(source),
                                                style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                                color = Paper,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (source.body.isNotBlank()) {
                                                Text(
                                                    source.body.replace("\n", " "),
                                                    style = Small,
                                                    color = Meta,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Icon(Icons.Rounded.NorthEast, null, tint = Meta, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = Line)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(t("Kapat", "Close"), color = Paper)
                    }
                }
            }
        }
    }
}
