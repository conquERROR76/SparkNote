package com.bykyo.sparknote

import androidx.test.platform.app.InstrumentationRegistry
import android.os.Bundle
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.Assume.assumeTrue

// Only for two dedicated emulators. Synthetic data, no activity or personal files.
class TransferTest {
    @Test fun transfer() {
        val args=InstrumentationRegistry.getArguments()
        val role=args.getString("role")
        assumeTrue(role=="source" || role=="target")
        val runner=InstrumentationRegistry.getInstrumentation()
        val context=runner.targetContext
        runBlocking(Dispatchers.Main) {
            val library=Library.get(context)
            val connection=PeerController(library)
            val body="Özgün metin 42"
            val title="SparkNote 2 AVD "+args.getString("run")
            suspend fun waitFor(predicate:()->Boolean) {
                withTimeout(45000) {
                    while(!predicate()) {
                        val state=connection.state
                        if(state is PeerState.Error) error(state.message)
                        if(state is PeerState.Cancelled) error(state.message)
                        delay(60)
                    }
                }
            }
            try {
                waitFor {library.ready}
                val original=Note(title=title,body=body,sheet=Sheet(true,2,340f,listOf(
                    Stroke(listOf(Dot(1f,1f),Dot(87f,66f)),0,1.5f))))
                if(role=="source") {
                    library.save(original)
                    connection.startSender(original,PeerPermission.EDIT_COPY,PeerTransport.WIFI_TLS)
                    waitFor {connection.state is PeerState.Listening}
                    val state=connection.state as PeerState.Listening
                    val qr=PeerPairingUri.parse(state.pairingUri!!)!!
                    runner.sendStatus(2,Bundle().apply {putString("pair","${qr.port},${qr.code},${qr.fingerprintHex}")})
                } else {
                    connection.startReceiverWifi("127.0.0.1",args.getString("port")!!.toInt(),args.getString("pin")!!,args.getString("fp")!!)
                }
                waitFor {connection.state is PeerState.AwaitingApproval}
                val challenge=connection.state as PeerState.AwaitingApproval
                assertEquals(PeerPermission.EDIT_COPY,challenge.offer.permission)
                assertEquals(title,challenge.offer.titlePreview)
                runner.sendStatus(2,Bundle().apply {putString("sas",challenge.sasCode)})
                connection.approve()
                waitFor {connection.state is PeerState.Completed}
                if(role=="target") {
                    val copy=library.notes.first {it.title==title && it.source.startsWith("Peer:")}
                    assertNotEquals(challenge.offer.sourceNoteId,copy.id)
                    val received=library.full(copy.id)!!
                    assertEquals(body,received.body)
                    assertEquals(original.sheet.lines[0].points,received.sheet.lines[0].points)
                    library.save(received.copy(body="Kopya 43"))
                    assertEquals("Kopya 43",library.full(copy.id)?.body)
                } else {
                    delay(1500)
                    assertEquals(body,library.full(original.id)?.body)
                }
            } finally {connection.reset()}
        }
    }
}