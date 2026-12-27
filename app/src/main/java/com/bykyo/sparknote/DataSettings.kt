package com.bykyo.sparknote

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import kotlinx.coroutines.*
import java.time.*

@Composable private fun Password(value:String,change:(String)->Unit,label:String="Parola · en az 10 karakter") {
    OutlinedTextField(value,change,Modifier.fillMaxWidth(),singleLine=true,
        visualTransformation=PasswordVisualTransformation(),label={Text(label)})
}

@Composable internal fun Library.DataSettings() {
    val scope=rememberCoroutineScope()
    var mode by remember {mutableStateOf("")}
    var busy by remember {mutableStateOf(false)}
    var feedback by remember {mutableStateOf("")}
    var password by remember {mutableStateOf("")}
    var confirm by remember {mutableStateOf("")}
    var url by remember {mutableStateOf(cloud.address)}
    var user by remember {mutableStateOf(cloud.owner.orEmpty())}
    var consent by remember {mutableStateOf(false)}
    fun close() {mode="";password="";confirm="";feedback="";consent=false}
    fun task(block:suspend ()->String) {
        if(busy) return
        busy=true;feedback=""
        scope.launch {
            try { val message=block();close();toast(message) }
            catch(e:CancellationException) {throw e}
            catch(e:Exception) {
                feedback=if(mode=="Yedekle" || mode=="Geri yükle") "İşlem başarısız. Parolayı, dosyayı ve boş alanı kontrol et." else cloud.message(e)
            } finally {busy=false}
        }
    }
    val export=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
        if(uri!=null) task {
            val count=requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { backup(it,password) }
            "$count kayıt yedeklendi"
        }
    }
    val restore=rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if(uri!=null) task {
            val count=requireNotNull(context.contentResolver.openInputStream(uri)).use {restoreBackup(it,password)}
            "$count kayıt geri yüklendi"
        }
    }
    TextButton({mode="Hesap"},enabled=!drive.connected&&!drive.busy) {Text(if(cloud.connected) "SparkNote · @${cloud.owner}" else "SparkNote hesabı")}
    Text(if(drive.connected) "Drive açıkken diğer eşitleme hizmeti kapalıdır." else if(cloud.connected) cloud.status.ifBlank {"İlk eşitleme bekleniyor"} else "Hesapsız kullanımda notların bu cihazda kalır.",style=Small,color=Meta)
    Row {
        TextButton({mode="Yedekle"}) {Text("Şifreli yedekle")}
        TextButton({mode="Geri yükle"}) {Text("Geri yükle")}
    }
    TextButton({mode="Kasa"}) {Text("Gizli kasa")}
    if(mode=="Kasa") { PrivateNotes {close()};return }
    if(mode.isEmpty()) return
    Dialog({if(!busy) close()},properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn)) {
        Column(Modifier.fillMaxWidth().background(CardBg,Round).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(if(mode=="Hesap") "SparkNote hesabı" else mode,style=Heading)
            if(mode=="Hesap" && cloud.connected) {
                Text("@${cloud.owner}"); Text(cloud.address,style=Small,color=Meta)
                Text("Kütüphaneye döndüğünde ve açık kaldığı sürece dakikada bir eşitlenir. Çıkışta yerel kopyalar cihazda kalır.")
                Text(cloud.status,style=Small,color=Gold)
                Button({task {cloud.sync();cloud.status}},enabled=!busy) {Text("Şimdi eşitle")}
                TextButton({task {if(cloud.logout()) "Çıkış yapıldı" else "Yerel oturum kapandı. Sunucuya ulaşılamadı."}},enabled=!busy) {Text("Çıkış yap")}
            } else if(mode=="Hesap" || mode=="Kayıt") {
                val register=mode=="Kayıt"
                val fixed=cloud.owner!=null
                Text("Bu önizleme için güvendiğin bir SparkNote sunucusunun adresi gerekir. Parolan unutulursa şifreli notlar kurtarılamaz.",style=Small,color=Meta)
                OutlinedTextField(url,{url=it},singleLine=true,label={Text("https://sunucu")},enabled=!fixed&&!busy)
                OutlinedTextField(user,{user=it},singleLine=true,label={Text("Kullanıcı adı · a-z 0-9 . _ -")},enabled=!fixed&&!busy)
                Password(password,{password=it})
                if(register) Password(confirm,{confirm=it},"Parolayı tekrarla")
                Row {
                    Checkbox(consent,{consent=it})
                    Text("Bu cihazdaki tüm notları ve ekleri bu hesapla birleştir ve eşitle. Kütüphane yalnız bu hesaba bağlanır.",style=Small,modifier=Modifier.padding(top=8.dp))
                }
                Button({task {cloud.signIn(url,user,password,register);password="";confirm="";mode="Hesap";cloud.sync();cloud.status}},
                    enabled=consent&&!busy&&password.length>=10&&(!register||confirm==password)) {Text(if(register) "Hesap oluştur" else "Giriş yap")}
                if(!fixed) TextButton({mode=if(register) "Hesap" else "Kayıt";feedback=""},enabled=!busy) {Text(if(register) "Zaten hesabım var" else "Yeni hesap oluştur")}
            } else {
                val saving=mode=="Yedekle"
                Text(if(saving) "Notlar, çöp kutusu, kasa ve ekler şifreli dosyaya yazılır. Bu parolayı ayrı sakla. Geçmiş ve cihaz ayarları dahil değil."
                    else "Mevcut notların korunur. Aynı kimliğe sahip kayıtlar ayrı kopya olarak gelir.",style=Small,color=Meta)
                Password(password,{password=it})
                if(saving) Password(confirm,{confirm=it},"Parolayı tekrarla")
                Button({if(saving) export.launch("SparkNote-${LocalDate.now()}.spark") else restore.launch(arrayOf("*/*"))},
                    enabled=!busy&&password.length>=10&&(!saving||password==confirm)) {Text(if(saving) "Konum seç" else "Yedek seç")}
            }
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(feedback.isNotEmpty()) Text(feedback,color=Danger)
            TextButton({close()},enabled=!busy) {Text("Kapat")}
        }
    }
}

