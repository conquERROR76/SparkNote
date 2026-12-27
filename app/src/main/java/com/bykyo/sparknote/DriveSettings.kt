package com.bykyo.sparknote

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.*

private suspend fun Activity.driveAuthorization(email:String):AuthorizationResult=withContext(Dispatchers.IO) {
    val available=com.google.android.gms.common.GoogleApiAvailability.getInstance()
        .isGooglePlayServicesAvailable(this@driveAuthorization,17895000)
    if(available!=com.google.android.gms.common.ConnectionResult.SUCCESS)
        throw DriveStop("Drive için Google Play Hizmetleri’ni etkinleştir veya güncelle. Notların cihazda kalır.")
    val request=AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
        .setOptOutIncludingGrantedScopes(true)
    if('@' in email) request.setAccount(android.accounts.Account(email,"com.google"))
    val task=Identity.getAuthorizationClient(this@driveAuthorization).authorize(request.build())
    try {Tasks.await(task,25,java.util.concurrent.TimeUnit.SECONDS)}
    catch(e:java.util.concurrent.TimeoutException) {throw DriveStop("Google yanıt vermedi. Bağlantını ve Play Hizmetleri’ni kontrol edip yeniden dene.")}
    catch(e:java.util.concurrent.ExecutionException) {throw e.cause?:e}
}

internal suspend fun Library.syncDriveWhileOpen(activity:Activity) {
    if(!drive.connected || drive.busy || !activity.hasWindowFocus()) return
    try {
        val auth=activity.driveAuthorization(drive.accountLabel)
        if(auth.hasResolution()) throw DriveStop("Ayarlar’dan Google Drive iznini yenile.")
        if(drive.connected) drive.sync(DriveApi(requireNotNull(auth.accessToken)))
    } catch(e:CancellationException) {throw e}
    catch(e:Exception) {drive.report(e)}
}

@Composable internal fun Library.DriveSettings() {
    val host=LocalContext.current as Activity
    val scope=rememberCoroutineScope()
    var waiting by remember { mutableStateOf(false) }
    var api by remember { mutableStateOf<AppFiles?>(null) }
    var preview by remember { mutableStateOf<DrivePreview?>(null) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var disconnect by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val busy=drive.busy||waiting
    fun reset() {api=null;preview=null;password="";confirm="";error=""}
    fun runTask(job:suspend ()->Unit) {
        waiting=true;error=""
        scope.launch {
            try {job()}
            catch(e:CancellationException) {throw e}
            catch(e:Exception) {drive.report(e);error=drive.status}
            finally {waiting=false}
        }
    }
    suspend fun authorized(result:AuthorizationResult) {
        val client=DriveApi(requireNotNull(result.accessToken))
        if(drive.connected) drive.sync(client)
        else {preview=drive.preview(client);api=client}
    }
    val resolution=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if(result.resultCode==Activity.RESULT_OK) runTask {
            authorized(Identity.getAuthorizationClient(host).getAuthorizationResultFromIntent(result.data))
        } else waiting=false
    }
    Spacer(Modifier.height(12.dp))
    Text("Google Drive",style=MaterialTheme.typography.titleMedium)
    Text(if(drive.connected) drive.accountLabel else if(drive.bound) "Yeniden bağlanmak için aynı hesabı seç: "+drive.accountLabel else "Yalnızca SparkNote’un gizli uygulama alanına erişir. Kişisel Drive dosyalarına erişmez.",style=Small,color=Meta)
    if(cloud.connected) Text("Önce SparkNote sunucusundan çıkış yap.",color=Gold,style=Small)
    if(drive.status.isNotBlank()) Text(drive.status,style=Small,color=if(error.isEmpty()) Meta else Danger)
    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    Row {
        TextButton({
            runTask {
                val result=host.driveAuthorization(drive.accountLabel)
                if(result.hasResolution()) resolution.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent)).build())
                else authorized(result)
            }
        },enabled=!busy&&!cloud.connected) {Text(if(drive.connected) "Şimdi eşitle" else "Google Drive’a bağlan")}
        if(drive.connected) TextButton({disconnect=true},enabled=!busy) {Text("Bağlantıyı kes")}
    }
    HorizontalDivider(color=Line)
    if(disconnect) AlertDialog(onDismissRequest={disconnect=false},title={Text("Eşitlemeyi durdur?")},
        text={Text("Bu cihazdaki eşitleme anahtarı kaldırılır. Notların cihazda ve Drive’da kalır. Tekrar bağlanmak için aynı hesabı ve parolayı kullan. Google iznini ayrıca Google Hesabı ayarlarından kaldırabilirsin.")},
        confirmButton={TextButton({drive.disconnect();disconnect=false}){Text("Bağlantıyı kes")}},
        dismissButton={TextButton({disconnect=false}){Text("Vazgeç")}})
    val plan=preview?:return
    Dialog({if(!busy) reset()},properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn)) {
        Column(Modifier.fillMaxWidth().background(CardBg,Round).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("İki kütüphaneyi birleştir",style=Heading)
            Text(plan.account.label,color=Gold)
            Text("Cihazda ${plan.local} kayıt · Drive’da ${plan.remote} kayıt")
            Text("İki taraftaki notlar, çöp kutusu, kasa ve ekler eşitlenir. Çakışmalar kopyalanır. Klasör kilitleri cihazda kalır. Önceki sürümler Drive alanı kullanır.",style=Small)
            Text(if(plan.fresh) "Ayrı bir eşitleme parolası belirle. Yeni cihazda bu parola gerekir. Unutursan kurtarılamaz."
                else "Diğer cihazda belirlediğin eşitleme parolasını gir. Google parolanı kullanma.",color=Meta,style=Small)
            OutlinedTextField(password,{password=it},label={Text("Eşitleme parolası · en az 10 karakter")},singleLine=true,
                visualTransformation=PasswordVisualTransformation(),enabled=!busy)
            if(plan.fresh) OutlinedTextField(confirm,{confirm=it},label={Text("Tekrarla")},singleLine=true,
                visualTransformation=PasswordVisualTransformation(),enabled=!busy)
            if(error.isNotEmpty()) Text(error,color=Danger)
            if(busy) LinearProgressIndicator()
            Button({
                runTask {
                    try {drive.sync(requireNotNull(api),plan,password)}
                    finally {if(drive.connected) reset()}
                }
            },enabled=!busy&&password.length>=10&&(!plan.fresh||confirm==password)) {Text("Birleştir ve otomatik eşitle")}
            TextButton({reset()},enabled=!busy){Text("Vazgeç")}
        }
    }
}
