package com.bykyo.sparknote

import android.app.KeyguardManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.RemoteViews

class QuickInputWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = context.getSharedPreferences(PREFS, 0)
        val en = context.getSharedPreferences("settings", 0).getBoolean("en", false)
        val lastId = prefs.getLong(KEY_LAST_ID, 0L)
        val lastTitle = prefs.getString(KEY_LAST_TITLE, "").orEmpty()

        for (id in ids) {
            val view = buildRemoteViews(context, en, lastId, lastTitle)
            manager.updateAppWidget(id, view)
        }
    }

    companion object {
        private const val PREFS = "widget_quick_input"
        private const val KEY_LAST_ID = "last_id"
        private const val KEY_LAST_TITLE = "last_title"

        const val EXTRA_MODE = "widget_mode"
        const val MODE_NOTE = "note"
        const val MODE_TASK = "task"
        const val MODE_TEMPLATE = "template"

        private fun inputPending(context: Context, mode: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, WidgetQuickNoteActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_MODE, mode)
            }
            return PendingIntent.getActivity(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        private fun openAppPending(context: Context, noteId: Long, reqCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                if (noteId != 0L) putExtra("noteId", noteId)
            }
            return PendingIntent.getActivity(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        private fun buildRemoteViews(
            context: Context,
            en: Boolean,
            lastId: Long,
            lastTitle: String
        ): RemoteViews {
            val view = RemoteViews(context.packageName, R.layout.quick_input_widget)
            view.setTextViewText(R.id.widget_header, if (en) "SparkNote Quick Input" else "SparkNote · Hızlı Not")
            view.setTextViewText(R.id.widget_open_app, if (en) "Open" else "Aç")
            view.setTextViewText(R.id.widget_input_hint, if (en) "Write a quick note…" else "Hızlı not yaz…")
            view.setTextViewText(R.id.widget_btn_new, if (en) "+ Write" else "+ Yaz")
            view.setTextViewText(R.id.widget_btn_task, if (en) "☐ Task" else "☐ Görev")
            view.setTextViewText(R.id.widget_btn_template, if (en) "Template" else "Şablon")
            view.setTextViewText(
                R.id.widget_recent_note,
                if (lastTitle.isNotBlank()) "↗ $lastTitle" else ""
            )

            val notePi = inputPending(context, MODE_NOTE, 4101)
            val taskPi = inputPending(context, MODE_TASK, 4102)
            val tplPi = inputPending(context, MODE_TEMPLATE, 4103)
            val appPi = openAppPending(context, 0L, 4104)
            val recentPi = openAppPending(context, lastId, 4105)

            view.setOnClickPendingIntent(R.id.widget_input_box, notePi)
            view.setOnClickPendingIntent(R.id.widget_btn_new, notePi)
            view.setOnClickPendingIntent(R.id.widget_btn_task, taskPi)
            view.setOnClickPendingIntent(R.id.widget_btn_template, tplPi)
            view.setOnClickPendingIntent(R.id.widget_open_app, appPi)
            view.setOnClickPendingIntent(R.id.widget_brand_icon, appPi)
            view.setOnClickPendingIntent(R.id.widget_recent_note, if (lastId != 0L) recentPi else appPi)
            return view
        }

        fun refreshAll(context: Context, savedNote: Note? = null) {
            runCatching {
                val appCtx = context.applicationContext
                val prefs = appCtx.getSharedPreferences(PREFS, 0)
                if (savedNote != null && savedNote.kind == Kind.PAGE && savedNote.trash == 0L) {
                    val en = appCtx.getSharedPreferences("settings", 0).getBoolean("en", false)
                    val displayTitle = if(en) "Last note" else "Son not"
                    prefs.edit()
                        .putLong(KEY_LAST_ID, savedNote.id)
                        .putString(KEY_LAST_TITLE, displayTitle)
                        .apply()
                }
                val manager = AppWidgetManager.getInstance(appCtx)
                val ids = manager.getAppWidgetIds(ComponentName(appCtx, QuickInputWidget::class.java))
                if (ids.isEmpty()) return
                val en = appCtx.getSharedPreferences("settings", 0).getBoolean("en", false)
                val lastId = prefs.getLong(KEY_LAST_ID, 0L)
                val lastTitle = prefs.getString(KEY_LAST_TITLE, "").orEmpty()
                for (id in ids) {
                    manager.updateAppWidget(id, buildRemoteViews(appCtx, en, lastId, lastTitle))
                }
            }
        }
    }
}

class WidgetQuickNoteActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val db = Library.get(this)
        val km = getSystemService(KeyguardManager::class.java)
        val locked = km?.isKeyguardLocked == true
        if (locked && !db.flag("blind")) {
            finish()
            return
        }
        if (locked || db.appLock) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (locked) {
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
        }

        val mode = intent?.getStringExtra(QuickInputWidget.EXTRA_MODE) ?: QuickInputWidget.MODE_NOTE

        setContent {
            db.Theme {
                db.WidgetQuickNoteSheet(
                    mode = mode,
                    locked = locked,
                    onSaved = { note, openFullEditor ->
                        db.save(note)
                        QuickInputWidget.refreshAll(this, note)
                        db.toast(db.t("Hızlı not kaydedildi", "Quick note saved"))
                        if (openFullEditor && !locked) {
                            startActivity(
                                Intent(this, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    putExtra("noteId", note.id)
                                }
                            )
                        }
                        finish()
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }
}

@Composable
private fun Library.WidgetQuickNoteSheet(
    mode: String,
    locked: Boolean,
    onSaved: (Note, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf(if (mode == QuickInputWidget.MODE_TASK) "☐ " else "") }
    var selectedPattern by remember { mutableStateOf(0) }
    var showTemplates by remember { mutableStateOf(mode == QuickInputWidget.MODE_TEMPLATE) }
    val templates = remember(en) {
        val all = TemplateGallery.all(en)
        listOf("agenda", "timetable", "meeting", "cornell").mapNotNull { id -> all.find { it.id == id } }
    }

    LaunchedEffect(Unit) {
        if (mode != QuickInputWidget.MODE_TEMPLATE) {
            requester.requestFocus()
            withFrameNanos { }
            keyboard?.show()
        }
    }

    fun buildNote(): Note {
        val base = newCapture(Note().id, "quick", "")
        val finalTitle = title.trim().ifBlank { base.title }
        val combinedBody = listOf(body.trimEnd(), base.body.trim())
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        return base.copy(
            title = finalTitle,
            body = combinedBody,
            sheet = base.sheet.copy(pattern = selectedPattern)
        )
    }

    Box(
        Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable { onDismiss() }
        )
        Column(
            Modifier
                .safeDrawingPadding()
                .imePadding()
                .padding(16.dp)
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(CardBg)
                .border(1.dp, Line, RoundedCornerShape(24.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_spark),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = Color.Unspecified
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (locked) t("Kör Hızlı Not", "Blind Quick Note") else t("Widget Hızlı Not", "Quick Note Input"),
                    style = Heading.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = Paper,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
            }

            Spacer(Modifier.height(10.dp))

            // Optional title input
            BasicTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                textStyle = Body.copy(fontWeight = FontWeight.Bold, color = Paper),
                cursorBrush = SolidColor(Gold),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ink)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    if (title.isEmpty()) {
                        Text(t("Başlık (isteğe bağlı)", "Title (optional)"), style = Body, color = Meta)
                    }
                    inner()
                }
            )

            Spacer(Modifier.height(8.dp))

            // Main quick note body input
            BasicTextField(
                value = body,
                onValueChange = { body = it },
                textStyle = Body.copy(color = Paper),
                cursorBrush = SolidColor(Gold),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 108.dp, max = 210.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink)
                    .border(1.dp, Gold.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(12.dp)
                    .focusRequester(requester),
                decorationBox = { inner ->
                    if (body.isEmpty()) {
                        Text(
                            t("Aklındakini hemen yaz… ([[not]], #etiket, ☐ görev)", "Capture a thought… ([[note]], #tag, ☐ task)"),
                            style = Body.copy(fontSize = 14.sp),
                            color = Meta
                        )
                    }
                    inner()
                }
            )

            Spacer(Modifier.height(10.dp))

            // Quick insert chips
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "☐ " to t("☐ Görev", "☐ Task"),
                    "#fikir" to "#fikir",
                    "#yapılacak" to t("#yapılacak", "#todo"),
                    "[[" to "[[Not]]"
                ).forEach { (snippet, label) ->
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(Lift)
                            .clickable {
                                body = when {
                                    snippet == "☐ " -> if (body.isEmpty()) "☐ " else "$body\n☐ "
                                    snippet == "[[" -> if (body.isEmpty()) "[[" else "$body [["
                                    else -> if (body.isEmpty()) "$snippet " else "$body $snippet "
                                }
                            }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(label, style = Small, color = Paper)
                    }
                }
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(if (showTemplates) Gold else Lift)
                        .clickable { showTemplates = !showTemplates }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(
                        t("Şablonlar", "Templates"),
                        style = Small.copy(fontWeight = FontWeight.Bold),
                        color = if (showTemplates) Ink else Gold
                    )
                }
            }

            if (showTemplates) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    templates.forEach { tpl ->
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(Gold.copy(alpha = 0.14f))
                                .border(1.dp, Gold.copy(alpha = 0.45f), CircleShape)
                                .clickable {
                                    if (title.isBlank()) title = tpl.defaultTitle
                                    body = tpl.body
                                    selectedPattern = tpl.suggestedPattern
                                    showTemplates = false
                                }
                                .padding(horizontal = 11.dp, vertical = 7.dp)
                        ) {
                            Text(tpl.name, style = Small.copy(fontWeight = FontWeight.Bold), color = Gold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!locked) {
                    Box(
                        Modifier
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(Lift)
                            .clickable(enabled = title.isNotBlank() || body.isNotBlank()) {
                                keyboard?.hide()
                                onSaved(buildNote(), true)
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.OpenInNew, null, tint = Paper, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("Editörde Aç", "Open Editor"), style = Small.copy(fontWeight = FontWeight.Bold), color = Paper)
                        }
                    }
                }
                Button(
                    onClick = {
                        keyboard?.hide()
                        onSaved(buildNote(), false)
                    },
                    enabled = title.isNotBlank() || body.isNotBlank(),
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                ) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t("Kaydet", "Save"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
