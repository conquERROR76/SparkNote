package com.bykyo.sparknote

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class DriveRecordsTest {
    private val files=mutableMapOf<String,ByteArray>()
    private var interrupt=false
    private val api=object:AppFiles {
        override fun account()=DriveUser("test","demo")
        override fun list()=files.keys.associateWith {it}
        override fun read(id:String)=files.getValue(id)
        override fun create(name:String,data:ByteArray):String {
            if(interrupt && name.startsWith("sn5.r.")) throw IOException()
            check(name !in files)
            files[name]=data
            return name
        }
    }
    private fun records()=DriveRecords(api,ByteArray(32){it.toByte()},api.list().toMutableMap())
    @Test fun interruptedUpload() {
        val a=records()
        a.unlock(true)
        interrupt=true
        assertTrue(runCatching {a.publish(8,"0"){it.writeUTF("hello world")}}.isFailure)
        assertTrue(records().revisions().isEmpty())
        interrupt=false
        val b=records()
        val r=b.publish(8,"0"){it.writeUTF("hello world")}
        assertEquals(3,files.size)
        assertEquals("hello world",b.download(r){it.readUTF()})
        val bytes=files.entries.single {it.key.startsWith("sn5.b.")}.value
        bytes[14]=(bytes[14].toInt() xor 1).toByte()
        assertTrue(runCatching {b.download(r){it.readUTF()}}.isFailure)
    }
    @Test fun concurrentBranches() {
        val a=DriveRevision(1,"0","a","a")
        val b=DriveRevision(1,"a","b","b")
        val c=DriveRevision(1,"a","c","c")
        val d=DriveRevision(1,"c","d","d")
        assertEquals(DrivePlan(b,listOf(d)),resolveDriveTree(listOf(d,c,b,a)))
        assertEquals(DrivePlan(b,listOf(d)),resolveDriveTree(listOf(a,b,c,d)))
        assertTrue(runCatching {resolveDriveTree(listOf(d,a))}.isFailure)
    }
}
