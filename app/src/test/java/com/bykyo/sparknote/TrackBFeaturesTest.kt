package com.bykyo.sparknote

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class TrackBFeaturesTest {

    @Test
    fun stylusDistanceThresholdSplitsLowPressureAndHover() {
        // Level 0 = off: never breaks contact
        assertFalse(StylusDistanceConfig.shouldBreakContact(pressure = 0.01f, distance = 0.8f, level = 0f))

        // At 50% lift level, low residual pressure breaks contact while normal pressure writes
        assertTrue(StylusDistanceConfig.shouldBreakContact(pressure = 0.05f, distance = 0f, level = 0.5f))
        assertFalse(StylusDistanceConfig.shouldBreakContact(pressure = 0.45f, distance = 0f, level = 0.5f))

        // Hover distance exceeding cutoff breaks contact even if pressure is non-zero
        assertTrue(StylusDistanceConfig.shouldBreakContact(pressure = 0.5f, distance = 0.9f, level = 0.5f))
    }

    @Test
    fun stylusLiftTailTrimRemovesTrailingLowPressureHairline() {
        val stroke = listOf(
            Dot(0f, 0f, 1.0f),
            Dot(10f, 0f, 1.05f),
            Dot(20f, 0f, 1.0f),
            Dot(30f, 0f, 0.95f),
            Dot(40f, 0f, 0.90f),
            Dot(50f, 0f, 0.48f),
            Dot(65f, 5f, 0.45f)
        )
        val trimmed = trimStylusLiftTail(stroke, liftLevel = 0.5f)
        assertTrue(trimmed.size < stroke.size)
        assertEquals(Dot(40f, 0f, 0.90f), trimmed.last())

        // Off level preserves all points
        assertEquals(stroke, trimStylusLiftTail(stroke, liftLevel = 0f))
    }

    @Test
    fun inkPalettePackingIsBackwardCompatibleWithLegacyStrokes() {
        // Legacy tones 0, 1, 2 decode to BALLPOINT and exact color index
        for (legacy in 0..2) {
            assertEquals(legacy, InkPalette.colorIndex(legacy))
            assertEquals(PenType.BALLPOINT, InkPalette.penType(legacy))
        }

        // Packed tones preserve both color index and pen type through Stroke encode/decode
        val packed = InkPalette.packTone(colorIndex = 5, penType = PenType.HIGHLIGHTER)
        val stroke = Stroke(listOf(Dot(1f, 2f, 1f), Dot(10f, 20f, 1f)), packed, 4.5f)
        val decoded = Stroke.decode(stroke.uid, stroke.encode())
        assertEquals(5, InkPalette.colorIndex(decoded.tone))
        assertEquals(PenType.HIGHLIGHTER, InkPalette.penType(decoded.tone))
    }

    @Test
    fun floatingTextBoxSerializationRoundTrip() {
        val boxes = listOf(
            FloatingTextBox(
                id = 42L,
                xDp = 120.5f,
                yDp = 240.25f,
                widthDp = 230f,
                text = "Serbest not kutusu",
                fontSizeSp = 18f,
                align = TextAlignMode.END,
                colorIndex = 3,
                bold = true,
                italic = true,
                underlined = false,
                boxed = true
            )
        )
        val json = FloatingTextBoxStore.serialize(boxes)
        val restored = FloatingTextBoxStore.deserialize(json)
        assertEquals(1, restored.size)
        assertEquals(boxes.first(), restored.first())
    }

    @Test
    fun inlineSelectionWrappingAndLinePrefixToggle() {
        val base = TextFieldValue("Merhaba dünya", TextRange(8, 13))
        val bolded = wrapInlineSelection(base, "**")
        assertEquals("Merhaba **dünya**", bolded.text)

        val unbolded = wrapInlineSelection(TextFieldValue(bolded.text, TextRange(8, 17)), "**")
        assertEquals("Merhaba dünya", unbolded.text)

        val headed = toggleCurrentLinePrefix(TextFieldValue("Başlık satırı", TextRange(3)), "## ")
        assertEquals("## Başlık satırı", headed.text)
        val unheaded = toggleCurrentLinePrefix(headed, "## ")
        assertEquals("Başlık satırı", unheaded.text)
    }
}
