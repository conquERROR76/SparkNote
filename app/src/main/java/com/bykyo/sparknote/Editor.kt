package com.bykyo.sparknote

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import java.io.File
import java.time.ZoneId
import java.util.UUID
import androidx.lifecycle.*

class CaptureActivity : PenActivity() {
    private var entry by mutableStateOf<Intent?>(null)
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        entry=intent
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        entry=intent
        val db=Library.get(this)
        setContent {
            val session by AssistantSessionBridge.state.collectAsState()
            val savedNoteId=rememberSaveable { Note().id }
            val hasActiveNote=rememberSaveable { mutableStateOf(false) }
            if(session.sessionId==0L && !hasActiveNote.value) { LaunchedEffect(Unit) { finish() };return@setContent }
            val sessionKey=if(session.sessionId!=0L) session.sessionId else savedNoteId
            key(sessionKey) {
                LaunchedEffect(Unit) { hasActiveNote.value=true }
                DisposableEffect(session.isBlindMode,db.appLock) {
                    if(session.isBlindMode || db.appLock) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    if(android.os.Build.VERSION.SDK_INT>=27) {
                        setShowWhenLocked(session.isBlindMode)
                        setTurnScreenOn(session.isBlindMode)
                    } else if(session.isBlindMode) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                    onDispose { }
                }
                val id=savedNoteId
                val quick=entry?.getLongExtra("entryId",0)==session.sessionId
                val incoming=if(quick) entry?.getStringExtra("text").orEmpty() else ""
                val key=if(incoming.isNotEmpty()) "share" else if(quick) "quick" else "assistant"
                val n=remember(id,key) { db.newCapture(id,key,incoming) }
                val restored by produceState<Note?>(if(savedInstanceState==null) n else null,id,key) {
                    if(value==null) value=db.full(id) ?: n
                }
                db.Theme {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.45f)).safeDrawingPadding(),contentAlignment=Alignment.BottomCenter) {
                        Box(Modifier.widthIn(max=720.dp).fillMaxWidth().fillMaxHeight(.91f)
                            .background(CardBg,RoundedCornerShape(topStart=28.dp,topEnd=28.dp))) {
                            val autoDictate = quick && entry?.getBooleanExtra("dictate", false) == true
                            restored?.let { db.Editor(it, !autoDictate, session, autoDictate = autoDictate) { finish() } }
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() {
        if(isFinishing && !isChangingConfigurations) {
            AssistantSessionBridge.finishActiveSession()
            AssistantSessionBridge.clearSession()
        }
        super.onDestroy()
    }
}

@Composable fun Library.Thumb(name:String,size:Int) {
    val path=File(context.filesDir,name).absolutePath
    val bitmap by produceState<Bitmap?>(null,name,size) {
        value=withContext(Dispatchers.IO) {
            val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeFile(path,opts)
            opts.inJustDecodeBounds=false
            opts.inSampleSize=sampleSize(maxOf(opts.outWidth,opts.outHeight),size*3)
            BitmapFactory.decodeFile(path,opts)
        }
    }
    bitmap?.let { Image(it.asImageBitmap(),t("Görsel","Image"),Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)),
        contentScale=if(size>150) androidx.compose.ui.layout.ContentScale.Fit else androidx.compose.ui.layout.ContentScale.Crop) }
}

