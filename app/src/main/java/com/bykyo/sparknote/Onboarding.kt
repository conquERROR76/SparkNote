package com.bykyo.sparknote

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Library.LanguageButton() {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }) {
            Icon(Icons.Rounded.Language, null, Modifier.size(18.dp), Gold)
            Text(Lang.choices.first { it.first == Lang.code }.second, Modifier.padding(start = 6.dp), color = Gold)
        }
        DropdownMenu(open, { open = false }) {
            Lang.choices.forEach { (code, name) ->
                DropdownMenuItem({ Text(name, color = if (code == Lang.code) Gold else Paper) }, { open = false; setLanguage(code) })
            }
        }
    }
}

@Composable
internal fun Library.OnboardingOverlay(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    var mode by remember { mutableStateOf(appMode(ctx)) }
    var guide by remember { mutableStateOf<List<GuideTopic>?>(null) }
    val request = rememberNeedRequester { tick.intValue++ }
    // Older Android versions grant some permissions at install time. Those are not a choice, so they are not listed.
    val preset = rememberSaveable {
        ArrayList(if (settings.getBoolean("onboarding_done", false)) emptyList()
            else Need.entries.filter { isNeedMet(ctx, it) }.map { it.name })
    }
    val needs = needsFor(mode).filter { it.name !in preset }
    val met = remember(tick.intValue, mode) { needs.filter { isNeedMet(ctx, it) }.toSet() }
    LaunchedEffect(tick.intValue) { syncAppMode(ctx) }

    Column(Modifier.fillMaxSize().background(Ink), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Brand(Modifier.weight(1f))
                LanguageButton()
            }
            Text(t("SparkNote nasıl açılsın?", "How should SparkNote open?"), style = Heading.copy(fontSize = 21.sp), color = Paper)
            Text(t("Bunu Ayarlar'dan istediğin zaman değiştirebilirsin.", "You can change this in Settings at any time."),
                style = Body.copy(fontSize = 14.sp), color = Meta)
            ModePicker(mode) { mode = it; setAppMode(ctx, it) }
            Spacer(Modifier.height(8.dp))
            Text(t("İzinler", "Permissions"), style = Heading.copy(fontSize = 21.sp), color = Paper)
            Text(t("Hepsi isteğe bağlı. Kapalı bıraktığın iznin özelliği çalışmaz, notların çalışır.",
                "All of them are optional. A feature stays off without its permission. Your notes work either way."),
                style = Body.copy(fontSize = 14.sp, lineHeight = 20.sp), color = Meta)
            needs.forEach { need ->
                NeedCard(need, need in met, showLoss = false, onGuide = { guide = need.guide }) { request(need) }
            }
        }
        HorizontalDivider(color = Line)
        val finish = {
            settings.edit().putBoolean("onboarding_done", true).apply()
            setAppMode(ctx, mode)
            onFinish()
        }
        Box(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(16.dp)) {
            val label = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            if (met.size == needs.size) Button(finish, label, shape = CircleShape) {
                Text(t("Başla", "Start"), fontWeight = FontWeight.Bold)
            } else OutlinedButton(finish, label, shape = CircleShape, border = BorderStroke(1.dp, Gold)) {
                Text(if (met.isEmpty()) t("İzin vermeden başla", "Start without permissions")
                    else t("Bu izinlerle başla", "Start with these permissions"), color = Paper, fontWeight = FontWeight.Bold)
            }
        }
    }
    guide?.let { GuideDialog(it) { guide = null } }
}
