package com.bykyo.sparknote

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

@Composable fun Action(icon: ImageVector, hint: String, tint: Color = Paper, click: () -> Unit) {
    IconButton(onClick=click,modifier=Modifier.size(48.dp)) { Icon(icon,hint,tint=tint) }
}

class MainActivity : PenActivity() {
    internal val access=Access(this)
    override fun onStop() {
        super.onStop()
        access.lock()
    }
    private var openId by mutableLongStateOf(0)
    private var incomingPairUri by mutableStateOf<String?>(null)
    private fun extractPairUri(i: Intent?): String? {
        val raw = i?.data?.toString() ?: return null
        return if (PeerPairingUri.parse(raw) != null) raw else null
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must run before the first layout. Older versions otherwise apply the status bar inset twice.
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            openId = intent.getLongExtra("noteId",0)
            incomingPairUri = extractPairUri(intent)
        }
        val db = Library.get(this)
        // Before Android 9 the window hands focus to the first text field and opens the keyboard. Let the root take it.
        if (Build.VERSION.SDK_INT < 28) findViewById<View>(android.R.id.content).isFocusableInTouchMode = true
        setContent {
            val palette=Themes.current
            LaunchedEffect(palette) {
                val bars=androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT) { !palette.light }
                enableEdgeToEdge(bars,bars)
                window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(palette.background.toArgb()))
            }
            db.Theme {
                db.ProtectedHome(
                    access = access,
                    open = openId,
                    handled = { openId = 0 },
                    pairUri = incomingPairUri,
                    pairHandled = { incomingPairUri = null }
                )
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val nid = intent.getLongExtra("noteId",0)
        if (nid != 0L) openId = nid
        extractPairUri(intent)?.let { incomingPairUri = it }
    }
    override fun onResume() {
        super.onResume()
        Library.get(this).pins = Alerts.loadPinned(this).keys.toSet()
        syncAppMode(this)
    }
}

