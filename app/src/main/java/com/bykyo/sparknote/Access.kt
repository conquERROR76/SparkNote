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

import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager

internal class Access(private val activity: ComponentActivity) {
    private val db by lazy { Library.get(activity) }
    private val keyguard by lazy {activity.getSystemService(KeyguardManager::class.java)}
    private var success: (() -> Unit)?=null
    private var cancel: CancellationSignal?=null
    var unlocked by mutableStateOf(false)
        private set
    private val credentials=activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finish(it.resultCode==android.app.Activity.RESULT_OK)
    }
    private fun finish(ok:Boolean) {
        val action=success
        success=null
        cancel=null
        if(ok) { unlocked=true;action?.invoke() }
    }
    fun verify(action:()->Unit) {
        if(!keyguard.isDeviceSecure) {
            db.toast(db.t("Önce Android ekran kilidini ayarla.","Set an Android screen lock first."))
            return
        }
        if(success!=null) return
        success=action
        if(Build.VERSION.SDK_INT>=30) {
            val prompt=BiometricPrompt.Builder(activity).setTitle("SparkNote")
                .setSubtitle(db.t("Kimliğini doğrula","Verify your identity"))
                .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
                .build()
            val signal=CancellationSignal()
            cancel=signal
            prompt.authenticate(signal,activity.mainExecutor,object:BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult) = finish(true)
                override fun onAuthenticationError(code:Int,message:CharSequence) = finish(false)
            })
        } else {
            @Suppress("DEPRECATION")
            val intent=keyguard.createConfirmDeviceCredentialIntent("SparkNote",null)
            if(intent!=null) credentials.launch(intent) else finish(false)
        }
    }
    fun lock() { unlocked=false }
    fun secure(value:Boolean) {
        if(value) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

@Composable internal fun Library.ProtectedHome(
    access:Access,
    open:Long,
    handled:()->Unit,
    pairUri:String?=null,
    pairHandled:()->Unit={}
) {
    val restricted=lockedFolders.isNotEmpty() || appLock
    SideEffect { access.secure(restricted) }
    if(appLock && !access.unlocked) {
        Column(Modifier.fillMaxSize().background(Ink),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.Center) {
            Brand()
            Spacer(Modifier.height(24.dp))
            Button({access.verify { }}) {Text(t("Kilidi aç","Unlock"))}
        }
        LaunchedEffect(Unit) { access.verify { } }
    } else Home(open,handled,pairUri,pairHandled)
}
