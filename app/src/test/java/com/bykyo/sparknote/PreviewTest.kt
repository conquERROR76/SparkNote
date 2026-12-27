package com.bykyo.sparknote

import org.junit.Test
import org.junit.Assert.*
import java.io.*

class PreviewTest {
    @Test fun hiddenLinksStayPrivate() {
        val n=Note(title="İşler")
        val title=NoteLinks.extractLinkTitles("Bugün [[İşler]]").single()
        assertNull(NoteLinks.resolveLink(title,listOf(n),setOf(n.id),false))
        assertEquals(n,NoteLinks.resolveLink("işler",listOf(n),emptySet(),false))
    }
    @Test fun study() {
        val cards=FlashcardEngine.extract("Coğrafya","Soru: Türkiye'nin başkenti?\nCevap: Ankara",false)
        assertTrue(cards.any {it.back=="Ankara"})
        val t=TemplateGallery.all(false).first {it.name.contains("Cornell")}
        val n=Note(body="Korunacak metin")
        assertTrue(TemplateGallery.applyTemplate(n,t,TemplateApplyMode.APPEND).body.contains(n.body))
    }
    @Test fun language() {
        val text="Herşey çok güzel. Bugün ders çalışıyorum. Ders çalışmak bana iyi geliyor."
        assertTrue(OfflineAi.summarize("",text,SummaryStyle.SHORT,false).text.isNotBlank())
        assertTrue(OfflineAi.applyCorrections(text,OfflineAi.checkSpelling(text,false)).startsWith("Her şey"))
    }
    @Test fun shapeAndSearch() {
        val line=(0..50).map {Dot(it.toFloat(),it%2*.1f)}
        assertEquals(SmartShapeKind.LINE,SmartShapeRecognizer.recognize(line)?.kind)
        assertTrue(HandwritingMatcher.matchesFullText("Matematik ve geometri","matematik"))
    }
    @Test fun authenticatedStream() {
        val key=ByteArray(32){it.toByte()}
        val data=ByteArray(151211){it.toByte()}
        val stream=ByteArrayOutputStream()
        Portable.pack(stream,key,"record"){it.write(data)}
        val raw=stream.toByteArray()
        fun read(bytes:ByteArray,domain:String="record")=Portable.unpack(bytes.inputStream(),key,domain){it.readBytes()}
        assertArrayEquals(data,read(raw))
        assertTrue(runCatching{read(raw,"other")}.isFailure)
        assertTrue(runCatching{read(raw.copyOf(raw.size-32))}.isFailure)
        raw[70000]=0
        raw[70001]=(raw[70001].toInt() xor 1).toByte()
        assertTrue(runCatching{read(raw)}.isFailure)
    }
}
