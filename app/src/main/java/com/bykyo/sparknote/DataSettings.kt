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

@Composable private fun Password(value:String,change:(String)->Unit,label:String=tx("Parola · en az 10 karakter","Password · at least 10 characters")) {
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
                feedback=if(mode=="Yedekle" || mode=="Geri yükle") tx("İşlem başarısız. Parolayı, dosyayı ve boş alanı kontrol et.","The operation failed. Check the password, file and free space.") else cloud.message(e)
            } finally {busy=false}
        }
    }
    val export=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
        if(uri!=null) task {
            val count=requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { backup(it,password) }
            tx("{0} kayıt yedeklendi","{0} records backed up", count)
        }
    }
    val restore=rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if(uri!=null) task {
            val count=requireNotNull(context.contentResolver.openInputStream(uri)).use {restoreBackup(it,password)}
            tx("{0} kayıt geri yüklendi","{0} records restored", count)
        }
    }
    TextButton({mode="Hesap"},enabled=!drive.connected&&!drive.busy) {Text(if(cloud.connected) "SparkNote · @${cloud.owner}" else tx("SparkNote hesabı","SparkNote account"))}
    Text(if(drive.connected) tx("Drive açıkken diğer eşitleme hizmeti kapalıdır.","The other sync service is off while Drive is connected.") else if(cloud.connected) cloud.status.ifBlank {tx("İlk eşitleme bekleniyor","Waiting for the first sync")} else tx("Hesapsız kullanımda notların bu cihazda kalır.","Without an account your notes stay on this device."),style=Small,color=Meta)
    Row {
        TextButton({mode="Yedekle"}) {Text(tx("Şifreli yedekle","Encrypted backup"))}
        TextButton({mode="Geri yükle"}) {Text(tx("Geri yükle","Restore"))}
    }
    TextButton({mode="Kasa"}) {Text(tx("Gizli kasa","Private vault"))}
    if(mode=="Kasa") { PrivateNotes {close()};return }
    if(mode.isEmpty()) return
    Dialog({if(!busy) close()},properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn)) {
        Column(Modifier.fillMaxWidth().background(CardBg,Round).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(when(mode) {"Hesap"->tx("SparkNote hesabı","SparkNote account");"Kayıt"->tx("Hesap oluştur","Create account");"Yedekle"->tx("Şifreli yedekle","Encrypted backup");else->tx("Geri yükle","Restore")},style=Heading)
            if(mode=="Hesap" && cloud.connected) {
                Text("@${cloud.owner}"); Text(cloud.address,style=Small,color=Meta)
                Text(tx("Kütüphaneye döndüğünde ve açık kaldığı sürece dakikada bir eşitlenir. Çıkışta yerel kopyalar cihazda kalır.","Syncs when you return to the library and once a minute while it is open. Local copies stay on the device after signing out."))
                Text(cloud.status,style=Small,color=Gold)
                Button({task {cloud.sync();cloud.status}},enabled=!busy) {Text(tx("Şimdi eşitle","Sync now"))}
                TextButton({task {if(cloud.logout()) tx("Çıkış yapıldı","Signed out") else tx("Yerel oturum kapandı. Sunucuya ulaşılamadı.","Signed out locally. The server could not be reached.")}},enabled=!busy) {Text(tx("Çıkış yap","Sign out"))}
            } else if(mode=="Hesap" || mode=="Kayıt") {
                val register=mode=="Kayıt"
                val fixed=cloud.owner!=null
                Text(tx("Bu önizleme için güvendiğin bir SparkNote sunucusunun adresi gerekir. Parolan unutulursa şifreli notlar kurtarılamaz.","You need the address of a SparkNote server you trust. Encrypted notes cannot be recovered if you forget your password."),style=Small,color=Meta)
                OutlinedTextField(url,{url=it},singleLine=true,label={Text(tx("https://sunucu","https://server"))},enabled=!fixed&&!busy)
                OutlinedTextField(user,{user=it},singleLine=true,label={Text(tx("Kullanıcı adı · a-z 0-9 . _ -","Username · a-z 0-9 . _ -"))},enabled=!fixed&&!busy)
                Password(password,{password=it})
                if(register) Password(confirm,{confirm=it},tx("Parolayı tekrarla","Repeat password"))
                Row {
                    Checkbox(consent,{consent=it})
                    Text(tx("Bu cihazdaki tüm notları ve ekleri bu hesapla birleştir ve eşitle. Kütüphane yalnız bu hesaba bağlanır.","Merge and sync all notes and attachments on this device with this account. The library links only to this account."),style=Small,modifier=Modifier.padding(top=8.dp))
                }
                Button({task {cloud.signIn(url,user,password,register);password="";confirm="";mode="Hesap";cloud.sync();cloud.status}},
                    enabled=consent&&!busy&&password.length>=10&&(!register||confirm==password)) {Text(if(register) tx("Hesap oluştur","Create account") else tx("Giriş yap","Sign in"))}
                if(!fixed) TextButton({mode=if(register) "Hesap" else "Kayıt";feedback=""},enabled=!busy) {Text(if(register) tx("Zaten hesabım var","I already have an account") else tx("Yeni hesap oluştur","Create a new account"))}
            } else {
                val saving=mode=="Yedekle"
                Text(if(saving) tx("Notlar, çöp kutusu, kasa ve ekler şifreli dosyaya yazılır. Bu parolayı ayrı sakla. Geçmiş ve cihaz ayarları dahil değil.","Notes, trash, vault and attachments are written to an encrypted file. Keep this password somewhere else. History and device settings are not included.")
                    else tx("Mevcut notların korunur. Aynı kimliğe sahip kayıtlar ayrı kopya olarak gelir.","Your existing notes are kept. Records with the same identity are added as separate copies."),style=Small,color=Meta)
                Password(password,{password=it})
                if(saving) Password(confirm,{confirm=it},tx("Parolayı tekrarla","Repeat password"))
                Button({if(saving) export.launch("SparkNote-${LocalDate.now()}.spark") else restore.launch(arrayOf("*/*"))},
                    enabled=!busy&&password.length>=10&&(!saving||password==confirm)) {Text(if(saving) tx("Konum seç","Choose location") else tx("Yedek seç","Choose backup"))}
            }
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(feedback.isNotEmpty()) Text(feedback,color=Danger)
            TextButton({close()},enabled=!busy) {Text(tx("Kapat","Close"))}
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
            Text(tx("Gizli kasa","Private vault"),style=Heading)
            val n=selected
            if(n==null) {
                Text(tx("Her özel metin ayrı bir parolayla korunur. Çıkmadan önce kaydet. Arka plana geçince kasa kilitlenir.","Each private text is protected by its own password. Save before you leave. The vault locks when the app goes to the background."),style=Small,color=Meta)
                Button({selected=Note(source=PRIVATE);open=true}) {Text(tx("Özel not oluştur","Create private note"))}
                list.forEachIndexed { i,item ->
                    TextButton({selected=item}) {Text(tx("Özel not {0}","Private note {0}", list.size-i)+"  ·  "+java.text.SimpleDateFormat("dd.MM.yy HH:mm",java.util.Locale.ROOT).format(java.util.Date(item.modified)))}
                }
            } else {
                if(open) OutlinedTextField(contents,{if(it.length<=48000)contents=it},Modifier.fillMaxWidth(),label={Text(tx("Özel not","Private note"))},minLines=5,enabled=!busy)
                if(!open||n.body.isEmpty()) Password(password,{password=it})
                if(n.body.isEmpty()) Password(confirm,{confirm=it},tx("Parolayı tekrarla","Repeat password"))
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
                                toast(tx("Kasaya kaydedildi","Saved to vault"));close()
                            }
                        } catch(e:Exception) {message=tx("Parola veya kayıt doğrulanamadı.","The password or record could not be verified.")}
                        finally {busy=false}
                    }
                },enabled=!busy&&password.length>=10&&(n.body.isNotEmpty()||password==confirm)&&(!open||contents.isNotBlank())) {Text(if(open) tx("Kaydet ve kilitle","Save and lock") else tx("Kilidi aç","Unlock"))}
            }
            if(busy) LinearProgressIndicator()
            if(message.isNotEmpty()) Text(message,color=Danger)
            TextButton(close,enabled=!busy) {Text(tx("Kapat","Close"))}
        }
    }
}
