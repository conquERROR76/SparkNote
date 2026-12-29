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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.*
import java.time.*
import java.time.format.DateTimeFormatter

fun Library.kindLabel(k:Kind) = if(k==Kind.FOLDER) t("Yeni klasör","New folder") else t("Yeni not defteri","New notebook")
fun Library.pinLabel(n: Note) = if(n.id in pins) t("Sabitlemeyi kaldır","Unpin") else t("Bildirime sabitle","Pin to notifications")
fun Library.toast(s:String) = Toast.makeText(context,s,Toast.LENGTH_SHORT).show()

@Composable fun Library.notifications(): (() -> Unit) -> Unit {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(granted) pending?.invoke() else toast(t("Bildirim izni gerekli","Notifications permission required"))
        pending=null
    }
    return { action ->
        val permission=android.Manifest.permission.POST_NOTIFICATIONS
        if(android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(permission)!=0) {
            pending=action;launcher.launch(permission)
        } else action()
    }
}

@Composable fun Library.NoteCard(n: Note, selected:Boolean, click:()->Unit, more:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(Round).background(if(selected) Lift else CardBg)
        .combinedClickable(onLongClick=more,onClick=click).padding(start=16.dp,top=12.dp,bottom=12.dp),
        verticalAlignment=Alignment.CenterVertically) {
        if(n.kind!=Kind.PAGE) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Gold.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (n.id in lockedFolders) Icons.Rounded.Lock
                    else if (n.kind == Kind.BOOK) Icons.Rounded.MenuBook
                    else Icons.Rounded.FolderOpen,
                    null,
                    tint = Gold
                )
            }
            Spacer(Modifier.width(12.dp))
        } else if(n.images.isNotEmpty()) {
            Thumb(n.images.first(),56);Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label(n),style=Body.copy(fontWeight=FontWeight.Bold),maxLines=1,overflow=TextOverflow.Ellipsis)
            if (n.kind != Kind.PAGE) {
                val childCount = remember(notes, n.id) { notes.count { it.parent == n.id && it.trash == 0L } }
                Text(
                    if (n.kind == Kind.BOOK) t("Defter · {0} sayfa", "Notebook · {0} pages", childCount)
                    else t("Klasör · {0} öğe", "Folder · {0} items", childCount),
                    style = Small,
                    color = Gold
                )
            } else if(n.body.isNotBlank()) Text(n.body,style=Body.copy(fontSize=14.sp,lineHeight=20.sp),color=Meta,maxLines=2,overflow=TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment=Alignment.CenterVertically) {
                if(n.audio.isNotEmpty()) Icon(Icons.Rounded.GraphicEq,null,Modifier.size(15.dp),Gold)
                if(n.sheet.pageWidth>0) Icon(Icons.Rounded.Draw,null,Modifier.size(15.dp),Gold)
                if(n.id in pins) Icon(Icons.Rounded.PushPin,null,Modifier.size(15.dp),Gold)
                val time=Instant.ofEpochMilli(n.modified).atZone(ZoneId.systemDefault())
                Text(time.format(DateTimeFormatter.ofPattern("dd.MM.yyyy  ·  HH:mm"))+
                    if(n.source.isNotEmpty()) "  ·  "+n.source else "",style=Small,color=Meta,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
        Action(Icons.Rounded.MoreVert,t("Seçenekler","Options"),Meta,more)
    }
}

