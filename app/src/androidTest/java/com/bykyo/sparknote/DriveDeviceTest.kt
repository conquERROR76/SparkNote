package com.bykyo.sparknote

import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class DriveDeviceTest {
    private val password="test-password-only"
    private class Space:AppFiles {
        val records=mutableMapOf<String,ByteArray>()
        var user=DriveUser("one","test")
        override fun account()=user
        override fun list()=records.keys.associateWith {it}
        override fun read(id:String)=records.getValue(id)
        override fun create(name:String,data:ByteArray):String {
            check(name.startsWith("sn5.") && name !in records)
            records[name]=data
            return name
        }
    }
    private fun device():Library {
        val prefix=UUID.randomUUID().toString()
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        return Library(object:ContextWrapper(base) {
            override fun getSharedPreferences(name:String,mode:Int)=base.getSharedPreferences(prefix+name,mode)
            override fun getDatabasePath(name:String)=base.getDatabasePath(prefix+name)
            override fun getFilesDir()=File(base.filesDir,prefix).apply {mkdirs()}
            override fun openOrCreateDatabase(name:String,mode:Int,factory:SQLiteDatabase.CursorFactory?,errorHandler:DatabaseErrorHandler?)=
                base.openOrCreateDatabase(prefix+name,mode,factory,errorHandler)
        })
    }
    private suspend fun Library.connect(space:Space,pass:String=password) {
        drive.sync(space,drive.preview(space),pass)
    }
    private fun Library.put(n:Note)=store.applyChanges(listOf(n),false,true)

    @Test fun mergeAndConflict()=runBlocking {
        val a=device();val b=device();val space=Space()
        val note=Note(title="Private title",body="From A",images=listOf("test.jpg"),
            sheet=Sheet(true,1,300f,listOf(Stroke(listOf(Dot(2f,3f)),0,1f))))
        val bytes=ByteArray(1100000){it.toByte()}
        File(a.context.filesDir,"test.jpg").writeBytes(bytes)
        val other=Note(title="Private title",body="From B")
        a.put(note);b.put(other)
        assertNull(b.full(note.id))
        assertNull(a.full(other.id))
        val preview=a.drive.preview(space)
        assertTrue(space.records.isEmpty())
        a.drive.sync(space,preview,password)
        val count=space.records.size
        assertTrue(runCatching {b.connect(space,"wrong-password")}.isFailure)
        assertEquals(count,space.records.size)
        assertEquals("From B",b.full(other.id)?.body)
        b.connect(space)
        a.drive.sync(space)
        assertEquals("From B",a.full(other.id)?.body)
        val remote=b.full(note.id)!!
        assertEquals("From A",remote.body)
        assertEquals(1,remote.sheet.lines.size)
        assertArrayEquals(bytes,File(b.context.filesDir,remote.images.single()).readBytes())
        val size=space.records.size
        a.drive.sync(space);b.drive.sync(space)
        assertEquals(size,space.records.size)
        a.put(note.copy(body="Edit A",modified=note.modified+1))
        b.put(remote.copy(body="Edit B",modified=note.modified+1))
        a.drive.sync(space);b.drive.sync(space);a.drive.sync(space)
        for(device in listOf(a,b)) {
            assertEquals(setOf("Edit A","Edit B","From B"),device.store.summaries().map {it.body}.toSet())
            device.drive.sync(space)
            assertEquals(3,device.store.summaries().size)
        }
        assertEquals(size+4,space.records.size)
        assertFalse(space.records.keys.any {it.contains("Private title")})
        val branch=a.store.summaries().single {it.title.endsWith("(çakışma kopyası)")}
        val edit=a.full(branch.id)!!.copy(body="Branch edited")
        a.put(edit)
        a.drive.sync(space)
        b.drive.sync(space)
        assertEquals("Branch edited",b.full(branch.id)?.body)
        assertEquals(3,b.store.summaries().size)
        val current=b.full(other.id)!!
        val original=a.full(other.id)!!
        b.put(current.copy(body="Updated on B",modified=current.modified+100))
        b.drive.sync(space)
        val damaged=space.records.entries.last {it.key.startsWith("sn5.b.")}.value
        damaged[15]=(damaged[15].toInt() xor 1).toByte()
        assertTrue(runCatching {a.drive.sync(space)}.isFailure)
        assertEquals(original.body,a.full(other.id)?.body)
        damaged[15]=(damaged[15].toInt() xor 1).toByte()
        a.drive.sync(space)
        assertEquals("Updated on B",a.full(other.id)?.body)
        space.user=DriveUser("two","test")
        assertTrue(runCatching {a.drive.sync(space)}.isFailure)
        assertEquals(3,a.store.summaries().size)
        a.drive.disconnect()
        assertFalse(a.drive.connected)
        assertEquals(3,a.store.summaries().size)
    }
}