@Composable fun Library.Editor(initial: Note, focus:Boolean, session: AssistantSessionState?, linked:((Note)->Unit)?=null, autoDictate:Boolean=false, done:()->Unit) {
    val ctx=LocalContext.current as ComponentActivity
    val readOnly=initial.source.startsWith("Peer:") && initial.source.contains(" · RO · ")
    val blind=session?.isBlindMode==true
    var draft by remember { mutableStateOf(initial) }
    val tools = remember {
        PenTools().also {
            it.finger = !(flag("penOn") && flag("penOnly"))
            it.stylusLiftLevel = StylusDistanceConfig.liftLevel(settings)
            it.stylusTailTrim = StylusDistanceConfig.tailTrimEnabled(settings)
        }
    }
    var textFormat by remember(initial.id) { mutableStateOf(NoteTextFormatStore.load(context, initial.id)) }
    var bodyField by remember(initial.id) { mutableStateOf(TextFieldValue(initial.body)) }
    LaunchedEffect(draft.body) {
        if (bodyField.text != draft.body) {
            bodyField = TextFieldValue(draft.body, androidx.compose.ui.text.TextRange(draft.body.length))
        }
    }
    fun updateFormat(next: NoteTextFormat) {
        textFormat = next
        NoteTextFormatStore.save(context, draft.id, next)
    }
    val focusManager=LocalFocusManager.current
    var dirty by remember { mutableStateOf(false) }
    var reminder by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<String?>(null) }
    var pendingPhoto by rememberSaveable { mutableStateOf("") }
    var templateGalleryOpen by remember { mutableStateOf(false) }
    val notify=notifications()
    val requester=remember { FocusRequester() }
    val keyboard=LocalSoftwareKeyboardController.current
    val scope=rememberCoroutineScope()
    var savingImage by remember { mutableStateOf(false) }
    val hostMain = ctx as? MainActivity
    val hidden = remember(notes, lockedFolders, hostMain?.access?.unlocked) {
        if (hostMain?.access?.unlocked == true) emptySet()
        else lockedFolders.flatMap { notes.branch(it) - it }.toSet()
    }
    fun change(n:Note) {
        if(readOnly) return
        Replay.record(context,draft,n)
        draft=n
        dirty=true
        checkpoint(n)
    }
    fun applyBodyField(next: TextFieldValue) {
        bodyField = next
        if (next.text != draft.body) {
            change(draft.copy(body = next.text))
        }
    }
    fun flush() {
        if(!dirty) return
        val current=find(initial.id)
        if(current!=null && current.trash!=0L) return
        val next=draft.copy(parent=current?.parent ?: draft.parent,inbox=current?.inbox ?: draft.inbox)
        save(next)
        QuickInputWidget.refreshAll(context,next)
        if(next.id in pins) Alerts.pin(context,next.id,label(next),true)
        dirty=false
    }
    fun openLinkedTarget(target: Note) {
        flush()
        if (linked != null) {
            linked(target)
        } else {
            runCatching {
                ctx.startActivity(
                    Intent(ctx, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        putExtra("noteId", target.id)
                    }
                )
            }
        }
    }
    fun createAndOpenLinked(titleText: String) {
        val clean = titleText.trim()
        if (clean.isEmpty()) return
        val existing = NoteLinks.resolveLink(clean, notes, hidden, en)
        if (existing != null) {
            openLinkedTarget(existing)
            return
        }
        val created = Note(
            parent = draft.parent,
            inbox = draft.inbox,
            title = clean,
            modified = System.currentTimeMillis()
        )
        save(created)
        toast(t("Not oluşturuldu: {0}","Note created: {0}", clean))
        openLinkedTarget(created)
    }
    fun finishEdit() {
        if(savingImage) return
        if(session!=null && draft.body.isNotBlank() && find(draft.id)==null) dirty=true
        flush()
        keyboard?.hide()
        done()
    }
    fun drawing(on:Boolean) {
        tools.textMode=!on
        tools.drawing=on
        if(on) {focusManager.clearFocus(force=true);keyboard?.hide()}
        else scope.launch {withFrameNanos { };requester.requestFocus();keyboard?.show()}
    }
    DisposableEffect(initial.id,blind,readOnly) {
        val host=ctx as PenActivity
        if(!blind && !readOnly) host.onPen={ index ->
            val action=settings.getInt("pen$index",index-1)
            tools.handleStylusAction(action,draft.sheet,{change(draft.copy(sheet=it))},::drawing)
        }
        onDispose {host.onPen=null}
    }
    BackHandler { finishEdit() }
    DisposableEffect(initial.id) {
        val observer=LifecycleEventObserver { _,e -> if(e==Lifecycle.Event.ON_PAUSE || e==Lifecycle.Event.ON_STOP) flush() }
        ctx.lifecycle.addObserver(observer)
        onDispose { ctx.lifecycle.removeObserver(observer);flush() }
    }
    LaunchedEffect(draft) { delay(450);flush() }
    LaunchedEffect(Unit) {
        if(focus) {
            requester.requestFocus()
            withFrameNanos { }
            keyboard?.show()
        }
    }
    val unavailable=t("Bu ekrandan içerik alınamadı","Content unavailable on this screen")
    fun attach(bitmap:Bitmap?=null,photo:File?=null) {
        if(savingImage) return
        if(bitmap==null && photo==null) {toast(unavailable);return}
        savingImage=true
        scope.launch {
            try {
                val name=UUID.randomUUID().toString()+".jpg"
                withContext(Dispatchers.IO) {
                    val file=File(context.filesDir,name)
                    if(photo!=null) {
                        require(photo.exists() && photo.length()>0)
                        photo.copyTo(file, overwrite=true)
                        runCatching { photo.delete() }
                    }
                    else file.outputStream().use { check(bitmap!!.compress(Bitmap.CompressFormat.JPEG,94,it)) }
                }
                change(draft.copy(images=draft.images+name))
                flush()
                if(bitmap!=null) AssistantSessionBridge.clearScreenshot()
            } catch(e:Exception) { toast(unavailable) }
            finally { savingImage=false }
        }
    }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if(pendingPhoto.isNotEmpty()) {
            val photo=File(context.cacheDir,"camera/$pendingPhoto")
            pendingPhoto=""
            if(ok && photo.exists() && photo.length()>0) attach(photo=photo)
            else runCatching { photo.delete() }
        }
    }
    LaunchedEffect(session?.screenshot) {
        if(!blind && flag("screenshot") && flag("auto") && session?.screenshot!=null) attach(session.screenshot)
    }
    LaunchedEffect(session?.assistReceived) {
        if(!blind && flag("source") && session?.assistReceived==true) {
            val label=session.webUri ?: session.sourceLabel ?: session.sourcePackage
            if(label!=null) change(draft.copy(source=label))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
        // On small phones the open keyboard leaves little room. The writing area comes first.
        val tight=maxHeight<380.dp
        Column(Modifier.widthIn(max=720.dp).fillMaxSize().padding(horizontal=16.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                if(session==null) Action(Icons.AutoMirrored.Rounded.ArrowBack,t("Geri","Back")) {finishEdit()}
                Text(if(blind) t("Kör yakalama","Blind capture") else if(session!=null) t("Gelen Kutusu","Inbox")
                    else if(dirty || savingImage) t("Kaydediliyor…","Saving…") else t("Yerel not","Local note"),
                    Modifier.weight(1f),color=Meta,style=Small,maxLines=1)
                if(!blind) {
                    Action(Icons.Rounded.PushPin,pinLabel(draft),if(draft.id in pins) Gold else Paper) {
                        dirty=true;flush();notify {pin(draft)}
                    }
                    Box {
                        Action(Icons.Rounded.NotificationsNone,t("Hatırlat","Remind")) { reminder=true }
                        DropdownMenu(reminder,{reminder=false}) {
                            listOf(t("30 dk sonra","In 30 min"),if(java.time.LocalTime.now().hour<20) t("Bu akşam 20.00","Tonight 20:00") else t("Yarın 20.00","Tomorrow 20:00"),t("Yarın 09.00","Tomorrow 09:00")).forEachIndexed { i,s ->
                                DropdownMenuItem({Text(s)},{
                                    reminder=false;dirty=true;flush()
                                    notify {
                                        Alerts.remind(context,draft.id,label(draft),reminderTime(i).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                                        toast(t("Hatırlatıcı kuruldu","Reminder scheduled"))
                                    }
                                })
                            }
                        }
                    }
                }
                Action(Icons.Rounded.Check,t("Kaydet ve kapat","Save and close"),Gold) {finishEdit()}
            }
            BasicTextField(draft.title,{change(draft.copy(title=it))},Modifier.fillMaxWidth().padding(vertical=if(tight) 0.dp else 8.dp),readOnly=readOnly,
                textStyle=(if(tight) Heading.copy(fontSize=17.sp,lineHeight=22.sp) else Heading).copy(color=Paper),maxLines=if(tight) 1 else 2,cursorBrush=SolidColor(Gold),
                decorationBox={if(draft.title.isEmpty()) Text(t("Başlık","Title"),style=Heading,color=Meta);it()})
            if(!tight && draft.source.isNotBlank()) Text(draft.source,maxLines=1,style=Small,color=Meta)
            if(!tight && !blind && !readOnly && !tools.drawing && draft.title.isBlank() && draft.body.isBlank() && draft.sheet.lines.isEmpty()) {
                QuickTemplateStrip(draft,::change) { templateGalleryOpen = true }
            }
            if(!blind && !tools.drawing) {
                NoteLinksStrip(draft,hidden,::openLinkedTarget,::createAndOpenLinked)
            }
            // Ink coordinates are absolute, so the page keeps one direction in every language.
            Box(Modifier.fillMaxWidth().weight(1f)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    WritingSurface(
                        note = draft,
                        tools = tools,
                        requester = requester,
                        modifier = Modifier.fillMaxSize(),
                        textFormat = textFormat,
                        bodyFieldValue = bodyField,
                        onBodyFieldChange = { applyBodyField(it) },
                        text = { change(draft.copy(body = it)) },
                        paper = { change(draft.copy(sheet = it)) }
                    )
                }
            }
            if (!blind && !readOnly && !tools.drawing && tools.textFormatOpen) {
                RichTextFormatBar(
                    format = textFormat,
                    onFormatChange = ::updateFormat,
                    onWrap = { marker -> applyBodyField(wrapInlineSelection(bodyField, marker)) },
                    onLinePrefix = { prefix -> applyBodyField(toggleCurrentLinePrefix(bodyField, prefix)) },
                    onAddTextBox = { tools.addTextBoxSignal++ }
                )
            }
            if(!blind && !readOnly && !tools.drawing) {
                NoteLinkAutocompleteBar(draft,hidden,::change) { newTitle ->
                    val created = Note(parent = draft.parent, inbox = draft.inbox, title = newTitle)
                    save(created)
                    toast(t("Bağlantılı not oluşturuldu: {0}","Linked note created: {0}", newTitle))
                }
            }
            if(!tight && draft.images.isNotEmpty()) LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(draft.images,key={it}) { name ->
                    Box(Modifier.clickable {preview=name}) {
                        Thumb(name,84)
                        if(!readOnly) Action(Icons.Rounded.Cancel,t("Görseli kaldır","Remove image")) {
                            change(draft.copy(images=draft.images-name));flush()
                            File(context.filesDir,name).delete()
                        }
                    }
                }
            }
            if(session!=null && appMode(ctx)==AppMode.KAVSAK && settings.getBoolean("aiButton",true) && !blind && !readOnly) {
                var selectedAi by remember { mutableStateOf(preferredKavsakAi(ctx)) }
                var aiMenuOpen by remember { mutableStateOf(false) }
                var includeShot by remember { mutableStateOf(false) }
                val kavsakHaptic = LocalHapticFeedback.current
                val hasShot = flag("screenshot") && session.screenshot != null
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clip(CircleShape)
                                .background(Gold)
                                .combinedClickable(
                                    onClick = {
                                        // The title is only the capture date until the user edits it.
                                        val question = draft.body.trim().ifEmpty {
                                            draft.title.trim().takeIf { it != initial.title.trim() }.orEmpty()
                                        }
                                        if (question.isNotEmpty()) dirty = true
                                        flush()
                                        keyboard?.hide()
                                        val ok = handoffToAi(
                                            context = ctx,
                                            targetName = selectedAi,
                                            text = question,
                                            screenshot = session.screenshot,
                                            includeScreenshot = includeShot && hasShot
                                        )
                                        if (ok) done()
                                    },
                                    onLongClick = {
                                        kavsakHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        aiMenuOpen = true
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = OnGold, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                t("AI'a sor · {0}","Ask AI · {0}", aiTargetLabel(ctx, selectedAi)),
                                style = Small.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                                color = OnGold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        AiTargetMenu(aiMenuOpen, selectedAi, watching = false, { aiMenuOpen = false }) {
                            selectedAi = it
                            setPreferredKavsakAi(ctx, it)
                        }
                    }
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Lift)
                            .clickable { aiMenuOpen = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.ExpandMore, t("AI değiştir","Switch AI"), tint = Gold)
                    }
                    if (hasShot) {
                        Row(
                            Modifier
                                .heightIn(min = 44.dp)
                                .clip(CircleShape)
                                .background(if (includeShot) Gold.copy(alpha = 0.18f) else Lift)
                                .border(1.dp, if (includeShot) Gold else Line, CircleShape)
                                .clickable { includeShot = !includeShot }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Screenshot,
                                t("Ekran görüntüsünü AI'a gönder","Send screenshot to AI"),
                                tint = if (includeShot) Gold else Meta,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                t("Ekran","Screen"),
                                style = Small.copy(fontWeight = if (includeShot) FontWeight.Bold else FontWeight.Normal),
                                color = if (includeShot) Gold else Meta,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            if(!blind && !readOnly) Row(Modifier.padding(vertical=if(tight) 6.dp else 10.dp).fillMaxWidth().background(Lift,CircleShape)
                .horizontalScroll(rememberScrollState()).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
                Action(if(tools.drawing) Icons.Rounded.Keyboard else Icons.Rounded.Draw,
                    if(tools.drawing) t("Klavyeye dön","Keyboard") else t("Çizim","Draw"), Gold) {
                    drawing(!tools.drawing)
                }
                if(tools.drawing) PenControls(tools,draft.sheet) { change(draft.copy(sheet=it)) }
                else {
                Action(
                    Icons.Rounded.FormatSize,
                    t("Yazı seçenekleri", "Text formatting"),
                    if (tools.textFormatOpen) Gold else Paper
                ) {
                    tools.textFormatOpen = !tools.textFormatOpen
                }
                Action(
                    Icons.Rounded.TextFields,
                    t("Ekstra metin kutusu ekle", "Add floating text box"),
                    Gold
                ) {
                    tools.addTextBoxSignal++
                }
                Action(Icons.Rounded.PhotoCamera,t("Fotoğraf çek","Take photo"),Gold) {
                    pendingPhoto=UUID.randomUUID().toString()+".jpg"
                    val dir=File(ctx.cacheDir,"camera").apply {mkdirs()}
                    val targetFile=File(dir,pendingPhoto)
                    runCatching {
                        if(!targetFile.exists()) targetFile.createNewFile()
                        camera.launch(FileProvider.getUriForFile(ctx,ctx.packageName+".files",targetFile))
                    }.onFailure {
                        pendingPhoto=""
                        toast(t("Kamera açılamadı","Camera unavailable"))
                    }
                }
                AudioControls(draft,::change,autoDictate)
                BlockTools(draft,::change,linked)
                NoteLinkControls(draft,readOnly,hidden,::change,::openLinkedTarget,::createAndOpenLinked)
                TemplateControls(draft,::change,onCreateNote = { openLinkedTarget(it) })
                FlashcardsControls(draft,readOnly,::change)
                OfflineAiControls(draft,readOnly,::change)
                CanvasQuickTools(tools)
                ScanTools(draft,::change)
                if(session!=null) {
                    if(flag("screenshot")) {
                        Action(Icons.Rounded.Screenshot,t("Ekran görüntüsü ekle","Attach screenshot")) {attach(session.screenshot)}
                    }
                    Action(Icons.Rounded.TextSnippet,t("Ekran metni","Screen text")) {
                        session.assistText?.let {change(draft.copy(body=(draft.body+"\n"+it).trimStart()))} ?: toast(unavailable)
                    }
                    Action(Icons.Rounded.Link,t("Bağlantı","Link")) {
                        session.webUri?.let {change(draft.copy(body=(draft.body+"\n"+it).trimStart()))} ?: toast(unavailable)
                    }
                }
                var bulletMenu by remember { mutableStateOf(false) }
                val editorHaptic = LocalHapticFeedback.current
                Box {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).combinedClickable(
                            onClick = { change(draft.copy(body=draft.body+if(draft.body.isEmpty()) "☐ " else "\n☐ ")) },
                            onLongClick = {
                                editorHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                bulletMenu = true
                            }
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.CheckBoxOutlineBlank, t("Görev / Madde ekle (basılı tut)","Add task / bullet (hold)"), tint = Paper)
                    }
                    DropdownMenu(bulletMenu, { bulletMenu = false }) {
                        val prefixes = listOf(
                            "☐ " to t("☐ Görev kutusu","☐ Checkbox"),
                            "• " to t("• Dolu nokta","• Bullet dot"),
                            "○ " to t("○ Boş yuvarlak","○ Hollow circle"),
                            "● " to t("● Büyük yuvarlak","● Filled circle"),
                            "1. " to t("1. Numaralı liste","1. Numbered"),
                            "→ " to t("→ Ok işareti","→ Arrow"),
                            "— " to t("— Tire","— Dash")
                        )
                        prefixes.forEach { (prefix, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    bulletMenu = false
                                    change(draft.copy(body = draft.body + if (draft.body.isEmpty()) prefix else "\n$prefix"))
                                }
                            )
                        }
                    }
                }
                ScheduleControls(draft)
                Action(Icons.Rounded.Tag,t("Etiket","Tag")) {change(draft.copy(body=draft.body+" #"))}
                }
                if(!tools.drawing && session==null) {
                    ReplayControls(draft, onRevert = if(!readOnly) { reverted -> change(reverted); flush() } else null)
                    ExportControls(draft)
                    PeerControls(draft)
                }
                if(savingImage) CircularProgressIndicator(Modifier.size(20.dp))
            }
        }
    }
    if(templateGalleryOpen) {
        TemplateGalleryDialog(
            hasExistingContent = draft.body.isNotBlank() || draft.title.isNotBlank(),
            allowNewNote = true,
            onApply = { template, mode ->
                templateGalleryOpen = false
                if(mode == TemplateApplyMode.NEW_NOTE) {
                    val created = TemplateGallery.applyTemplate(draft, template, TemplateApplyMode.NEW_NOTE)
                    save(created)
                    toast(t("Yeni şablon notu oluşturuldu","Created note from template"))
                    openLinkedTarget(created)
                } else {
                    change(TemplateGallery.applyTemplate(draft, template, mode))
                    toast(t("{0} uygulandı","{0} applied", template.name))
                }
            },
            onDismiss = { templateGalleryOpen = false }
        )
    }
    preview?.let { Dialog({preview=null}) { Box(Modifier.clickable {preview=null}) {Thumb(it,720)} } }
}

