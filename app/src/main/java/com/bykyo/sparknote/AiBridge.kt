package com.bykyo.sparknote

import android.app.AppOpsManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

const val AI_PREFS_NAME = "spark_ai_bridge"
const val PREF_KIVILCIM_TARGET = "kivilcim_target"
const val PREF_KAVSAK_TARGET = "kavsak_target"
private const val PREF_CUSTOM = "custom_ai"
private const val CUSTOM = "pkg:"
const val AI_TARGET_AUTO = "Auto"
const val AI_TARGET_ALL = "All"

val aiPackages: Map<String, List<String>> = linkedMapOf(
    "Gemini" to listOf("com.google.android.apps.bard", "com.google.android.googlequicksearchbox"),
    "ChatGPT" to listOf("com.openai.chatgpt"),
    "Claude" to listOf("com.anthropic.claude"),
    "Perplexity" to listOf("ai.perplexity.app.android"),
    "Copilot" to listOf("com.microsoft.copilot"),
    "DeepSeek" to listOf("com.deepseek.chat"),
    "Grok" to listOf("ai.x.grok")
)

/** Apps the user added by hand are stored as "pkg:<package>". */
fun customAiTargets(context: Context): List<String> =
    context.getSharedPreferences(AI_PREFS_NAME, Context.MODE_PRIVATE)
        .getStringSet(PREF_CUSTOM, emptySet()).orEmpty().sorted()

fun addCustomAi(context: Context, packageName: String): String {
    aiPackages.entries.firstOrNull { packageName in it.value }?.let { return it.key }
    val key = CUSTOM + packageName
    context.getSharedPreferences(AI_PREFS_NAME, Context.MODE_PRIVATE).edit()
        .putStringSet(PREF_CUSTOM, customAiTargets(context).toSet() + key).apply()
    return key
}

fun removeCustomAi(context: Context, key: String) {
    context.getSharedPreferences(AI_PREFS_NAME, Context.MODE_PRIVATE).edit()
        .putStringSet(PREF_CUSTOM, customAiTargets(context).toSet() - key).apply()
}

private fun packagesOf(key: String): List<String> =
    if (key.startsWith(CUSTOM)) listOf(key.removePrefix(CUSTOM)) else aiPackages[key].orEmpty()

/** Installed AI apps: the ones SparkNote knows, then the ones the user added. */
fun installedAiTargets(context: Context): List<String> =
    (aiPackages.keys + customAiTargets(context)).filter { isAiTargetInstalled(context, it) }

fun aiTargetLabel(context: Context, key: String): String = when {
    key == AI_TARGET_AUTO -> tx("Telefonun asistanı", "Phone assistant")
    key == AI_TARGET_ALL -> tx("Tüm AI uygulamaları", "All AI apps")
    key.startsWith(CUSTOM) -> runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(key.removePrefix(CUSTOM), 0)).toString()
    }.getOrDefault(key.removePrefix(CUSTOM))
    else -> key
}

