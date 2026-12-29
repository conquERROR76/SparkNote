package com.bykyo.sparknote

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class SparkBubbleAndShapesTest {

    // =========================================================================
    // Task 1: ARW Audio Format
    // =========================================================================

    @Test
    fun arwAudioFormatLookupAndAvailability() {
        assertEquals(AudioFormatOption.ARW, AudioFormatOption.fromId("arw"))
        assertEquals(AudioFormatOption.ARW, AudioFormatOption.fromId("ARW"))
        assertEquals(AudioFormatOption.ARW, AudioFormatOption.fromFileName("audio_20260401_120000_ab12cd.arw"))
        assertEquals("arw", AudioFormatOption.ARW.extension)
        assertEquals("ARW", AudioFormatOption.ARW.label)
        assertEquals("audio/wav", AudioFormatOption.ARW.mimeType)
        assertTrue(AudioFormatOption.ARW.isEncoderAvailable())
        assertTrue(newAudioFileName(AudioFormatOption.ARW).endsWith(".arw"))
    }

    // =========================================================================
    // Task 2: ForegroundTracker & Gemini Matching (SparkBubble.kt)
    // =========================================================================

    @Test
    fun foregroundTrackerNormalAiOpenAndSwitchAway() {
        val tracker = ForegroundTracker(ownPackage = "com.bykyo.sparknote")
        val watched = setOf("com.openai.chatgpt", "com.google.android.googlequicksearchbox")

        val show = tracker.processEvents(
            events = listOf(
                TrackedUsageEvent("com.openai.chatgpt", "com.openai.chatgpt.MainActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_000L)
            ),
            watchedPackages = watched,
            nowMs = 1_050L
        )
        assertTrue(show)

        // Switching to a non-AI app hides immediately (no debounce wait)
        val afterChrome = tracker.processEvents(
            events = listOf(
                TrackedUsageEvent("com.openai.chatgpt", "com.openai.chatgpt.MainActivity", ForegroundTracker.EVENT_ACTIVITY_PAUSED, 2_000L),
                TrackedUsageEvent("com.android.chrome", "org.chromium.chrome.browser.ChromeTabbedActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 2_010L)
            ),
            watchedPackages = watched,
            nowMs = 2_050L
        )
        assertFalse(afterChrome)
    }

    @Test
    fun foregroundTrackerResistsOutOfOrderSplashStopAndWindowReplay() {
        val tracker = ForegroundTracker(ownPackage = "com.bykyo.sparknote")
        val watched = setOf("com.openai.chatgpt")

        assertTrue(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent("com.openai.chatgpt", "SplashActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_000L),
                    TrackedUsageEvent("com.openai.chatgpt", "MainActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_150L),
                    TrackedUsageEvent("com.openai.chatgpt", "SplashActivity", ForegroundTracker.EVENT_ACTIVITY_STOPPED, 1_300L)
                ),
                watchedPackages = watched,
                nowMs = 1_350L
            )
        )

        // Overlapping window replays an older PAUSED event for MainActivity from t=1100 -> must be ignored!
        assertTrue(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent("com.openai.chatgpt", "MainActivity", ForegroundTracker.EVENT_ACTIVITY_PAUSED, 1_100L),
                    TrackedUsageEvent("com.openai.chatgpt", "SplashActivity", ForegroundTracker.EVENT_ACTIVITY_STOPPED, 1_300L)
                ),
                watchedPackages = watched,
                nowMs = 1_600L
            )
        )
    }

    @Test
    fun foregroundTrackerIgnoresTransientImeAndSystemUi() {
        val tracker = ForegroundTracker(ownPackage = "com.bykyo.sparknote")
        val watched = setOf("com.anthropic.claude")

        assertTrue(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent("com.anthropic.claude", "MainActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_000L)
                ),
                watchedPackages = watched,
                nowMs = 1_050L
            )
        )

        // Opening Gboard, Samsung Keyboard, SystemUI, or permission controller must NOT hide the bubble
        assertTrue(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent("com.google.android.inputmethod.latin", "LatinIME", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_200L),
                    TrackedUsageEvent("com.android.systemui", "StatusBar", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_300L),
                    TrackedUsageEvent("com.samsung.android.honeyboard", "HoneyBoard", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_400L),
                    TrackedUsageEvent("com.vendor.customkeyboard.app", "KeyboardActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_500L),
                    TrackedUsageEvent("com.google.android.permissioncontroller", "GrantPermissions", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_600L)
                ),
                watchedPackages = watched,
                nowMs = 1_650L
            )
        )
    }

    @Test
    fun foregroundTrackerAppliesHideDebounceOnBarePause() {
        val tracker = ForegroundTracker(ownPackage = "com.bykyo.sparknote", hideDebounceMs = 500L)
        val watched = setOf("com.openai.chatgpt")

        assertTrue(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent("com.openai.chatgpt", "MainActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_000L)
                ),
                watchedPackages = watched,
                nowMs = 1_000L
            )
        )

        // AI activity pauses without another non-AI app resuming yet -> debounce keeps bubble visible
        assertTrue(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent("com.openai.chatgpt", "MainActivity", ForegroundTracker.EVENT_ACTIVITY_PAUSED, 2_000L)
                ),
                watchedPackages = watched,
                nowMs = 2_000L
            )
        )
        assertTrue(tracker.processEvents(emptyList(), watched, nowMs = 2_450L))
        // Once debounce window elapses (>= 500ms), bubble hides
        assertFalse(tracker.processEvents(emptyList(), watched, nowMs = 2_550L))
    }

    @Test
    fun geminiActivityMatchingAndUserInteractionOverlay() {
        val googlePkg = "com.google.android.googlequicksearchbox"
        assertTrue(ForegroundTracker.isMatchingAiActivity(googlePkg, "com.google.android.apps.search.assistant.GeminiActivity"))
        assertTrue(ForegroundTracker.isMatchingAiActivity(googlePkg, "com.google.android.apps.search.assistant.FloatyActivity"))
        assertTrue(ForegroundTracker.isMatchingAiActivity(googlePkg, "com.google.android.apps.search.robin.RobinActivity"))
        assertTrue(ForegroundTracker.isMatchingAiActivity(googlePkg, "com.google.android.apps.search.assistant.LiveActivity"))
        assertTrue(ForegroundTracker.isMatchingAiActivity(googlePkg, "com.google.android.apps.search.assistant.DigitalAssistantActivity"))
        assertTrue(ForegroundTracker.isMatchingAiActivity(googlePkg, ""))

        // Regular Google Search must NOT trigger the bubble
        assertFalse(ForegroundTracker.isMatchingAiActivity(googlePkg, "com.google.android.googlequicksearchbox.SearchActivity"))
        assertFalse(ForegroundTracker.isMatchingAiActivity(googlePkg, "com.google.android.apps.search.googleapp.activity.GoogleAppActivity"))

        // Gemini overlay sheet firing USER_INTERACTION without ACTIVITY_RESUMED must show bubble
        val tracker = ForegroundTracker(ownPackage = "com.bykyo.sparknote")
        val watched = setOf(googlePkg)
        assertTrue(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent(googlePkg, "com.google.android.apps.search.assistant.FloatyActivity", ForegroundTracker.EVENT_USER_INTERACTION, 3_000L)
                ),
                watchedPackages = watched,
                nowMs = 3_100L
            )
        )
    }

    @Test
    fun foregroundTrackerRecoversAfterCaptureActivityCloses() {
        val own = "com.bykyo.sparknote"
        val googlePkg = "com.google.android.googlequicksearchbox"
        val watched = setOf(googlePkg)
        val tracker = ForegroundTracker(ownPackage = own)

        // 1. Gemini overlay opens
        assertTrue(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent(googlePkg, "RobinActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 1_000L)
                ),
                watchedPackages = watched,
                nowMs = 1_050L
            )
        )

        // 2. User taps bubble -> CaptureActivity opens and Gemini overlay fires paused
        tracker.notifyCaptureLaunched(2_000L)
        assertFalse(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent(googlePkg, "RobinActivity", ForegroundTracker.EVENT_ACTIVITY_PAUSED, 2_010L),
                    TrackedUsageEvent(own, "CaptureActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 2_020L)
                ),
                watchedPackages = watched,
                nowMs = 2_050L
            )
        )

        // 3. User closes CaptureActivity -> Gemini overlay is still underneath without firing fresh RESUMED
        assertTrue(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent(own, "CaptureActivity", ForegroundTracker.EVENT_ACTIVITY_PAUSED, 4_000L),
                    TrackedUsageEvent(own, "CaptureActivity", ForegroundTracker.EVENT_ACTIVITY_STOPPED, 4_030L)
                ),
                watchedPackages = watched,
                nowMs = 4_100L
            )
        )

        // 4. Later user goes Home -> launcher resumes -> bubble hides immediately
        assertFalse(
            tracker.processEvents(
                events = listOf(
                    TrackedUsageEvent("com.google.android.apps.nexuslauncher", "NexusLauncherActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 5_000L)
                ),
                watchedPackages = watched,
                nowMs = 5_050L
            )
        )
    }

    @Test
    fun foregroundTrackerColdStartWideWindowRecovery() {
        val tracker = ForegroundTracker(ownPackage = "com.bykyo.sparknote")
        val watched = setOf("com.openai.chatgpt")
        assertTrue(tracker.needsWideRecovery())

        val recovered = tracker.reconstructFromWideWindow(
            events = listOf(
                TrackedUsageEvent("com.android.chrome", "ChromeActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 10_000L),
                TrackedUsageEvent("com.android.chrome", "ChromeActivity", ForegroundTracker.EVENT_ACTIVITY_PAUSED, 20_000L),
                TrackedUsageEvent("com.openai.chatgpt", "MainActivity", ForegroundTracker.EVENT_ACTIVITY_RESUMED, 20_100L)
            ),
            watchedPackages = watched,
            nowMs = 90_000L
        )
        assertTrue(recovered)
        assertFalse(tracker.needsWideRecovery())
    }

    // =========================================================================
    // Task 3a: transformShapePoints (SmartShapes.kt)
    // =========================================================================

    @Test
    fun transformShapePointsScalesAndRotatesAroundPivotPreservingPressure() {
        val pts = listOf(
            Dot(110f, 100f, 0.7f),
            Dot(100f, 120f, 1.3f)
        )
        val transformed = transformShapePoints(
            points = pts,
            pivotX = 100f,
            pivotY = 100f,
            scaleFactor = 2f,
            rotationRad = (PI / 2.0).toFloat()
        )
        assertEquals(2, transformed.size)
        // (10, 0) * 2 rotated +90 deg -> (0, 20) -> (100, 120)
        assertEquals(100f, transformed[0].x, 0.05f)
        assertEquals(120f, transformed[0].y, 0.05f)
        assertEquals(0.7f, transformed[0].pressure, 0.001f)

        // (0, 20) * 2 rotated +90 deg -> (-40, 0) -> (60, 100)
        assertEquals(60f, transformed[1].x, 0.05f)
        assertEquals(100f, transformed[1].y, 0.05f)
        assertEquals(1.3f, transformed[1].pressure, 0.001f)
    }

    // =========================================================================
    // Task 3b: AiShapeRecognizer (AiShapes.kt)
    // =========================================================================

    @Test
    fun aiShapeRecognizesWobblyFreehandCloud() {
        // Build a messy freehand 6-puff cloud with realistic hand wobble
        val raw = AiShapeRecognizer.generateCloud(InkBounds(40f, 60f, 260f, 180f), 1f)
        val wobbly = raw.mapIndexed { idx, p ->
            val wobbleX = (sin(idx * 1.7) * 3.8).toFloat()
            val wobbleY = (cos(idx * 2.3) * 3.4).toFloat()
            Dot(p.x + wobbleX, p.y + wobbleY, 0.9f)
        }
        val rec = AiShapeRecognizer.recognize(wobbly)
        assertNotNull("Expected wobbly cloud to be recognized", rec)
        assertEquals(AiShapeKind.CLOUD, rec!!.kind)
        assertNull(rec.geometricKind)
        assertTrue(rec.strokes.isNotEmpty())
        assertTrue(rec.strokes.first().size >= 40)
        // Verify generated cloud closes cleanly
        val out = rec.strokes.first()
        assertTrue(hypot(out.first().x - out.last().x, out.first().y - out.last().y) < 1f)
    }

    @Test
    fun aiShapeRecognizesFlatBottomFreehandCloud() {
        // Classic doodle cloud: 4 scalloped arches across top/sides + flat-ish bottom
        val pts = ArrayList<Dot>()
        fun addArc(cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Double, endDeg: Double, steps: Int) {
            for (i in 0..steps) {
                val a = Math.toRadians(startDeg + (endDeg - startDeg) * i / steps)
                val jitter = if (i % 2 == 0) 1.5f else -1.5f
                pts.add(Dot(cx + (rx * cos(a)).toFloat() + jitter, cy + (ry * sin(a)).toFloat() - jitter, 1f))
            }
        }
        // Left bump, upper-left bump, upper-right bump, right bump, then flat base back to left
        addArc(85f, 148f, 32f, 30f, 90.0, 270.0, 12)
        addArc(120f, 114f, 35f, 34f, 175.0, 335.0, 12)
        addArc(182f, 114f, 35f, 34f, 205.0, 360.0, 12)
        addArc(217f, 148f, 32f, 30f, 270.0, 450.0, 12)
        for (i in 1..12) {
            val t = i / 12f
            pts.add(Dot(217f - 132f * t, 178f + (sin(i * 1.1) * 2.2).toFloat(), 1f))
        }
        val rec = AiShapeRecognizer.recognize(pts)
        assertNotNull("Expected flat-bottom cloud to be recognized", rec)
        assertEquals(AiShapeKind.CLOUD, rec!!.kind)
    }

    @Test
    fun aiShapeRecognizesHeart() {
        val raw = AiShapeRecognizer.generateHeart(InkBounds(60f, 50f, 200f, 180f), 1f)
        val wobbly = raw.mapIndexed { idx, p ->
            Dot(p.x + (sin(idx * 1.9) * 2.5).toFloat(), p.y + (cos(idx * 1.4) * 2.5).toFloat(), 1f)
        }
        val rec = AiShapeRecognizer.recognize(wobbly)
        assertNotNull("Expected heart to be recognized", rec)
        assertEquals(AiShapeKind.HEART, rec!!.kind)
    }

    @Test
    fun aiShapeRecognizesFivePointStarOutlineAndPentagram() {
        // 1. 10-vertex closed star outline
        val outline = AiShapeRecognizer.generateStar(InkBounds(50f, 50f, 190f, 190f), 1f).mapIndexed { i, p ->
            Dot(p.x + (if (i % 2 == 0) 1.8f else -1.8f), p.y, 1f)
        }
        val recOutline = AiShapeRecognizer.recognize(outline)
        assertNotNull("Expected 10-vertex star outline to be recognized", recOutline)
        assertEquals(AiShapeKind.STAR, recOutline!!.kind)

        // 2. Single-stroke 5-point pentagram
        val cx = 140f
        val cy = 140f
        val r = 75f
        val order = listOf(0, 2, 4, 1, 3, 0)
        val verts = order.map { k ->
            val a = -PI / 2.0 + k * 2.0 * PI / 5.0
            Dot(cx + (r * cos(a)).toFloat(), cy + (r * sin(a)).toFloat())
        }
        val pentagram = ArrayList<Dot>()
        for (i in 0 until verts.lastIndex) {
            val a = verts[i]
            val b = verts[i + 1]
            for (s in 0 until 10) {
                val t = s / 10f
                pentagram.add(Dot(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            }
        }
        pentagram.add(verts.last())
        val recPentagram = AiShapeRecognizer.recognize(pentagram)
        assertNotNull("Expected single-stroke pentagram to be recognized", recPentagram)
        assertEquals(AiShapeKind.STAR, recPentagram!!.kind)
    }

    @Test
    fun aiShapeRecognizesCheckmarkLightningWaveAndHouse() {
        // 1. Checkmark
        val check = buildList {
            for (i in 0..8) add(Dot(40f + i * 5f, 110f + i * 7f))
            for (i in 1..14) add(Dot(80f + i * 8f, 166f - i * 9f))
        }
        val recCheck = AiShapeRecognizer.recognize(check)
        assertNotNull("Expected checkmark", recCheck)
        assertEquals(AiShapeKind.CHECKMARK, recCheck!!.kind)

        // 2. Lightning bolt
        val bolt = AiShapeRecognizer.generateLightning(InkBounds(60f, 30f, 140f, 200f), mirrored = false, pressure = 1f)
            .mapIndexed { i, p -> Dot(p.x + (sin(i * 1.3) * 1.8).toFloat(), p.y, 1f) }
        val recBolt = AiShapeRecognizer.recognize(bolt)
        assertNotNull("Expected lightning bolt", recBolt)
        assertEquals(AiShapeKind.LIGHTNING, recBolt!!.kind)

        // 3. Wave
        val wave = List(48) { i ->
            val t = i / 47.0
            Dot(30f + (220.0 * t).toFloat(), 120f + (24.0 * sin(2.0 * PI * 2.0 * t)).toFloat())
        }
        val recWave = AiShapeRecognizer.recognize(wave)
        assertNotNull("Expected wave", recWave)
        assertEquals(AiShapeKind.WAVE, recWave!!.kind)

        // 4. House
        val house = AiShapeRecognizer.generateHouse(InkBounds(50f, 40f, 190f, 190f), 1f)
            .mapIndexed { i, p -> Dot(p.x + (cos(i * 1.1) * 1.6).toFloat(), p.y, 1f) }
        val recHouse = AiShapeRecognizer.recognize(house)
        assertNotNull("Expected house", recHouse)
        assertEquals(AiShapeKind.HOUSE, recHouse!!.kind)
    }

    @Test
    fun aiShapeRecognizesSpeechBubbleMoonBraceAndPolygons() {
        // 1. Speech bubble (bottom-left tail)
        val speech = AiShapeRecognizer.generateSpeechBubble(
            InkBounds(40f, 40f, 220f, 170f),
            tailBottom = true,
            tailLeft = true,
            pressure = 1f
        )
        val recSpeech = AiShapeRecognizer.recognize(speech)
        assertNotNull("Expected speech bubble", recSpeech)
        assertEquals(AiShapeKind.SPEECH_BUBBLE, recSpeech!!.kind)

        // 2. Crescent moon
        val moon = AiShapeRecognizer.generateMoon(InkBounds(60f, 40f, 170f, 180f), openingRight = true, pressure = 1f)
        val recMoon = AiShapeRecognizer.recognize(moon)
        assertNotNull("Expected crescent moon", recMoon)
        assertEquals(AiShapeKind.MOON, recMoon!!.kind)

        // 3. Curly brace `{`
        val brace = AiShapeRecognizer.generateBrace(InkBounds(80f, 30f, 130f, 190f), left = true, pressure = 1f)
        val recBrace = AiShapeRecognizer.recognize(brace)
        assertNotNull("Expected curly brace", recBrace)
        assertEquals(AiShapeKind.BRACE, recBrace!!.kind)

        // 4. Regular hexagon
        val hexVerts = List(6) { i ->
            val a = -PI / 2.0 + i * 2.0 * PI / 6.0
            Dot(140f + (70f * cos(a)).toFloat(), 140f + (70f * sin(a)).toFloat())
        }
        val hexPts = buildList {
            for (i in 0 until 6) {
                val a = hexVerts[i]
                val b = hexVerts[(i + 1) % 6]
                for (s in 0 until 8) {
                    val t = s / 8f
                    add(Dot(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
                }
            }
            add(hexVerts.first())
        }
        val recHex = AiShapeRecognizer.recognize(hexPts)
        assertNotNull("Expected hexagon", recHex)
        assertEquals(AiShapeKind.HEXAGON, recHex!!.kind)
    }

    @Test
    fun aiShapeFallsBackToGeometricShapesAndIgnoresSmallHandwriting() {
        // 1. Clean circle -> geometric CIRCLE fallback
        val circle = List(48) { i ->
            val a = 2.0 * PI * i / 47.0
            Dot(150f + (60f * cos(a)).toFloat(), 150f + (60f * sin(a)).toFloat())
        }
        val recCircle = AiShapeRecognizer.recognize(circle)
        assertNotNull(recCircle)
        assertNull(recCircle!!.kind)
        assertEquals(SmartShapeKind.CIRCLE, recCircle.geometricKind)

        // 2. Clean triangle -> geometric TRIANGLE fallback
        val triangle = buildList {
            for (i in 0..10) add(Dot(100f + i * 8f, 20f + i * 12f))
            for (i in 1..10) add(Dot(180f - i * 16f, 140f))
            for (i in 1..10) add(Dot(20f + i * 8f, 140f - i * 12f))
        }
        val recTri = AiShapeRecognizer.recognize(triangle)
        assertNotNull(recTri)
        assertNull(recTri!!.kind)
        assertEquals(SmartShapeKind.TRIANGLE, recTri.geometricKind)

        // 3. Small handwriting letter -> ignored (null)
        val smallE = List(18) { i ->
            val a = 2.0 * PI * i / 17.0
            Dot(50f + (7f * cos(a)).toFloat(), 50f + (9f * sin(a)).toFloat())
        }
        assertNull(AiShapeRecognizer.recognize(smallE))
    }
}
