package com.bykyo.sparknote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class DeviceTest {
    private val ctx=InstrumentationRegistry.getInstrumentation().targetContext
    private val note=Note(title="İşaretler",body="çığ #ders [[Konu]]",sheet=Sheet(true,2,360f,
        listOf(Stroke(listOf(Dot(3f,10f),Dot(80f,55f)),1,3f))))

    @Test fun vaultAndStorage() {
        val bytes=note.body.toByteArray()
        val sealed=Vault.seal(bytes)
        assertArrayEquals(bytes,Vault.open(sealed))
        val db=NoteStore(ctx)
        db.applyChanges(listOf(note),false,true)
        val loaded=requireNotNull(db.full(note.id))
        assertEquals(note.body,loaded.body)
        assertEquals(note.sheet.lines.single().points,loaded.sheet.lines.single().points)
        val preview=db.summaries().single { it.id==note.id }
        assertTrue(preview.sheet.lines.isEmpty())
        db.applyChanges(listOf(preview.copy(trash=note.id)),false,false)
        assertEquals(note.body,db.full(note.id)?.body)
        db.close()
    }

    @Test fun longTextSurvivesMove() {
        val store=NoteStore(ctx)
        val n=note.copy(body="ğüşİçö".repeat(24000)+"zebra")
        store.applyChanges(listOf(n),false,true)
        val summary=store.summaries().first {it.id==n.id}
        assertEquals(160,summary.body.length)
        store.applyChanges(listOf(summary.copy(inbox=true)),false,false)
        assertEquals(n.body,store.full(n.id)?.body)
        assertTrue(store.matches("ZEBRA",false).contains(n.id))
        store.close()
    }
    @Test fun allExports() {
        val options=ExportOptions(dpi=ExportDpi.STANDARD)
        assertTrue(buildMarkdown(ctx,note,options,false).contains("[[Konu]]"))
        assertTrue(buildHtml(ctx,note,options,false).contains("<svg"))
        val stream=ByteArrayOutputStream()
        writePdf(ctx,note,options,false,stream)
        assertEquals("%PDF",stream.toByteArray().copyOf(4).decodeToString())
        for(fmt in listOf(Bitmap.CompressFormat.PNG,Bitmap.CompressFormat.JPEG)) {
            stream.reset()
            writeNoteImage(ctx,note,options,false,fmt,88,stream)
            val img=BitmapFactory.decodeByteArray(stream.toByteArray(),0,stream.size())
            assertTrue(img.width>0 && img.height>0)
            img.recycle()
        }
        fun names()=ZipInputStream(stream.toByteArray().inputStream()).use { zip ->
            generateSequence {zip.nextEntry?.name}.toList()
        }
        stream.reset()
        writeDocx(ctx,note,options,false,stream)
        assertTrue("word/document.xml" in names())
        stream.reset()
        writeZipBundle(ctx,note,options,false,stream)
        assertTrue(names().any {it.endsWith(".md")})
    }

    @Test fun peerLoopback() = runBlocking {
        withContext(Dispatchers.Main) {
            val library=Library.get(ctx)
            val tx=PeerController(library)
            val rx=PeerController(library)
            suspend fun waitFor(predicate:()->Boolean) {
                withTimeout(22000L) {
                    while(!predicate()) {
                        check(tx.state !is PeerState.Error && rx.state !is PeerState.Error) {
                            "tx=${tx.state.javaClass.simpleName} ${(tx.state as? PeerState.Error)?.message} rx=${rx.state.javaClass.simpleName} ${(rx.state as? PeerState.Error)?.message}"
                        }
                        delay(80)
                    }
                }
            }
            try {
                waitFor {library.ready}
                tx.startSender(note,PeerPermission.EDIT_COPY,PeerTransport.WIFI_TLS)
                waitFor {tx.state is PeerState.Listening}
                val state=tx.state as PeerState.Listening
                val qr=requireNotNull(PeerPairingUri.parse(requireNotNull(state.pairingUri)))
                rx.startReceiverWifi("127.0.0.1",state.port,state.pairingCode,qr.fingerprintHex)
                waitFor {tx.state is PeerState.AwaitingApproval && rx.state is PeerState.AwaitingApproval}
                assertEquals((tx.state as PeerState.AwaitingApproval).sasCode,(rx.state as PeerState.AwaitingApproval).sasCode)
                tx.approve()
                rx.approve()
                waitFor {tx.state is PeerState.Completed && rx.state is PeerState.Completed}
                val copy=library.notes.first {it.source.startsWith("Peer:") && it.title==note.title}
                assertNotEquals(note.id,copy.id)
                assertEquals(note.body,copy.body)
                assertEquals(note.sheet.lines[0].points,library.full(copy.id)?.sheet?.lines?.single()?.points)
            } finally {tx.reset();rx.reset()}
        }
    }
}