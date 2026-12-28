package com.bykyo.sparknote

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class LaunchableApp(val packageName: String, val label: String, val icon: Drawable?)

private fun launchableApps(context: Context): List<LaunchableApp> {
    val pm = context.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .filter { it.activityInfo.packageName != context.packageName }
        .distinctBy { it.activityInfo.packageName }
        .map { LaunchableApp(it.activityInfo.packageName, it.loadLabel(pm).toString(), runCatching { it.loadIcon(pm) }.getOrNull()) }
        .sortedBy { it.label.lowercase() }
}

/** Lets the user add an AI app that SparkNote does not recognise. */
@Composable
internal fun AddAiDialog(onDismiss: () -> Unit, onPicked: (String) -> Unit) {
    val ctx = LocalContext.current
    val apps by produceState<List<LaunchableApp>?>(null) { value = withContext(Dispatchers.IO) { launchableApps(ctx) } }
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tx("AI uygulaması ekle", "Add an AI app")) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(tx("Uygulama ara", "Search apps")) })
                Spacer(Modifier.height(8.dp))
                val list = apps
                if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(list.filter { it.label.contains(query.trim(), ignoreCase = true) }, key = { it.packageName }) { app ->
                        Row(Modifier.fillMaxWidth().clickable { onPicked(addCustomAi(ctx, app.packageName)) }.heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            val icon = remember(app.packageName) { runCatching { app.icon?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull() }
                            if (icon != null) Image(icon, null, Modifier.size(32.dp)) else Icon(Icons.Rounded.Apps, null, Modifier.size(32.dp))
                            Text(app.label, Modifier.padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(tx("İptal", "Cancel")) } }
    )
}

/** Shared by the note card and by the settings screen. */
@Composable
internal fun AiTargetMenu(expanded: Boolean, selected: String, watching: Boolean, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val ctx = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    val targets = remember(expanded, version) {
        val installed = installedAiTargets(ctx)
        if (watching) listOf(AI_TARGET_AUTO) + installed + AI_TARGET_ALL else installed
    }
    DropdownMenu(expanded, onDismiss) {
        targets.forEach { target ->
            DropdownMenuItem(
                text = { Text(aiTargetLabel(ctx, target), color = if (target == selected) Gold else Paper) },
                onClick = { onDismiss(); onSelect(target) },
                trailingIcon = if (target in customAiTargets(ctx)) ({
                    IconButton({
                        removeCustomAi(ctx, target)
                        version++
                        if (target == selected) onSelect(if (watching) AI_TARGET_AUTO else firstInstalledAiTarget(ctx) ?: "Gemini")
                    }) { Icon(Icons.Rounded.Close, tx("Listeden çıkar", "Remove from list"), tint = Meta) }
                }) else null
            )
        }
        if (targets.isNotEmpty()) HorizontalDivider(color = Line)
        DropdownMenuItem(
            text = { Text(tx("AI uygulaması ekle", "Add an AI app")) },
            leadingIcon = { Icon(Icons.Rounded.Add, null, tint = Gold) },
            onClick = { onDismiss(); adding = true }
        )
    }
    if (adding) AddAiDialog({ adding = false }) { adding = false; onSelect(it) }
}

@Composable
internal fun AiTargetRow(title: String, selected: String, watching: Boolean, onSelect: (String) -> Unit) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clickable { open = true }.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title)
                Text(aiTargetLabel(ctx, selected), style = Small, color = Gold)
            }
            Icon(Icons.Rounded.ExpandMore, null, tint = Meta)
        }
        AiTargetMenu(open, selected, watching, { open = false }, onSelect)
    }
    OutlinedButton({ adding = true }, Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp), Gold)
        Text(tx("AI uygulaması ekle", "Add an AI app"), Modifier.padding(start = 8.dp), color = Paper)
    }
    if (adding) AddAiDialog({ adding = false }) { adding = false; onSelect(it) }
}