@Composable fun Library.Empty(filter:Int,search:Boolean,detail:Boolean) {
    Column(Modifier.fillMaxSize().padding(bottom=64.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        Box(Modifier.size(128.dp),contentAlignment=Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                fun page(x:Float,y:Float,angle:Float,color:Color) {
                    drawContext.canvas.save()
                    drawContext.transform.rotate(angle,center)
                    drawRoundRect(color,Offset(size.width*x,size.height*y),Size(size.width*.54f,size.height*.68f),CornerRadius(14.dp.toPx()))
                    drawContext.canvas.restore()
                }
                page(.15f,.15f,-15f,Line)
                page(.28f,.16f,10f,Gold)
                page(.23f,.17f,0f,Lift)
                listOf(.31f,.43f,.55f).forEachIndexed { i,y ->
                    drawLine(if(i==0) Gold else Meta,Offset(size.width*.34f,size.height*y),
                        Offset(size.width*(if(i==2) .54f else .65f),size.height*y),3.dp.toPx(),StrokeCap.Round)
                }
            }
            Icon(painterResource(R.drawable.ic_spark),null,Modifier.offset(33.dp,24.dp).size(38.dp),Gold)
        }
        Text(when {
            detail -> t("Bir not seç","Select a note")
            search -> t("Sonuç bulunamadı","No results")
            filter==1 -> t("Gelen kutun boş","Inbox zero")
            filter==2 -> t("Sabitlenmiş not yok","No pinned notes")
            filter==3 -> t("Çöp kutusu boş","Trash is empty")
            filter==4 -> t("Sesli not yok","No voice notes")
            else -> t("İlk notunu yaz","Write your first note")
        },style=Heading.copy(fontSize=20.sp))
        if(!search && filter==0 && !detail) Text(t("Hızlı sayfa için sarı + tuşuna,\nklasör veya defter için yanındaki + tuşuna dokun.","Tap the gold + for a quick page,\nor the secondary + for a folder or notebook."),
            Modifier.padding(top=8.dp),color=Meta,style=Body.copy(fontSize=14.sp,lineHeight=21.sp),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable fun Library.Triage(n:Note,move:()->Unit,pin:()->Unit,trash:()->Unit) {
    var offset by remember { mutableFloatStateOf(0f) }
    val x by animateFloatAsState(offset,spring(Spring.DampingRatioMediumBouncy,Spring.StiffnessMediumLow))
    val haptic=LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().graphicsLayer { translationX=x }.background(CardBg,Round)
        .pointerInput(n.id) {
            detectHorizontalDragGestures(onDragEnd={
                if(kotlin.math.abs(offset)>80.dp.toPx()) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if(offset>0) pin() else trash()
                }
                offset=0f
            },onDragCancel={offset=0f}) { _,dx -> offset+=dx }
        }.padding(16.dp)) {
        Text(label(n),style=Heading,maxLines=2)
        Text(n.body,Modifier.padding(vertical=16.dp),maxLines=6,overflow=TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Action(Icons.Rounded.DeleteOutline,t("Çöpe taşı","Move to trash"),click=trash)
            Action(Icons.Rounded.DriveFileMove,t("Taşı","Move"),click=move)
            Action(Icons.Rounded.PushPin,t("Sabitle","Pin"),Gold,pin)
        }
    }
}

@Composable fun Library.Settings(back:()->Unit, openOnboarding:()->Unit={}) {
    val ctx=LocalContext.current
    val tick=rememberResumeTick()
    var mode by remember { mutableStateOf(appMode(ctx)) }
    var guide by remember { mutableStateOf<List<GuideTopic>?>(null) }
    var penOn by remember { mutableStateOf(flag("penOn")) }
    var screenshotOn by remember { mutableStateOf(flag("screenshot")) }
    val request=rememberNeedRequester { tick.intValue++ }
    val assistant=remember(tick.intValue) { AssistantSessionBridge.isDefaultAssistant(ctx) }
    fun launch(intent: Intent) {
        runCatching {ctx.startActivity(intent)}.onFailure {toast(t("Açılamadı","Could not open"))}
    }
    @Composable fun toggleRow(key:String,title:String) {
        var checked by remember {mutableStateOf(flag(key))}
        Row(Modifier.fillMaxWidth().heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(title,Modifier.weight(1f));Switch(checked,{checked=it;toggle(key,it)})
        }
    }
    @Composable fun group(title:String,block:@Composable ColumnScope.()->Unit) {
        Column(Modifier.fillMaxWidth().background(CardBg,Round).padding(16.dp)) {
            Text(title,style=MaterialTheme.typography.labelLarge,color=Gold)
            block()
        }
    }
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Action(Icons.AutoMirrored.Rounded.ArrowBack,t("Geri","Back"),click=back)
                Text(t("Ayarlar","Settings"),style=Heading)
            }
            Row(Modifier.fillMaxWidth().background(Lift,Round).padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                Brand();Spacer(Modifier.weight(1f));Text("bykyo  ·  ${BuildConfig.VERSION_NAME}",color=Meta,style=Small)
            }
            group(t("SparkNote nasıl açılsın?","How should SparkNote open?")) {
                Spacer(Modifier.height(10.dp))
                ModePicker(mode) { mode=it;setAppMode(ctx,it) }
                if(assistant && mode!=AppMode.KAVSAK) Text(
                    t("Telefonunun asistanı hâlâ SparkNote. Güç tuşu AI asistanını açsın istiyorsan Android'in asistan ayarından onu yeniden seç.",
                        "SparkNote is still your phone's assistant. To have the power button open your AI, choose that app again in Android's assistant setting."),
                    Modifier.padding(top=10.dp),style=Small.copy(lineHeight=17.sp),color=Warning.takeUnless { Themes.current.light } ?: Danger)
                if(assistant && mode!=AppMode.KAVSAK) TextButton({request(Need.ASSISTANT)}) {Text(t("Asistan ayarını aç","Open assistant setting"))}
                ModeOptions(mode)
                needsFor(mode).filter { it in listOf(Need.ASSISTANT,Need.OVERLAY,Need.USAGE,Need.BATTERY) || mode==AppMode.NOTICE && it==Need.NOTIFICATIONS }
                    .filterNot { need -> remember(tick.intValue,need) { isNeedMet(ctx,need) } }.forEach { need ->
                        Spacer(Modifier.height(10.dp))
                        NeedCard(need,false,true,{guide=need.guide}) {request(need)}
                    }
                TextButton(openOnboarding) {Text(t("Tüm izinleri gör","See all permissions"))}
            }
            group(t("Hızlı yakalama","Quick capture")) {
                Row(Modifier.fillMaxWidth().heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(t("Ekran görüntüsü alma (SS)","Screenshot capture"),Modifier.weight(1f))
                    Switch(screenshotOn,{screenshotOn=it;toggle("screenshot",it)})
                }
                if(screenshotOn) {
                    toggleRow("auto",t("Otomatik ekran görüntüsü ekle","Attach screenshots automatically"))
                } else {
                    Text(
                        t("Hızlı yakalamada ekran görüntüsü alınmaz ve nota eklenmez.","Screenshots are not captured or attached during quick capture."),
                        style=Small,color=Meta
                    )
                }
                toggleRow("source",t("Bağlam etiketi","Context label"))
                CaptureRouting()
                toggleRow("blind",t("Kilit ekranında kör yakalama","Blind capture on lock screen"))
                Text(t("Kilitliyken yalnızca yeni metin yazabilirsin.","Only new text can be entered while locked."),style=Small,color=Meta)
            }
            group(t("Yedek ve kasa","Backup & vault")) { Spacer(Modifier.height(8.dp));DataSettings() }
            group(t("Kalem ve tuval","Pen & canvas")) {
                Row(Modifier.fillMaxWidth().heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(t("Bu cihazda kalem kullanıyorum","I use a stylus on this device"),Modifier.weight(1f))
                    Switch(penOn,{penOn=it;toggle("penOn",it)})
                }
                if(penOn) {
                    toggleRow("penOnly",t("Yalnız kalemle çiz","Draw only with stylus"))
                    StylusSettings()
                } else Text(t("Parmağınla çizebilirsin. Kalem ayarları gizli.","You can draw with your finger. Stylus settings are hidden."),style=Small,color=Meta)
            }
            AudioSettings()
            PeerControls(null)
            group(t("Güvenlik","Security")) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text(t("Uygulama kilidi","App lock"),Modifier.weight(1f))
                    Switch(appLock,{ value -> (ctx as MainActivity).access.verify {toggle("appLock",value)} })
                }
                Text(t("Android ekran kilidi veya biyometri","Android screen lock or biometrics"),style=Small,color=Meta)
            }
            group(t("Görünüm ve dil","Appearance & language")) {
                Text(t("Tema","Theme"),Modifier.padding(top=12.dp,bottom=8.dp))
                ThemePicker()
                Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(t("Dil","Language"),Modifier.weight(1f))
                    LanguageButton()
                }
            }
            group(t("Destek ve geri bildirim","Support & feedback")) {
                TextButton({launch(Intent(Intent.ACTION_VIEW,Uri.parse("https://buymeacoffee.com/bykyo")))}) { Text("Buy Me a Coffee") }
                TextButton({launch(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/conquERROR76/SparkNote/issues")))}) { Text(t("GitHub · Öneri ve geri bildirim","GitHub · Feedback")) }
            }
        }
    }
    guide?.let { GuideDialog(it) {guide=null} }
}

@Composable private fun Library.ThemePicker() {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Themes.all.forEach { p ->
            val active=p===Themes.current
            Row(Modifier.clip(CircleShape).background(p.background).border(if(active) 2.dp else 1.dp,if(active) Gold else Line,CircleShape)
                .selectable(active,role=androidx.compose.ui.semantics.Role.RadioButton) {Themes.select(context,p)}
                .heightIn(min=48.dp).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(16.dp).background(p.accent,CircleShape))
                Text(tx(p.tr,p.en),Modifier.padding(start=8.dp),color=p.text,style=Body.copy(fontSize=14.sp))
            }
        }
    }
}