@Composable
private fun Library.RichTextFormatBar(
    format: NoteTextFormat,
    onFormatChange: (NoteTextFormat) -> Unit,
    onWrap: (String) -> Unit,
    onLinePrefix: (String) -> Unit,
    onAddTextBox: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(CardBg)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Row 1: Alignment + Inline formatting (Bold, Italic, Underline, Strike, Highlight, H1/H2, Quote, Code)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val alignButtons = listOf(
                Triple(TextAlignMode.START, Icons.AutoMirrored.Rounded.FormatAlignLeft, t("Sola dayalı", "Align left")),
                Triple(TextAlignMode.CENTER, Icons.Rounded.FormatAlignCenter, t("Ortala", "Center")),
                Triple(TextAlignMode.END, Icons.AutoMirrored.Rounded.FormatAlignRight, t("Sağa dayalı", "Align right")),
                Triple(TextAlignMode.JUSTIFY, Icons.Rounded.FormatAlignJustify, t("İki yana yasla", "Justify"))
            )
            alignButtons.forEach { (mode, icon, desc) ->
                val active = format.align == mode
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) Gold else Lift)
                        .clickable { onFormatChange(format.copy(align = mode)) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, desc, tint = if (active) OnGold else Paper, modifier = Modifier.size(18.dp))
                }
            }

            Box(Modifier.width(1.dp).height(20.dp).background(Line))

            @Composable
            fun inlineChip(icon: ImageVector, desc: String, onClick: () -> Unit) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Lift)
                        .clickable(onClick = onClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, desc, tint = Paper, modifier = Modifier.size(18.dp))
                }
            }

            inlineChip(Icons.Rounded.FormatBold, t("Kalın", "Bold")) { onWrap("**") }
            inlineChip(Icons.Rounded.FormatItalic, t("İtalik", "Italic")) { onWrap("*") }
            inlineChip(Icons.Rounded.FormatUnderlined, t("Altı çizili", "Underline")) { onWrap("__") }
            inlineChip(Icons.Rounded.StrikethroughS, t("Üstü çizili", "Strikethrough")) { onWrap("~~") }
            inlineChip(Icons.Rounded.BorderColor, t("Vurgula", "Highlight")) { onWrap("==") }

            Box(Modifier.width(1.dp).height(20.dp).background(Line))

            listOf("H1" to "# ", "H2" to "## ", "H3" to "### ").forEach { (label, prefix) ->
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Lift)
                        .clickable { onLinePrefix(prefix) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, style = Small.copy(fontWeight = FontWeight.Bold), color = Paper)
                }
            }
            inlineChip(Icons.Rounded.FormatQuote, t("Alıntı", "Quote")) { onLinePrefix("> ") }
            inlineChip(Icons.Rounded.Code, t("Kod", "Code")) { onWrap("`") }
        }

        // Row 2: Font size, Line spacing, Font family, Add floating text box
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Font size controls
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Lift)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onFormatChange(format.copy(fontSizeSp = (format.fontSizeSp - 2f).coerceAtLeast(12f))) },
                    contentAlignment = Alignment.Center
                ) {
                    Text("A-", style = Small.copy(fontWeight = FontWeight.Bold), color = Paper)
                }
                Text(
                    "${format.fontSizeSp.toInt()}pt",
                    style = Small.copy(fontWeight = FontWeight.Bold),
                    color = Gold,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onFormatChange(format.copy(fontSizeSp = (format.fontSizeSp + 2f).coerceAtMost(28f))) },
                    contentAlignment = Alignment.Center
                ) {
                    Text("A+", style = Small.copy(fontWeight = FontWeight.Bold), color = Paper)
                }
            }

            // Line spacing presets
            val spacings = listOf(
                1.25f to t("Sıkı", "Tight"),
                1.50f to t("Normal", "Normal"),
                1.85f to t("Ferah", "Wide")
            )
            spacings.forEach { (lh, label) ->
                val active = kotlin.math.abs(format.lineHeightMultiplier - lh) < 0.08f
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) Gold else Lift)
                        .clickable { onFormatChange(format.copy(lineHeightMultiplier = lh)) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = Small.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                        color = if (active) OnGold else Paper
                    )
                }
            }

            Box(Modifier.width(1.dp).height(18.dp).background(Line))

            // Font family
            NoteFontKind.entries.forEach { kind ->
                val active = format.fontKind == kind
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) Gold else Lift)
                        .clickable { onFormatChange(format.copy(fontKind = kind)) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        tx(kind.tr, kind.en),
                        style = Small.copy(
                            fontFamily = kind.toCompose(),
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (active) OnGold else Paper
                    )
                }
            }

            Box(Modifier.width(1.dp).height(18.dp).background(Line))

            // Quick add floating text box chip
            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Gold.copy(alpha = 0.16f))
                    .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .clickable(onClick = onAddTextBox)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Rounded.TextFields, null, tint = Gold, modifier = Modifier.size(14.dp))
                Text(t("+ Metin kutusu", "+ Text box"), style = Small.copy(fontWeight = FontWeight.Bold), color = Gold)
            }
        }
    }
}