fun preferredKivilcimTarget(context: Context): String {
    return context.getSharedPreferences(AI_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(PREF_KIVILCIM_TARGET, AI_TARGET_AUTO)
        ?: AI_TARGET_AUTO
}

fun setPreferredKivilcimTarget(context: Context, target: String) {
    context.getSharedPreferences(AI_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(PREF_KIVILCIM_TARGET, target)
        .apply()
}

fun preferredKavsakAi(context: Context): String {
    val saved = context.getSharedPreferences(AI_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(PREF_KAVSAK_TARGET, null)
    if (!saved.isNullOrBlank() && (saved in aiPackages || isAiTargetInstalled(context, saved))) return saved
    return firstInstalledAiTarget(context) ?: "Gemini"
}

fun setPreferredKavsakAi(context: Context, target: String) {
    context.getSharedPreferences(AI_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(PREF_KAVSAK_TARGET, target)
        .apply()
}

fun systemAssistantPackages(context: Context): Set<String> {
    val out = linkedSetOf<String>()
    val cr = context.contentResolver
    for (key in listOf("voice_interaction_service", "assistant")) {
        val raw = runCatching { Settings.Secure.getString(cr, key) }.getOrNull().orEmpty()
        val pkg = ComponentName.unflattenFromString(raw)?.packageName
            ?: raw.substringBefore('/').takeIf { it.contains('.') }
        if (!pkg.isNullOrBlank() && pkg != context.packageName) {
            out += pkg
        }
    }
    return out
}

fun watchedPackagesFor(context: Context, targetKey: String): Set<String> {
    return when (targetKey) {
        AI_TARGET_AUTO -> {
            val sys = systemAssistantPackages(context)
            if (sys.isNotEmpty()) sys + aiPackages["Gemini"].orEmpty()
            else aiPackages["Gemini"].orEmpty().toSet()
        }
        AI_TARGET_ALL -> {
            val all = linkedSetOf<String>()
            all += systemAssistantPackages(context)
            aiPackages.values.forEach { all += it }
            customAiTargets(context).forEach { all += packagesOf(it) }
            all
        }
        else -> packagesOf(targetKey).toSet()
    }
}

fun hasOverlayPermission(context: Context): Boolean {
    return Settings.canDrawOverlays(context)
}

fun openOverlaySettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
        .onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
}

fun hasUsageStatsAccess(context: Context): Boolean {
    val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
    val mode = if (Build.VERSION.SDK_INT >= 29) {
        appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
    } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

fun openUsageAccessSettings(context: Context) {
    val withPkg = Intent(
        Settings.ACTION_USAGE_ACCESS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(withPkg) }
        .onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
}

fun isKivilcimReady(context: Context): Boolean {
    return hasOverlayPermission(context) && hasUsageStatsAccess(context)
}

fun isAiTargetInstalled(context: Context, targetName: String): Boolean {
    return resolveInstalledPackage(context, targetName) != null
}

fun firstInstalledAiTarget(context: Context): String? {
    return installedAiTargets(context).firstOrNull()
}

private fun resolveInstalledPackage(context: Context, targetName: String): String? {
    val pm = context.packageManager
    val candidates = packagesOf(targetName)
    for (pkg in candidates) {
        val installed = runCatching { pm.getPackageInfo(pkg, 0) != null }.getOrDefault(false)
        if (installed) return pkg
    }
    return null
}

private fun writeShareScreenshot(context: Context, bitmap: Bitmap): Uri? {
    return runCatching {
        val dir = File(context.cacheDir, "outgoing").apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith("spark_ai_") }?.forEach { runCatching { it.delete() } }
        val file = File(dir, "spark_ai_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out))
        }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }.getOrNull()
}

fun handoffToAi(
    context: Context,
    targetName: String,
    text: String,
    screenshot: Bitmap?,
    includeScreenshot: Boolean
): Boolean {
    val cleanText = text.trim()
    val label = aiTargetLabel(context, targetName)
    val pkg = resolveInstalledPackage(context, targetName)
    val imageUri = if (includeScreenshot && screenshot != null) writeShareScreenshot(context, screenshot) else null
    val pm = context.packageManager

    // 1. If we have image or text, try sending directly to the chosen AI app
    if (imageUri != null || cleanText.isNotEmpty()) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (imageUri != null) {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, imageUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (cleanText.isNotEmpty()) putExtra(Intent.EXTRA_TEXT, cleanText)
            } else {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, cleanText)
            }
            if (pkg != null) setPackage(pkg)
        }
        if (pkg != null && sendIntent.resolveActivity(pm) != null) {
            return runCatching {
                context.startActivity(sendIntent)
                true
            }.getOrDefault(false)
        }
        // Fallback: if chosen AI is installed, copy text to clipboard and open the AI app directly
        if (pkg != null) {
            val launch = pm.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launch != null) {
                if (cleanText.isNotEmpty()) {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText("SparkNote", cleanText))
                    Toast.makeText(
                        context,
                        tx("Metin panoya kopyalandı — {0} açılıyor","Text copied — opening {0}", label),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return runCatching {
                    context.startActivity(launch)
                    true
                }.getOrDefault(false)
            }
        }
        // Final fallback: system share sheet
        val chooser = Intent.createChooser(
            sendIntent.apply { setPackage(null) },
            tx("AI'a sor","Ask AI")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    // 2. Empty note & no screenshot: just launch the chosen AI app immediately
    if (pkg != null) {
        val launch = pm.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launch != null) {
            return runCatching {
                context.startActivity(launch)
                true
            }.getOrDefault(false)
        }
    }

    Toast.makeText(
        context,
        tx("{0} bu cihazda yüklü değil","{0} is not installed on this device", label),
        Toast.LENGTH_SHORT
    ).show()
    return false
}
