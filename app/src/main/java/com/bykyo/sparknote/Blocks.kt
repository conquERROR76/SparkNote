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

import android.graphics.BitmapFactory
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextDecoration
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

private val syntax=Regex("""(?m)^#{1,3} .+$|^> .+$|^☑ .+$|^`[^`]*`$|\[\[[^\]\n]+]]|#[\p{L}\p{N}_]+""")
internal fun blockStyle(light:Boolean)=VisualTransformation { value ->
    val styled=AnnotatedString.Builder(value)
    val accent=if(light) Color(0xFF245CC4) else Gold
    syntax.findAll(value.text).forEach { match ->
        val s=match.value
        val style=when {
            s.startsWith("☑") -> SpanStyle(color=Meta,textDecoration=TextDecoration.LineThrough)
            s.startsWith("> ") -> SpanStyle(color=accent,fontStyle=FontStyle.Italic)
            s.startsWith("`") -> SpanStyle(fontFamily=FontFamily.Monospace,background=Meta.copy(alpha=.16f))
            s.startsWith("[[") -> SpanStyle(color=accent,textDecoration=TextDecoration.Underline)
            s.startsWith("# ") || s.startsWith("## ") -> SpanStyle(fontWeight=FontWeight.Bold,fontSize=20.sp)
            else -> SpanStyle(color=accent)
        }
        styled.addStyle(style,match.range.first,match.range.last+1)
    }
    TransformedText(styled.toAnnotatedString(),OffsetMapping.Identity)
}

@Composable internal fun Library.BlockTools(note:Note,change:(Note)->Unit,open:((Note)->Unit)?) {
    var menu by remember {mutableStateOf(false)}
    var blocks by remember {mutableStateOf(false)}
    var linking by remember {mutableStateOf(false)}
    var kind by remember {mutableIntStateOf(-1)}
    val haptic=LocalHapticFeedback.current
    fun append(line:String) {
        change(note.copy(body=note.body+if(note.body.isEmpty()) line else "\n"+line))
    }
    val types=listOf(t("Başlık","Heading"),t("Görev","Task"),t("Alıntı","Quote"),t("Kod","Code"),t("Katlanır bölüm","Toggle"),t("Etiket","Tag"))
    Box {
        Action(Icons.Rounded.AddCircleOutline,t("Bloklar","Blocks")) {menu=true}
        DropdownMenu(menu,{menu=false}) {
            DropdownMenuItem({Text(t("Okuma ve görevler","Reading & tasks"),color=Gold)},{menu=false;blocks=true})
            types.forEachIndexed { i,s -> DropdownMenuItem({Text(s)},{menu=false;kind=i}) }
            if(open!=null) DropdownMenuItem({Text(t("Not bağlantısı","Note link"))},{linking=true;menu=false})
        }
    }
    if(kind>=0) {
        var value by remember {mutableStateOf("")}
        var label by remember {mutableStateOf("")}
        AlertDialog({kind=-1},title={Text(types[kind])},text={Column {
            if(kind==4) OutlinedTextField(label,{label=it},singleLine=true,label={Text(types[0])})
            OutlinedTextField(value,{value=it},singleLine=true,label={Text(t("Metin","Text"))})
        }},confirmButton={TextButton({
            val line=when(kind) {
                0 -> "# $value"
                1 -> "☐ $value"
                2 -> "> $value"
                3 -> "`$value`"
                4 -> "▸ "+label+" | "+value
                else -> "#"+value.trim().replace(" ","_")
            }
            append(line);kind=-1
        },enabled=value.isNotBlank() && (kind!=4 || label.isNotBlank())) { Text(t("Ekle","Insert")) }})
    }
    if(linking || blocks) {
        val host=LocalContext.current as? MainActivity
        val hidden=if(host?.access?.unlocked==true) emptySet() else lockedFolders.flatMap { notes.branch(it) }.toSet()
        val targets=notes.filter {it.kind==Kind.PAGE && it.trash==0L && it.id!=note.id && it.id !in hidden && it.title.isNotBlank()}
        val lines=note.body.lines()
        fun dismiss() { linking=false;blocks=false }
        AlertDialog(::dismiss,title={Text(if(linking) t("Not bağlantısı","Note link") else label(note))},text={
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=440.dp)) {
                if(linking) {
                    if(targets.isEmpty()) item {Text(t("Başlıklı başka bir not yok.","No other titled notes."))}
                    items(targets) { target -> TextButton({append("[["+target.title+"]]");dismiss()}) { Text(target.title) } }
                } else itemsIndexed(lines) { i,s ->
                    when {
                        s.startsWith("☐ ") || s.startsWith("☑ ") -> {
                            val checked=s.startsWith("☑")
                            Row(Modifier.fillMaxWidth().clickable {
                                val updated=lines.toMutableList()
                                updated[i]=(if(checked) "☐" else "☑")+s.drop(1)
                                change(note.copy(body=updated.joinToString("\n")))
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },verticalAlignment=Alignment.CenterVertically) {
                                Checkbox(checked,null,Modifier.padding(10.dp))
                                Text(s.drop(2))
                            }
                        }
                        s.startsWith("▸ ") -> {
                            var expanded by remember {mutableStateOf(false)}
                            TextButton({expanded=!expanded}) {Text((if(expanded) "▾ " else "▸ ")+s.drop(2).substringBefore(" | "))}
                            if(expanded) Text(s.substringAfter(" | "),Modifier.padding(10.dp))
                        }
                        else -> {
                            Text(blockStyle(false).filter(AnnotatedString(s)).text,Modifier.padding(vertical=4.dp))
                            if(open!=null) targets.filter { s.contains("[["+it.title+"]]") }.forEach { target ->
                                TextButton({dismiss();open(target)}) { Text("↗ "+target.title) }
                            }
                        }
                    }
                }
            }
        },confirmButton={TextButton(::dismiss){Text(t("Kapat","Close"))}})
    }
}