@Composable fun Library.Home(
    open: Long,
    handled: () -> Unit,
    pairUri: String? = null,
    pairHandled: () -> Unit = {}
) {
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var agendaOpen by rememberSaveable { mutableStateOf(false) }
    var onboardingOpen by rememberSaveable { mutableStateOf(!settings.getBoolean("onboarding_done", false)) }
    var nearbyOpen by rememberSaveable { mutableStateOf(false) }
    var activePairUri by remember { mutableStateOf<String?>(null) }
    var sharePeerNote by remember { mutableStateOf<Note?>(null) }
    var scheduleNote by remember { mutableStateOf<Note?>(null) }
    var parent by rememberSaveable { mutableLongStateOf(0L) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var editId by rememberSaveable { mutableLongStateOf(0L) }
    var draftId by rememberSaveable { mutableLongStateOf(0L) }
    var fresh by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var newKind by remember { mutableStateOf<Kind?>(null) }
    var more by remember { mutableStateOf<Note?>(null) }
    var move by remember { mutableStateOf<Note?>(null) }
    var confirm by remember { mutableStateOf<Note?>(null) }
    var collapsed by rememberSaveable {mutableStateOf(false)}
    var sorting by rememberSaveable { mutableStateOf(false) }
    val homeScope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    fun openDrawer() { homeScope.launch { drawer.open() } }
    val homeCtx = LocalContext.current
    val access=(homeCtx as MainActivity).access
    LaunchedEffect(pairUri) {
        if (!pairUri.isNullOrBlank()) {
            onboardingOpen = false
            activePairUri = pairUri
            nearbyOpen = true
            pairHandled()
        }
    }
    val hidden=remember(notes,lockedFolders,access.unlocked) {
        if(access.unlocked) emptySet() else lockedFolders.flatMap { notes.branch(it)-it }.toSet()
    }
    val editor = find(editId)?.takeIf { it.trash == 0L && it.id !in hidden }
        ?: if(editId != 0L && draftId == editId && find(editId)==null) Note(id=editId,parent=parent,inbox=filter==1) else null
    val active = remember(notes,hidden) { notes.filter { it.trash == 0L && it.id !in hidden }.sortedByDescending { it.modified } }
    val inbox = active.filter { it.inbox }
    val labels = listOf(t("Tümü","All"), t("Gelen Kutusu","Inbox"),t("Sabitlenenler","Pinned"),t("Çöp Kutusu","Trash"),t("Sesli notlar","Voice notes"))
    val container = find(parent)
    val matching by produceState<Set<Long>?>(null,query,notes,en) {
        value = if(query.isBlank()) null else { delay(160);matches(query.trim()) }
    }
    var pageLimit by remember(query,filter,parent) { mutableIntStateOf(40) }
    val visible = remember(active,query,filter,parent,pins,en,matching) {
        val q = query.trim()
        val list = when(filter) {
            1 -> inbox
            2 -> active.filter { it.id in pins }
            4 -> active.filter { it.audio.isNotEmpty() }
            3 -> notes.filter { it.trash == it.id && it.id !in hidden }
            else -> if(q.isEmpty()) active.filter { it.parent == parent } else active
        }
        if(q.isBlank()) list else list.filter { matching?.contains(it.id)==true }
    }
    fun select(index: Int, folder: Long = 0) {
        if(folder in hidden || folder in lockedFolders && !access.unlocked) {
            access.verify { filter=index;parent=folder;query="";editId=0;sorting=false }
            return
        }
        filter=index; parent=folder; query=""; editId=0; sorting=false
    }
    fun openNote(n: Note, created: Boolean = false) {
        if(n.id in hidden) { access.verify { editId=n.id;fresh=false };return }
        if(n.kind == Kind.PAGE) { editId=n.id; fresh=created } else select(0,n.id)
    }
    var homeTemplates by remember {mutableStateOf(false)}
    val importDocument=rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) homeScope.launch {
            runCatching { PdfNotebookStore.importAsNewNote(this@Home,uri,parent) }
                .onSuccess { openNote(it) }
                .onFailure { toast(t("PDF içe aktarılamadı","PDF import failed")) }
        }
    }
    if(homeTemplates) TemplateGalleryDialog(hasExistingContent=false,allowNewNote=false,onApply={tpl,_ ->
        homeTemplates=false
        val created=TemplateGallery.applyTemplate(Note(parent=parent,inbox=filter==1),tpl,TemplateApplyMode.NEW_NOTE)
        save(created)
        openNote(created,true)
    },onDismiss={homeTemplates=false})
    fun create() {
        val inheritedSheet = if (container?.kind == Kind.BOOK) container.sheet.copy(lines = emptyList()) else Sheet()
        val n = Note(parent = parent, inbox = filter == 1, sheet = inheritedSheet)
        draftId = n.id; openNote(n, true); menu = false
    }
    fun close() {
        draftId=0
        editId=0
    }
    LaunchedEffect(open,ready) {
        if(!ready) return@LaunchedEffect
        find(open)?.takeIf { it.trash==0L }?.let { settingsOpen=false;openNote(it) }
        handled()
    }
    LaunchedEffect(access.unlocked,lockedFolders) {
        if(!access.unlocked && (parent in hidden || parent in lockedFolders || editId in hidden)) select(0)
    }
    LaunchedEffect(ready,editId,settingsOpen,onboardingOpen,cloud.connected,drive.connected) {
        if(ready && editId==0L && !settingsOpen && !onboardingOpen && (cloud.connected || drive.connected)) {
            while(true) {
                kotlinx.coroutines.delay(2500)
                if(cloud.connected) cloud.background()
                else if(drive.connected) syncDriveWhileOpen(homeCtx as MainActivity)
                kotlinx.coroutines.delay(57500)
            }
        }
    }
    val haptic = LocalHapticFeedback.current
    val notify = notifications()
    BackHandler(drawer.isOpen) { homeScope.launch { drawer.close() } }
    BackHandler(!drawer.isOpen && (settingsOpen || agendaOpen || editor!=null || parent!=0L || query.isNotEmpty() || filter!=0)) {
        when {
            settingsOpen -> settingsOpen=false
            agendaOpen -> agendaOpen=false
            editor!=null -> close()
            query.isNotEmpty() -> query=""
            sorting -> sorting=false
            else -> select(0,container?.parent ?: 0)
        }
    }
    ModalNavigationDrawer(
        drawerState=drawer,
        gesturesEnabled=drawer.isOpen,
        drawerContent={ SideMenu(drawer, openNearby = { activePairUri=null;nearbyOpen=true }, openAgenda = { agendaOpen=true }) }
    ) { BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        val wide=maxWidth>=600.dp
        val compact=maxWidth<400.dp
        val tablet=maxWidth>=840.dp
        val expanded=tablet && !collapsed
        if(onboardingOpen) OnboardingOverlay { onboardingOpen=false }
        else if(settingsOpen) Settings(back = { settingsOpen=false }, openOnboarding = { settingsOpen=false; onboardingOpen=true })
        else if(agendaOpen) AgendaScreen(back = { agendaOpen=false }, openLinkedNote = { n -> agendaOpen=false; openNote(n) })
        else Row(Modifier.fillMaxSize()) {
            if(expanded) {
                Column(Modifier.width(212.dp).fillMaxHeight().background(CardBg).padding(16.dp)) {
                    BrandButton(Modifier,::openDrawer)
                    Spacer(Modifier.height(28.dp))
                    labels.forEachIndexed { i,s ->
                        Text(s,Modifier.fillMaxWidth().clip(CircleShape).background(if(filter==i && parent==0L) Lift else Color.Transparent)
                            .clickable { select(i) }.padding(14.dp),color=if(filter==i && parent==0L) Gold else Paper,style=Body.copy(fontSize=14.sp))
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(CircleShape).clickable { agendaOpen = true }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, null, tint = Gold, modifier = Modifier.size(18.dp))
                        Text(t("Ajanda", "Agenda"), color = Paper, style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold))
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(t("KÜTÜPHANE","LIBRARY"),style=Small,color=Meta)
                    val tree=remember(active) {active.folderTree()}
                    LazyColumn { items(tree,key={it.first.id}) { (n,level) ->
                        Row(Modifier.fillMaxWidth().clickable { select(0,n.id) }.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
                            Spacer(Modifier.width((level.coerceAtMost(5)*10).dp))
                            Icon(if(n.id in lockedFolders) Icons.Rounded.Lock else if(n.kind==Kind.BOOK) Icons.Rounded.MenuBook else Icons.Rounded.FolderOpen,null,tint=Gold)
                            Text(label(n),Modifier.padding(start=8.dp),maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    } }
                }
            }
            if(wide || editor==null) Box((if(wide) Modifier.width(if(expanded) 316.dp else 320.dp) else Modifier.weight(1f)).fillMaxHeight().padding(horizontal=16.dp)) {
                Column {
                    Row(Modifier.height(68.dp).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        if(tablet) Action(Icons.Rounded.Menu,t("Yan panel","Sidebar")) {collapsed=!collapsed}
                        if(!expanded) BrandButton(Modifier.weight(1f),::openDrawer) else Text(t("Notlar","Notes"),Modifier.weight(1f),style=Heading,maxLines=1,overflow=TextOverflow.Ellipsis)
                        MissingPermissions()
                        val todayAgendaCount = remember(agenda) {
                            val d = java.time.LocalDate.now()
                            agenda.count { it.occursOn(d) && !it.isCompletedOn(d) }
                        }
                        BadgedBox(badge={ if(todayAgendaCount > 0) Badge(containerColor=Gold,contentColor=OnGold) { Text(todayAgendaCount.toString(), style = Small.copy(fontSize = 11.sp, lineHeight = 14.sp)) } }) {
                            Action(Icons.Rounded.CalendarMonth, t("Ajanda", "Agenda"), Gold) { agendaOpen = true }
                        }
                        BadgedBox(badge={ if(inbox.isNotEmpty()) Badge(containerColor=Gold,contentColor=OnGold) { Text(inbox.size.toString(), style = Small.copy(fontSize = 11.sp, lineHeight = 14.sp)) } }) {
                            Action(Icons.Rounded.Inbox,labels[1]) { select(1) }
                        }
                        if(!compact && !wide) Action(Icons.Rounded.WifiTethering,t("Yakındaki Cihazlar","Nearby Devices"),Gold) {
                            activePairUri=null; nearbyOpen=true
                        }
                        Action(Icons.Rounded.Settings,t("Ayarlar","Settings")) { settingsOpen=true }
                    }
                    Row(Modifier.fillMaxWidth().height(52.dp).background(CardBg,CircleShape).padding(start=16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search,null,tint=Meta)
                        BasicTextField(query,{query=it},Modifier.weight(1f).padding(horizontal=10.dp),singleLine=true,textStyle=Body.copy(color=Paper),cursorBrush=SolidColor(Gold),
                            decorationBox={ if(query.isEmpty()) Text(t("Notlarda ara","Search notes"),color=Meta);it() })
                        if(query.isNotEmpty()) Action(Icons.Rounded.Close,t("Temizle","Clear")) { query="" }
                    }
                    if(!expanded) Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        labels.forEachIndexed { i,s ->
                            Box(Modifier.height(48.dp).clip(CircleShape).clickable { select(i) },contentAlignment=Alignment.Center) {
                                Text(s,Modifier.background(if(i==filter) Gold else Lift,CircleShape).padding(horizontal=16.dp,vertical=9.dp),
                                    color=if(i==filter) OnGold else Paper,style=MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    Row(Modifier.heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(container!=null) Action(Icons.AutoMirrored.Rounded.ArrowBack,t("Geri","Back")) { select(0,container.parent) }
                        Column(Modifier.weight(1f)) {
                            Text(if(query.isNotEmpty()) t("Sonuçlar","Results") else container?.title ?: if(filter==0) t("Notlarım","My notes") else labels[filter],
                                style=Heading.copy(fontSize=21.sp),maxLines=1,overflow=TextOverflow.Ellipsis)
                            if (container != null && query.isEmpty()) {
                                Text(
                                    if (container.kind == Kind.BOOK) t("Defter · {0} sayfa", "Notebook · {0} pages", visible.size)
                                    else t("Klasör · {0} öğe", "Folder · {0} items", visible.size),
                                    style = Small,
                                    color = Gold
                                )
                            }
                        }
                        if(filter==1 && visible.isNotEmpty()) TextButton({sorting=!sorting}) { Text(if(sorting) t("Bitir","Done") else t("Hızlı ayıkla","Triage")) }
                        else Text(visible.size.toString(),style=Small,color=Meta)
                    }
                    if(visible.isEmpty()) {
                        if(!wide || filter!=0 || query.isNotBlank()) Empty(filter,query.isNotBlank(),false)
                    }
                    else if(sorting) {
                        val n=visible.first()
                        key(n.id) {
                            Triage(n,{move=n},{
                                notify {
                                    if(n.id !in pins) pin(n)
                                    relocate(n,n.parent)
                                }
                            },{trash(n)})
                        }
                    } else key(filter,parent,query) {
                        LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=108.dp)) {
                            items(visible.take(pageLimit),key={it.id}) { n ->
                                NoteCard(n,n.id==editId,{if(filter==3) {if(lockedFolders.isNotEmpty() && !access.unlocked) access.verify {more=n} else more=n} else openNote(n)},
                                    {if(lockedFolders.isNotEmpty() && !access.unlocked) access.verify {more=n} else more=n})
                            }
                            if(visible.size>pageLimit) item { LaunchedEffect(pageLimit) { pageLimit+=40 } }
                        }
                    }
                }
                if (filter != 3 && !sorting) {
                    if (menu) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.28f))
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                                ) { menu = false }
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = 22.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AnimatedVisibility(
                            visible = menu,
                            enter = fadeIn(tween(150)) + scaleIn(
                                initialScale = 0.88f,
                                transformOrigin = TransformOrigin(0.92f, 1f),
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                            ) + expandVertically(expandFrom = Alignment.Bottom),
                            exit = fadeOut(tween(120)) + scaleOut(
                                targetScale = 0.90f,
                                transformOrigin = TransformOrigin(0.92f, 1f)
                            ) + shrinkVertically(shrinkTowards = Alignment.Bottom)
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(min = 224.dp, max = 264.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(CardBg)
                                    .border(1.dp, Gold.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    t("Hızlı Oluştur", "Quick Create"),
                                    style = Small.copy(fontWeight = FontWeight.Bold),
                                    color = Gold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                                @Composable
                                fun quickRow(icon: ImageVector, title: String, sub: String, tint: Color = Gold, onClick: () -> Unit) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(Lift.copy(alpha = 0.65f))
                                            .clickable(onClick = onClick)
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(tint.copy(alpha = 0.16f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(title, style = Body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold), color = Paper, maxLines = 1)
                                            Text(sub, style = Small.copy(fontSize = 11.sp), color = Meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                quickRow(
                                    icon = Icons.Rounded.Description,
                                    title = t("Tek sayfa", "Single page"),
                                    sub = t("Hızlı boş not sayfası", "Quick blank note page")
                                ) { create() }
                                if (container?.kind != Kind.BOOK) {
                                    quickRow(
                                        icon = Icons.Rounded.MenuBook,
                                        title = t("Defter oluştur", "New notebook"),
                                        sub = t("Çok sayfalı not defteri", "Multi-page notebook")
                                    ) { menu = false; newKind = Kind.BOOK }
                                    quickRow(
                                        icon = Icons.Rounded.CreateNewFolder,
                                        title = t("Klasör oluştur", "New folder"),
                                        sub = t("Defter ve sayfaları düzenle", "Organize notebooks & pages")
                                    ) { menu = false; newKind = Kind.FOLDER }
                                }
                                quickRow(
                                    icon = Icons.Rounded.DashboardCustomize,
                                    title = t("Şablondan oluştur", "From template"),
                                    sub = t("Hazır sayfa düzenleri", "Ready-made layouts"),
                                    tint = Paper
                                ) { menu = false; homeTemplates = true }
                                quickRow(
                                    icon = Icons.Rounded.PictureAsPdf,
                                    title = t("PDF defter aç", "Import PDF notebook"),
                                    sub = t("PDF üzerine not al", "Annotate a PDF"),
                                    tint = Paper
                                ) { menu = false; importDocument.launch(arrayOf("application/pdf")) }
                            }
                        }

                        // Paired FABs: compact secondary "+" hub + primary Gold "+" quick page button
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val secondaryRotation by animateFloatAsState(
                                targetValue = if (menu) 45f else 0f,
                                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                label = "hubPlusRot"
                            )
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(if (menu) Gold else CardBg)
                                    .border(1.5.dp, Gold, CircleShape)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        menu = !menu
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    t("Klasör, defter veya sayfa oluştur", "Create folder, notebook or page"),
                                    modifier = Modifier
                                        .size(26.dp)
                                        .graphicsLayer { rotationZ = secondaryRotation },
                                    tint = if (menu) OnGold else Gold
                                )
                            }
                            Box(
                                Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(Gold)
                                    .combinedClickable(
                                        onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                                        onClick = { create() }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Add, t("Yeni sayfa", "New page"), Modifier.size(32.dp), OnGold)
                            }
                        }
                    }
                }
            }
            if(wide) VerticalDivider(color=Line)
            if(editor!=null) key(editor.id) {
                var loaded by remember { mutableStateOf(if(find(editor.id)==null && ready) editor else null) }
                LaunchedEffect(editor.id,ready) { if(loaded==null && ready) loaded=full(editor.id) ?: editor }
                loaded?.let { Editor(it,fresh,null,linked={ target -> openNote(target) }) { close() } }
            }
            else if(wide) Box(Modifier.weight(1f)) { Empty(0,false,active.isNotEmpty()) }
        }
    } }
    newKind?.let { k ->
        var name by remember { mutableStateOf("") }
        var bookPattern by remember { mutableIntStateOf(1) }
        var bookLight by remember { mutableStateOf(false) }
        var openFirstPage by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { newKind = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(if (k == Kind.BOOK) Icons.Rounded.MenuBook else Icons.Rounded.CreateNewFolder, null, tint = Gold)
                    Text(kindLabel(k))
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(if (k == Kind.BOOK) t("Defter adı", "Notebook name") else t("Klasör adı", "Folder name")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (k == Kind.BOOK) {
                        Text(t("Varsayılan sayfa düzeni", "Default page template"), style = Small, color = Gold)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                0 to t("Düz", "Plain"),
                                1 to t("Çizgili", "Ruled"),
                                2 to t("Kareli", "Grid"),
                                3 to t("Noktalı", "Dotted")
                            ).forEach { (idx, lbl) ->
                                val active = bookPattern == idx
                                Box(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(if (active) Gold else Lift)
                                        .clickable { bookPattern = idx }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(lbl, style = Small.copy(fontWeight = FontWeight.Bold), color = if (active) OnGold else Paper)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(t("Beyaz kâğıt", "White paper"), Modifier.weight(1f), style = Small)
                            Switch(bookLight, { bookLight = it })
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(t("İlk sayfayı hemen oluştur", "Create first page right away"), Modifier.weight(1f), style = Small)
                            Switch(openFirstPage, { openFirstPage = it })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val bookSheet = if (k == Kind.BOOK) Sheet(light = bookLight, pattern = bookPattern) else Sheet()
                        val createdContainer = Note(kind = k, title = name.trim(), parent = parent, sheet = bookSheet)
                        save(createdContainer)
                        if (k == Kind.BOOK && openFirstPage) {
                            val firstPage = Note(
                                kind = Kind.PAGE,
                                parent = createdContainer.id,
                                title = t("Sayfa 1", "Page 1"),
                                sheet = bookSheet
                            )
                            save(firstPage)
                            select(0, createdContainer.id)
                            openNote(firstPage, true)
                        } else {
                            select(0, createdContainer.id)
                        }
                        newKind = null
                    },
                    enabled = name.isNotBlank()
                ) { Text(t("Oluştur", "Create"), color = Gold) }
            },
            dismissButton = {
                TextButton({ newKind = null }) { Text(t("İptal", "Cancel")) }
            }
        )
    }
    more?.let { n ->
        AlertDialog({more=null},title={Text(label(n),maxLines=2)},text={Column {
            if(n.trash!=0L) {
                TextButton({restore(n);more=null}) {Text(t("Geri yükle","Restore"))}
                TextButton({confirm=n;more=null}) {Text(t("Kalıcı olarak sil","Delete permanently"),color=Danger)}
            } else {
                if(n.kind!=Kind.PAGE) TextButton({
                    access.verify { lockFolder(n.id);more=null;access.lock() }
                }) { Text(if(n.id in lockedFolders) t("Kilidi kaldır","Remove lock") else t("Klasörü kilitle","Lock folder")) }
                if(n.kind==Kind.PAGE) {
                    TextButton({
                        more=null
                        homeScope.launch {
                            val loaded = full(n.id) ?: n
                            sharePeerNote = loaded
                        }
                    }) { Text(t("İzinli kopya paylaş (Wi-Fi / BT)","Share authorized copy (Wi-Fi / BT)"), color = Gold) }
                    TextButton({
                        more=null
                        homeScope.launch {
                            val loaded = full(n.id) ?: n
                            val text = buildString {
                                if (loaded.title.isNotBlank()) appendLine(loaded.title)
                                if (loaded.body.isNotBlank()) append(loaded.body)
                            }.trim().ifBlank { label(loaded) }
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, label(loaded))
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            runCatching { homeCtx.startActivity(Intent.createChooser(shareIntent, t("Notu paylaş","Share note"))) }
                        }
                    }) { Text(t("Paylaş (Sistem)","Share (System)")) }
                    TextButton({
                        more=null
                        homeScope.launch {
                            scheduleNote = full(n.id) ?: n
                        }
                    }) { Text(t("Alarm / Google Takvim ekle","Add Alarm / Google Calendar")) }
                    TextButton({
                        more=null
                        homeScope.launch {
                            val loaded = full(n.id) ?: n
                            save(loaded.copy(id = Note().id, title = "${label(loaded)} (${t("kopya","copy")})", modified = System.currentTimeMillis()))
                            toast(t("Not çoğaltıldı","Note duplicated"))
                        }
                    }) { Text(t("Çoğalt","Duplicate")) }
                    TextButton({notify {pin(n)};more=null}) {Text(pinLabel(n))}
                }
                TextButton({move=n;more=null}) {Text(t("Taşı","Move"))}
                TextButton({trash(n);more=null}) {Text(t("Çöpe taşı","Move to trash"), color = Danger)}
            }
        }},confirmButton={})
    }
    if (nearbyOpen) {
        NearbyPeerDialog(
            initialPairingRaw = activePairUri,
            onDismiss = {
                nearbyOpen = false
                activePairUri = null
            }
        )
    }
    sharePeerNote?.let { n ->
        ShareNotePeerDialog(note = n, onDismiss = { sharePeerNote = null })
    }
    scheduleNote?.let { n ->
        ScheduleDialog(note = n, onDismiss = { scheduleNote = null })
    }
    move?.let { n ->
        AlertDialog({move=null},title={Text(t("Hedef seç","Move to"))},text={LazyColumn {
            items(listOf(Note(id=0,title=t("Ana dizin","Root"))) + notes.destinations(n).filter { it.id !in hidden }) { dest ->
                TextButton({relocate(n,dest.id);move=null;haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)}) { Text(dest.title) }
            }
        }},confirmButton={})
    }
    confirm?.let { n ->
        AlertDialog({confirm=null},title={Text(t("Kalıcı olarak silinsin mi?","Delete permanently?"))},
            text={Text(t("İçeriğiyle birlikte silinir. Geri alınamaz.","All contents will be lost. This cannot be undone."))},
            confirmButton={TextButton({purge(n);confirm=null}) {Text(t("Sil","Delete"),color=Danger)}},
            dismissButton={TextButton({confirm=null}) {Text(t("İptal","Cancel"))}})
    }
}