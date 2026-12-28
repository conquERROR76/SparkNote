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
        throw DriveStop(tx("Drive için Google Play Hizmetleri’ni etkinleştir veya güncelle. Notların cihazda kalır.","Enable or update Google Play services for Drive. Your notes stay on the device."))
    val request=AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
        .setOptOutIncludingGrantedScopes(true)
    if('@' in email) request.setAccount(android.accounts.Account(email,"com.google"))
    val task=Identity.getAuthorizationClient(this@driveAuthorization).authorize(request.build())
    try {Tasks.await(task,25,java.util.concurrent.TimeUnit.SECONDS)}
    catch(e:java.util.concurrent.TimeoutException) {throw DriveStop(tx("Google yanıt vermedi. Bağlantını ve Play Hizmetleri’ni kontrol edip yeniden dene.","Google did not respond. Check your connection and Play services, then try again."))}
    catch(e:java.util.concurrent.ExecutionException) {throw e.cause?:e}
}

internal suspend fun Library.syncDriveWhileOpen(activity:Activity) {
    if(!drive.connected || drive.busy || !activity.hasWindowFocus()) return
    try {
        val auth=activity.driveAuthorization(drive.accountLabel)
        if(auth.hasResolution()) throw DriveStop(tx("SparkNote menüsünden Google Drive iznini yenile.","Renew Google Drive access from the SparkNote menu."))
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
    Text(if(drive.connected) drive.accountLabel else if(drive.bound) tx("Yeniden bağlanmak için aynı hesabı seç: {0}","Choose the same account to reconnect: {0}", drive.accountLabel) else tx("Yalnızca SparkNote’un gizli uygulama alanına erişir. Kişisel Drive dosyalarına erişmez.","Accesses only SparkNote’s hidden app folder. It cannot see your personal Drive files."),style=Small,color=Meta)
    if(cloud.connected) Text(tx("Önce SparkNote sunucusundan çıkış yap.","Sign out of the SparkNote server first."),color=Gold,style=Small)
    if(drive.status.isNotBlank()) Text(drive.status,style=Small,color=if(error.isEmpty()) Meta else Danger)
    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    Row {
        TextButton({
            runTask {
                val result=host.driveAuthorization(drive.accountLabel)
                if(result.hasResolution()) resolution.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent)).build())
                else authorized(result)
            }
        },enabled=!busy&&!cloud.connected) {Text(if(drive.connected) tx("Şimdi eşitle","Sync now") else tx("Google Drive’a bağlan","Connect Google Drive"))}
        if(drive.connected) TextButton({disconnect=true},enabled=!busy) {Text(tx("Bağlantıyı kes","Disconnect"))}
    }
    HorizontalDivider(color=Line)
    if(disconnect) AlertDialog(onDismissRequest={disconnect=false},title={Text(tx("Eşitlemeyi durdur?","Stop syncing?"))},
        text={Text(tx("Bu cihazdaki eşitleme anahtarı kaldırılır. Notların cihazda ve Drive’da kalır. Tekrar bağlanmak için aynı hesabı ve parolayı kullan. Google iznini ayrıca Google Hesabı ayarlarından kaldırabilirsin.","The sync key on this device is removed. Your notes stay on the device and in Drive. Use the same account and password to reconnect. You can revoke Google access separately in your Google Account settings."))},
        confirmButton={TextButton({drive.disconnect();disconnect=false}){Text(tx("Bağlantıyı kes","Disconnect"))}},
        dismissButton={TextButton({disconnect=false}){Text(tx("Vazgeç","Cancel"))}})
    val plan=preview?:return
    Dialog({if(!busy) reset()},properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn)) {
        Column(Modifier.fillMaxWidth().background(CardBg,Round).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(tx("İki kütüphaneyi birleştir","Merge both libraries"),style=Heading)
            Text(plan.account.label,color=Gold)
            Text(tx("Cihazda {0} kayıt · Drive’da {1} kayıt","{0} records on device · {1} records in Drive", plan.local, plan.remote))
            Text(tx("İki taraftaki notlar, çöp kutusu, kasa ve ekler eşitlenir. Çakışmalar kopyalanır. Klasör kilitleri cihazda kalır. Önceki sürümler Drive alanı kullanır.","Notes, trash, vault and attachments on both sides are synced. Conflicts are kept as copies. Folder locks stay on the device. Previous versions use Drive storage."),style=Small)
            Text(if(plan.fresh) tx("Ayrı bir eşitleme parolası belirle. Yeni cihazda bu parola gerekir. Unutursan kurtarılamaz.","Set a separate sync password. You will need it on a new device. It cannot be recovered if you forget it.")
                else tx("Diğer cihazda belirlediğin eşitleme parolasını gir. Google parolanı kullanma.","Enter the sync password you set on the other device. Do not use your Google password."),color=Meta,style=Small)
            OutlinedTextField(password,{password=it},label={Text(tx("Eşitleme parolası · en az 10 karakter","Sync password · at least 10 characters"))},singleLine=true,
                visualTransformation=PasswordVisualTransformation(),enabled=!busy)
            if(plan.fresh) OutlinedTextField(confirm,{confirm=it},label={Text(tx("Tekrarla","Repeat"))},singleLine=true,
                visualTransformation=PasswordVisualTransformation(),enabled=!busy)
            if(error.isNotEmpty()) Text(error,color=Danger)
            if(busy) LinearProgressIndicator()
            Button({
                runTask {
                    try {drive.sync(requireNotNull(api),plan,password)}
                    finally {if(drive.connected) reset()}
                }
            },enabled=!busy&&password.length>=10&&(!plan.fresh||confirm==password)) {Text(tx("Birleştir ve otomatik eşitle","Merge and sync automatically"))}
            TextButton({reset()},enabled=!busy){Text(tx("Vazgeç","Cancel"))}
        }
    }
}