@Composable private fun Library.PrivateNotes(close:()->Unit) {
    val scope=rememberCoroutineScope()
    val owner=LocalContext.current as MainActivity
    var list by remember {mutableStateOf(emptyList<Note>())}
    var selected by remember {mutableStateOf<Note?>(null)}
    var password by remember {mutableStateOf("")}
    var confirm by remember {mutableStateOf("")}
    var contents by remember {mutableStateOf("")}
    var open by remember {mutableStateOf(false)}
    var busy by remember {mutableStateOf(false)}
    var message by remember {mutableStateOf("")}
    LaunchedEffect(Unit) {list=withContext(io) {store.summaries().filter {it.source==PRIVATE}}}
    DisposableEffect(owner) {
        val observer=androidx.lifecycle.LifecycleEventObserver {_,event->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP) close()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {owner.lifecycle.removeObserver(observer)}
    }
    Dialog({if(!busy)close()},properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn)) {
        Column(Modifier.fillMaxWidth().background(CardBg,Round).verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Gizli kasa",style=Heading)
            val n=selected
            if(n==null) {
                Text("Her özel metin ayrı bir parolayla korunur. Çıkmadan önce kaydet. Arka plana geçince kasa kilitlenir.",style=Small,color=Meta)
                Button({selected=Note(source=PRIVATE);open=true}) {Text("Özel not oluştur")}
                list.forEachIndexed { i,item ->
                    TextButton({selected=item}) {Text("Özel not ${list.size-i}  ·  "+java.text.SimpleDateFormat("dd.MM.yy HH:mm",java.util.Locale.ROOT).format(java.util.Date(item.modified)))}
                }
            } else {
                if(open) OutlinedTextField(contents,{if(it.length<=48000)contents=it},Modifier.fillMaxWidth(),label={Text("Özel not")},minLines=5,enabled=!busy)
                if(!open||n.body.isEmpty()) Password(password,{password=it})
                if(n.body.isEmpty()) Password(confirm,{confirm=it},"Parolayı tekrarla")
                Button({
                    busy=true;message=""
                    val pass=password
                    scope.launch {
                        try {
                            if(!open) {
                                contents=withContext(Dispatchers.IO) {
                                    val bytes=Base64.decode(requireNotNull(withContext(io){store.full(n.id)}).body,Base64.NO_WRAP)
                                    Portable.crypt(Portable.key(pass,bytes.copyOf(16)),bytes.copyOfRange(16,bytes.size),PRIVATE,false).decodeToString()
                                }
                                open=true
                            } else {
                                val body=withContext(Dispatchers.IO) {
                                    val salt=Portable.salt()
                                    Base64.encodeToString(salt+Portable.crypt(Portable.key(pass,salt),contents.toByteArray(),PRIVATE,true),Base64.NO_WRAP)
                                }
                                withContext(io) {store.applyChanges(listOf(n.copy(body=body,modified=System.currentTimeMillis())),false,true)}
                                toast("Kasaya kaydedildi");close()
                            }
                        } catch(e:Exception) {message="Parola veya kayıt doğrulanamadı."}
                        finally {busy=false}
                    }
                },enabled=!busy&&password.length>=10&&(n.body.isNotEmpty()||password==confirm)&&(!open||contents.isNotBlank())) {Text(if(open) "Kaydet ve kilitle" else "Kilidi aç")}
            }
            if(busy) LinearProgressIndicator()
            if(message.isNotEmpty()) Text(message,color=Danger)
            TextButton(close,enabled=!busy) {Text("Kapat")}
        }
    }
}