@Composable internal fun Library.ScanTools(note:Note,change:(Note)->Unit) {
    var show by remember {mutableStateOf(false)}
    var busy by remember {mutableStateOf(false)}
    val current by rememberUpdatedState(note)
    val scope=rememberCoroutineScope()
    val latest by rememberUpdatedState(change)
    if(note.images.isEmpty()) return
    fun scan(name:String) {
        busy=true
        scope.launch {
            val recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val bitmap=withContext(Dispatchers.IO) {
                    val file=File(context.filesDir,name)
                    val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    BitmapFactory.decodeFile(file.path,opts)
                    opts.inSampleSize=sampleSize(maxOf(opts.outWidth,opts.outHeight),2400)
                    opts.inJustDecodeBounds=false
                    requireNotNull(BitmapFactory.decodeFile(file.path,opts))
                }
                val result=CompletableDeferred<String>()
                recognizer.process(InputImage.fromBitmap(bitmap,0))
                    .addOnSuccessListener {result.complete(it.text)}
                    .addOnFailureListener {result.completeExceptionally(it)}
                val text=result.await()
                if(text.isBlank()) toast(t("Yazı bulunamadı","No text found"))
                else latest(current.copy(body=listOf(current.body,text).filter {it.isNotEmpty()}.joinToString("\n")))
            } catch(e:CancellationException) {throw e}
            catch(e:Exception) { toast(t("OCR hazır değil. Google Play Hizmetlerini kontrol et.","OCR unavailable. Check Google Play services.")) }
            finally { busy=false;recognizer.close() }
        }
    }
    Box {
        if(busy) CircularProgressIndicator(Modifier.size(24.dp))
        else Action(Icons.Rounded.DocumentScanner,t("Görselden yazı al","Recognize text"),Gold) {show=true}
        DropdownMenu(show,{show=false}) {
            note.images.forEach { name -> DropdownMenuItem({Thumb(name,78)},{show=false;scan(name)}) }
        }
    }
}