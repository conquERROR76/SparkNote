package com.bykyo.sparknote

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.foundation.shape.RoundedCornerShape

class Palette(
    val id: String, val tr: String, val en: String,
    val background: Color, val card: Color, val lift: Color, val line: Color,
    val text: Color, val meta: Color, val accent: Color, val onAccent: Color,
    val danger: Color = Color(0xFFFF453A), val warning: Color = Color(0xFFFFD60A), val light: Boolean = false
)

object Themes {
    val all = listOf(
        Palette("bykyo", "bykyo", "bykyo",
            Color(0xFF0D0D0F), Color(0xFF18181D), Color(0xFF222229), Color(0xFF2C2C35),
            Color(0xFFF5F5F7), Color(0xFF9A9AA6), Color(0xFFFFDD00), Color(0xFF0D0D0F)),
        Palette("bykyo_oled", "bykyo OLED", "bykyo OLED",
            Color.Black, Color(0xFF0F0F12), Color(0xFF1B1B21), Color(0xFF2A2A32),
            Color(0xFFF5F5F7), Color(0xFF9A9AA6), Color(0xFFFFDD00), Color(0xFF0D0D0F)),
        Palette("oled", "Saf OLED siyah", "Pure OLED black",
            Color.Black, Color(0xFF0C0C0C), Color(0xFF1C1C1C), Color(0xFF303030),
            Color(0xFFCFCFD3), Color(0xFF96969B), Color.White, Color.Black),
        Palette("black", "Siyah", "Black",
            Color(0xFF121212), Color(0xFF1D1D1D), Color(0xFF292929), Color(0xFF393939),
            Color(0xFFECECEC), Color(0xFFA6A6A6), Color(0xFF9CC3FF), Color(0xFF0B1A2E)),
        Palette("white", "Beyaz", "White",
            Color.White, Color(0xFFF3F3F6), Color(0xFFE6E6EB), Color(0xFFD0D0D8),
            Color(0xFF17171B), Color(0xFF5C5C68), Color(0xFFB45309), Color.White,
            danger = Color(0xFFC62828), light = true),
        Palette("navy", "Lacivert", "Navy",
            Color(0xFF0A1328), Color(0xFF121F40), Color(0xFF1C2C56), Color(0xFF2C3F70),
            Color(0xFFEEF3FF), Color(0xFFA1B1D6), Color(0xFF92B7FF), Color(0xFF0A1328)),
        // The spark and the warning mark stay pale here: yellow on red is avoided on purpose.
        Palette("red", "Kırmızı", "Red",
            Color(0xFF1C0709), Color(0xFF2B0E11), Color(0xFF3F171C), Color(0xFF5E282F),
            Color(0xFFFFF1F0), Color(0xFFD3A7A7), Color(0xFFFFA8A0), Color(0xFF2B0508),
            danger = Color(0xFFFF6257), warning = Color(0xFFFFE9DC)),
        Palette("turquoise", "Turkuaz", "Turquoise",
            Color(0xFF04191B), Color(0xFF0B282B), Color(0xFF14393D), Color(0xFF225054),
            Color(0xFFEBFBFB), Color(0xFF97BDBF), Color(0xFF45E0D2), Color(0xFF00201D)),
        Palette("pink", "Pembe", "Pink",
            Color(0xFF1E0A16), Color(0xFF2E1222), Color(0xFF421D34), Color(0xFF60304D),
            Color(0xFFFFF0F7), Color(0xFFD4A5BF), Color(0xFFFF8FC8), Color(0xFF3A0A23))
    )
    var current by mutableStateOf(all.first())
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences("settings", 0)
        val id = prefs.getString("theme", null) ?: if (prefs.getBoolean("oled", false)) "bykyo_oled" else "bykyo"
        current = all.find { it.id == id } ?: all.first()
    }

    fun select(context: Context, palette: Palette) {
        context.getSharedPreferences("settings", 0).edit().putString("theme", palette.id).apply()
        current = palette
    }
}

val Ink: Color get() = Themes.current.background
val CardBg: Color get() = Themes.current.card
val Lift: Color get() = Themes.current.lift
val Line: Color get() = Themes.current.line
val Paper: Color get() = Themes.current.text
val Meta: Color get() = Themes.current.meta
val Gold: Color get() = Themes.current.accent
val OnGold: Color get() = Themes.current.onAccent
val Danger: Color get() = Themes.current.danger
val Warning: Color get() = Themes.current.warning

// Drawing colours belong to the paper, not to the theme, so ink never changes with it.
val SheetInk = Color(0xFF0D0D0F)
val SheetChalk = Color(0xFFF5F5F7)
val BrandGold = Color(0xFFFFDD00)

val Round = RoundedCornerShape(18.dp)
val Inter = FontFamily(Font(R.font.inter))
// Letter spacing breaks the joined Arabic letter forms.
val Heading: TextStyle get() = TextStyle(fontFamily = Inter, fontSize = 25.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
    letterSpacing = if (Lang.rtl) 0.sp else (-0.3).sp, textDirection = TextDirection.Content)
val Body = TextStyle(fontFamily = Inter, fontSize = 16.sp, lineHeight = 24.sp, textDirection = TextDirection.Content)
val Small = TextStyle(fontFamily = Inter, fontSize = 12.sp, fontWeight = FontWeight.Medium, textDirection = TextDirection.Content)

@Composable
fun Library.Theme(content: @Composable () -> Unit) {
    val base = if (Themes.current.light) lightColorScheme() else darkColorScheme()
    val colors = base.copy(primary = Gold, onPrimary = OnGold, primaryContainer = Lift, onPrimaryContainer = Paper,
        surface = CardBg, onSurface = Paper, background = Ink, onBackground = Paper,
        surfaceContainer = CardBg, surfaceContainerHigh = Lift, surfaceContainerHighest = Lift, surfaceContainerLow = CardBg,
        surfaceVariant = Lift, onSurfaceVariant = Meta, outline = Meta, outlineVariant = Line, error = Danger,
        secondaryContainer = Lift, onSecondaryContainer = Paper)
    MaterialTheme(colorScheme = colors, typography = Typography(headlineSmall = Heading.copy(fontSize = 21.sp, lineHeight = 27.sp), bodyLarge = Body,
        bodyMedium = Body.copy(fontSize = 14.sp), labelLarge = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
        titleLarge = Heading, labelSmall = Small)) {
        CompositionLocalProvider(
            LocalContentColor provides Paper,
            LocalLayoutDirection provides if (Lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) { content() }
    }
}

@Composable
fun Brand(modifier: Modifier = Modifier, size: TextUnit = 25.sp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp)) {
            Icon(painterResource(R.drawable.ic_brand_page), null, Modifier.fillMaxSize(), Paper)
            Icon(painterResource(R.drawable.ic_brand_lines), null, Modifier.fillMaxSize(), Meta)
            Icon(painterResource(R.drawable.ic_brand_spark), null, Modifier.fillMaxSize(), Gold)
        }
        Spacer(Modifier.width(8.dp))
        Text("SparkNote", style = Heading.copy(fontSize = size), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}
