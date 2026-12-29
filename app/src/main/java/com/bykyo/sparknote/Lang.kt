package com.bykyo.sparknote

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import org.json.JSONObject

/**
 * App language. Turkish and English texts live in the source next to each other. The other
 * languages come from assets/i18n/<code>.json, keyed by the English text.
 */
object Lang {
    val choices = listOf(
        "tr" to "Türkçe",
        "en" to "English",
        "ar" to "العربية",
        "ru" to "Русский",
        "de" to "Deutsch",
        "sl" to "Slovenščina",
        "es" to "Español",
        "zh" to "中文",
        "pt" to "Português",
        "pt-BR" to "Português (Brasil)",
        "fr" to "Français",
        "hi" to "हिन्दी"
    )
    private const val PREF = "lang"

    var code by mutableStateOf("tr")
        private set
    val rtl get() = code == "ar"

    @Volatile
    private var table: Map<String, String> = emptyMap()

    fun load(context: Context) {
        val prefs = context.getSharedPreferences("settings", 0)
        val saved = prefs.getString(PREF, null)
        val initial = saved ?: when {
            prefs.getBoolean("en", false) -> "en"
            prefs.getBoolean("onboarding_done", false) -> "tr"
            else -> {
                val loc = Locale.getDefault()
                val tag = "${loc.language}-${loc.country}"
                choices.firstOrNull { it.first.equals(tag, ignoreCase = true) }?.first
                    ?: choices.firstOrNull { it.first == loc.language }?.first
                    ?: "en"
            }
        }
        // Stored right away: the guesses above change once the first run is finished.
        if (saved == null) prefs.edit().putString(PREF, initial).apply()
        apply(context, initial)
    }

    fun select(context: Context, value: String) {
        if (choices.none { it.first == value }) return
        context.getSharedPreferences("settings", 0).edit().putString(PREF, value).apply()
        apply(context, value)
    }

    private fun apply(context: Context, value: String) {
        table = if (value == "tr" || value == "en") emptyMap() else runCatching {
            val json = JSONObject(context.assets.open("i18n/$value.json").use { it.readBytes().decodeToString() })
            buildMap { json.keys().forEach { put(it, json.getString(it)) } }
        }.getOrDefault(emptyMap())
        code = value
    }

    fun translate(english: String): String = table[english] ?: english
}

/** Picks the text for the current language and fills the {0}, {1} placeholders. */
fun tx(tr: String, english: String, vararg args: Any?): String {
    val pattern = when (Lang.code) {
        "tr" -> tr
        "en" -> english
        else -> Lang.translate(english)
    }
    if (args.isEmpty()) return pattern
    return PLACEHOLDER.replace(pattern) { m ->
        val index = m.groupValues[1].toInt()
        if (index < args.size) args[index].toString() else m.value
    }
}

private val PLACEHOLDER = Regex("""\{(\d)\}""")

/** The [english] flag keeps the pure text helpers testable without an app language. */
fun appLocale(english: Boolean): Locale = when {
    !english -> Locale.forLanguageTag("tr-TR")
    Lang.code == "tr" || Lang.code == "en" -> Locale.ENGLISH
    else -> Locale.forLanguageTag(Lang.code)
}

private val TEMPLATE_LINE = Regex("""^(\s*(?:(?:#+|•|☐|>|\d+\.)\s+)?(?:\d\d:\d\d(?: - \d\d:\d\d)? · )?)(.*)$""")

internal fun localizedTemplates(
    date: String, shortDate: String, time: String, items: List<NoteTemplate>
): List<NoteTemplate> {
    if (Lang.code == "tr" || Lang.code == "en") return items
    fun line(source: String): String {
        val (prefix, core) = TEMPLATE_LINE.find(source)?.destructured ?: return source
        if (core.isBlank()) return source
        val shown = listOf(date, shortDate).firstOrNull { it in core }
        val key = if (shown == null) core else core.replace(shown, "{0}").replace(time, "{1}")
        val text = Lang.translate(key)
        return prefix + if (shown == null) text else text.replace("{0}", shown).replace("{1}", time)
    }
    return items.map { item ->
        item.copy(
            name = line(item.name),
            subtitle = line(item.subtitle),
            defaultTitle = line(item.defaultTitle),
            body = item.body.lines().joinToString("\n", transform = ::line)
        )
    }
}
