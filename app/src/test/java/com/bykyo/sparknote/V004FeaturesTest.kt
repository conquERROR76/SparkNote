package com.bykyo.sparknote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class V004FeaturesTest {
    @Test fun noteLinksParsingAndAutocomplete() {
        val body = "İlgili notlar: [[Proje Özeti]] ve [[Toplantı Notları]] ayrıca [[Proje Özeti]]."
        assertEquals(listOf("Proje Özeti", "Toplantı Notları"), NoteLinks.extractLinkTitles(body))
        assertNull(NoteLinks.activeLinkQuery(body))
        assertEquals("Toplan", NoteLinks.activeLinkQuery("Devam [[Toplan"))
        assertEquals("Devam [[Toplantı]] ", NoteLinks.applyAutocomplete("Devam [[Toplan", "Toplantı"))

        val notes = listOf(
            Note(id = 1, title = "Toplantı Notları", body = "Gündem"),
            Note(id = 2, title = "Gizli Not", body = "X"),
            Note(id = 3, title = "Çöp Not", trash = 3L)
        )
        assertEquals(1L, NoteLinks.resolveLink("toplantı notları", notes, hidden = setOf(2L), en = false)?.id)
        assertNull(NoteLinks.resolveLink("Gizli Not", notes, hidden = setOf(2L), en = false))
        assertNull(NoteLinks.resolveLink("Çöp Not", notes, hidden = emptySet(), en = false))
    }

    @Test fun flashcardsExtractionFromMultipleFormats() {
        val body = """
            # Fotosentez
            Bitkilerin ışık enerjisiyle besin üretme sürecidir.
            ▸ Klorofil | Bitkilere yeşil rengi veren ve ışığı soğuran pigment
            Soru: ATP nedir?
            Cevap: Hücrenin temel enerji taşıyıcı molekülüdür.
            Mitoz: Vücut hücrelerinde görülen bölünme türüdür.
        """.trimIndent()
        val cards = FlashcardEngine.extract("Biyoloji", body, en = false)
        assertTrue(cards.size >= 4)
        assertTrue(cards.any { it.front == "Klorofil" && it.kind == FlashcardKind.TOGGLE })
        assertTrue(cards.any { it.front == "ATP nedir?" && it.kind == FlashcardKind.QA })
        assertTrue(cards.any { it.front == "Mitoz" && it.kind == FlashcardKind.DEFINITION })
    }

    @Test fun templatesIncludeCoreV004Types() {
        val now = LocalDateTime.of(2026, 12, 27, 14, 30)
        val trTemplates = TemplateGallery.all(en = false, now = now)
        val ids = trTemplates.map { it.id }.toSet()
        assertTrue("agenda" in ids)
        assertTrue("timetable" in ids)
        assertTrue("meeting" in ids)
        assertTrue("cornell" in ids)

        val cornell = trTemplates.first { it.id == "cornell" }
        val applied = TemplateGallery.applyTemplate(Note(), cornell, TemplateApplyMode.REPLACE)
        assertTrue(applied.title.contains("Cornell"))
        assertTrue(applied.body.contains("#cornell"))
        assertEquals(1, applied.sheet.pattern)
    }

    @Test fun offlineAiSummarizeAndSpellCheck() {
        val text = """
            Bugün proje toplantısı yapıldı ve önemli kararlar alındı.
            Öncelikle yeni mobil arayüz tasarımı gelecek hafta tamamlanacak.
            Ayrıca çevrimdışı özetleme ve yazım denetimi modülü eklenecek.
            ☐ Tasarım incelemesini bitir
            Sonuç olarak v0.0.4 sürümü planlandığı gibi hazır olacak.
        """.trimIndent()
        val summary = OfflineAi.summarize("Proje Toplantısı", text, SummaryStyle.BULLETS, en = false)
        assertTrue(summary.wordCount > 20)
        assertTrue(summary.openTasks == 1)
        assertTrue(summary.text.contains("• "))

        val noisy = "Bu yalnış bir cümle ,herkez bunu görmeli. yeni cümle."
        val issues = OfflineAi.checkSpelling(noisy, en = false)
        assertNotNull(issues.firstOrNull { it.original == "yalnış" && it.suggestion == "yanlış" })
        assertNotNull(issues.firstOrNull { it.original == "herkez" && it.suggestion == "herkes" })
        val fixed = OfflineAi.applyCorrections(noisy, issues)
        assertTrue(fixed.contains("yanlış"))
        assertTrue(fixed.contains("herkes"))
    }
}
