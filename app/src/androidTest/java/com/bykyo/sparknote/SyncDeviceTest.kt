package com.bykyo.sparknote

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.Assume.assumeTrue
import java.io.*
import java.util.UUID

class SyncDeviceTest {
    private val ctx=InstrumentationRegistry.getInstrumentation().targetContext
    private val db=Library.get(ctx)
    private val fixture=InstrumentationRegistry.getArguments().getString("fixture")
    private val pass="instrumentation-only"
    private val endpoint="http://127.0.0.1:8791"
    private fun example():Note {
        val media=UUID.randomUUID().toString()+".jpg"
        File(ctx.filesDir,media).writeBytes(ByteArray(198001){it.toByte()})
        val result=Note(title="Eşitleme $fixture",body="Örnek öğe 📝",images=listOf(media),sheet=Sheet(true,1,405f,
            listOf(Stroke(listOf(Dot(-12f,36f),Dot(5f,7f)),1,3f))))
        val doc=android.graphics.pdf.PdfDocument()
        try {
            for(page in 1..2) doc.finishPage(doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(400,640,page).create()))
            PdfNotebookStore.pdfFile(ctx,result.id).outputStream().use { doc.writeTo(it) }
        } finally {doc.close()}
        return result
    }
    @Test fun backupRoundTrip()=runBlocking {
        val n=example()
        db.store.applyChanges(listOf(n),false,true)
        val out=ByteArrayOutputStream()
        val count=db.backup(out,pass)
        val bytes=out.toByteArray()
        assertFalse(bytes.decodeToString().contains(n.body))
        assertTrue(runCatching {db.restoreBackup(bytes.inputStream(),"incorrect-password")}.isFailure)
        assertTrue(runCatching {db.restoreBackup(bytes.copyOf(bytes.size-1).inputStream(),pass)}.isFailure)
        assertEquals(count,db.store.summaries().size)
        assertEquals(count,db.restoreBackup(bytes.inputStream(),pass))
        val restored=db.store.summaries().first {it.title==n.title && it.id!=n.id && it.modified==n.modified}
        assertEquals(2,PdfNotebookStore.load(ctx,restored.id)?.pageCount)
        assertEquals(n.sheet.lines.single().points,db.store.full(restored.id)!!.sheet.lines.single().points)
        assertArrayEquals(File(ctx.filesDir,n.images.single()).readBytes(),File(ctx.filesDir,restored.images.single()).readBytes())
    }
    @Test fun send()=runBlocking {
        assumeTrue(fixture!=null)
        db.cloud.signIn(endpoint,db.cloud.owner?:fixture!!,pass,db.cloud.owner==null)
        db.store.applyChanges(listOf(example()),false,true)
        db.cloud.sync()
    }
    @Test fun receive()=runBlocking {
        assumeTrue(fixture!=null)
        db.cloud.signIn(endpoint,db.cloud.owner?:fixture!!,pass,false)
        db.cloud.sync()
        val n=db.store.summaries().single {it.title=="Eşitleme $fixture"}
        val note=db.store.full(n.id)!!
        assertEquals("Örnek öğe 📝",note.body)
        assertEquals(-12f,note.sheet.lines.single().points.first().x)
        assertEquals(2,PdfNotebookStore.load(ctx,n.id)?.pageCount)
        assertEquals(198001L,File(ctx.filesDir,note.images.single()).length())
        db.store.applyChanges(listOf(note.copy(body="İkinci cihaz",modified=note.modified+1)),false,true)
        db.cloud.sync()
    }
    @Test fun verifyReturn()=runBlocking {
        assumeTrue(fixture!=null)
        val local=db.store.summaries().single {it.title=="Eşitleme $fixture"}
        val full=db.store.full(local.id)!!
        db.store.applyChanges(listOf(full.copy(body="Çevrimdışı",modified=full.modified+5)),false,true)
        db.cloud.sync()
        assertTrue(db.store.summaries().any {it.title.startsWith("Eşitleme $fixture (") && it.body=="Çevrimdışı"})
        assertTrue(db.store.summaries().any {it.title=="Eşitleme $fixture" && it.body=="İkinci cihaz"})
        assertTrue(db.cloud.logout())
        assertFalse(db.cloud.connected)
    }
}
