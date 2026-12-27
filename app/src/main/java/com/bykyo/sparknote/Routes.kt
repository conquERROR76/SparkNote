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

@Composable fun Library.CaptureRouting() {
    val access=(LocalContext.current as MainActivity).access
    var open by remember {mutableStateOf(false)}
    TextButton({if(!access.unlocked && lockedFolders.isNotEmpty()) access.verify {open=true} else open=true}) {
        Text(t("Otomatik klasör ve etiket","Automatic folder and tag"))
    }
    if(open) AlertDialog({open=false},title={Text(t("Yakalama kuralları","Capture rules"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("assistant" to t("Asistan","Assistant"),"quick" to t("Widget ve hızlı ayarlar","Widget & quick settings"),
                "share" to t("Paylaş menüsü","Share menu")).forEach { (key,label) ->
                var menu by remember {mutableStateOf(false)}
                var folder by remember {mutableLongStateOf(settings.getLong("route_$key",0))}
                var tag by remember {mutableStateOf(settings.getString("tag_$key","").orEmpty())}
                Text(label,color=Gold)
                Box {
                    TextButton({menu=true}) {Text(find(folder)?.title ?: t("Gelen Kutusu","Inbox"))}
                    DropdownMenu(menu,{menu=false}) {
                        val available=notes.filter {it.kind!=Kind.PAGE && it.trash==0L}
                        (listOf(Note(id=0,title=t("Gelen Kutusu","Inbox")))+available).forEach { dest ->
                            DropdownMenuItem({Text(dest.title)},{folder=dest.id;menu=false;settings.edit().putLong("route_$key",folder).apply()})
                        }
                    }
                }
                OutlinedTextField(tag,{
                    tag=it.filter { c -> c.isLetterOrDigit() || c=='_' || c=='-' }.take(40)
                    settings.edit().putString("tag_$key",tag).apply()
                },singleLine=true,label={Text(t("Etiket","Tag"))},prefix={Text("#")})
            }
        }
    },confirmButton={TextButton({open=false}) {Text(t("Bitti","Done"))}})
}