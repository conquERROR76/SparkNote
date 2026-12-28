package com.bykyo.sparknote

import java.io.*
import kotlinx.coroutines.*

internal suspend fun Library.backup(output:OutputStream,password:String):Int=withContext(Dispatchers.IO) {
    val salt=Portable.salt()
    val key=Portable.key(password,salt)
    val dest=DataOutputStream(output.buffered())
    dest.writeUTF("SparkNote-1")
    dest.write(salt)
    val ids=withContext(io) { store.summaries().map { it.id } }
    Portable.pack(dest,key,"backup") { data ->
        data.writeInt(ids.size)
        for(id in ids) Portable.writeNote(data,requireNotNull(store.full(id)),context.filesDir)
    }
    ids.size
}

internal suspend fun Library.restoreBackup(input:InputStream,password:String):Int {
    val result=withContext(Dispatchers.IO) {
        val src=DataInputStream(input.buffered())
        require(src.readUTF()=="SparkNote-1")
        val key=Portable.key(password,ByteArray(16).also(src::readFully))
        withContext(io) {
            val existing=store.summaries().map {it.id}.toSet()
            val ids=mutableMapOf<Long,Long>()
            val seen=mutableSetOf<Long>()
            fun mapId(old:Long)=if(old==0L) 0L else ids.getOrPut(old) { if(old in existing) Note().id else old }
            val files=mutableListOf<()->Unit>()
            store.restoreAtomic { save ->
                Portable.unpack(src,key,"backup") { data ->
                    repeat(data.readInt().also {require(it in 0..500000)}) {
                        val imported=Portable.readNote(data,context.filesDir)
                        val n=imported.note
                        files.add {imported.attach(context.filesDir,mapId(n.id))}
                        require(seen.add(n.id))
                        save(n.copy(id=mapId(n.id),parent=mapId(n.parent),trash=mapId(n.trash)))
                    }
                }
                files.forEach {it()}
            }
            seen.size
        }
    }
    refreshLibrary()
    return result
}

