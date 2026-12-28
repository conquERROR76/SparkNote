package com.bykyo.sparknote

import java.io.*
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal class DriveStop(val reason:String):IOException(reason)
internal data class DriveRevision(val id:Long,val parent:String,val hash:String,val name:String)
internal data class DrivePlan(val head:DriveRevision,val conflicts:List<DriveRevision>)

// Never select by the wall clock. The same immutable tree yields the same branch on all devices.
internal fun resolveDriveTree(items:List<DriveRevision>):DrivePlan {
    val known=items.associateBy {it.hash}
    val children=items.groupBy {it.parent}
    if(known.size!=items.size || items.any {it.parent!="0" && it.parent !in known})
        throw DriveStop(tx("Eksik Drive geçmişi. Yerel notlar korunuyor.","Drive history is incomplete. Local notes are kept."))
    val pending=ArrayDeque<String>()
    pending.add("0")
    var visited=0
    val leaves=mutableListOf<DriveRevision>()
    while(pending.isNotEmpty()) {
        val parent=pending.removeLast()
        val next=children[parent]
        if(next==null) leaves.add(known.getValue(parent))
        else for(child in next.sortedByDescending {it.hash}) {
            pending.add(child.hash)
            visited++
        }
    }
    if(visited!=items.size) throw DriveStop(tx("Geçersiz sürüm zinciri.","Invalid version chain."))
    return DrivePlan(leaves.first(),leaves.drop(1))
}

internal class DriveRecords(private val api:AppFiles,root:ByteArray,private val files:MutableMap<String,String>,
    private val checkActive:()->Unit={}) {
    private val encryption=mac(root,"encryption".toByteArray())
    private val naming=mac(root,"naming".toByteArray())
    private fun mac(key:ByteArray,data:ByteArray)=Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key,"HmacSHA256"));doFinal(data)
    }
    private fun tag(data:ByteArray)=java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(mac(naming,data))
    private val marker="sn5.key."+tag("spark-drive-5".toByteArray())
    private fun put(name:String,data:ByteArray) {
        checkActive()
        if(name !in files) files[name]=api.create(name,Portable.crypt(encryption,data,name,true))
    }
    private fun get(name:String):ByteArray {
        checkActive()
        val id=files[name]?:throw DriveStop(tx("Eksik Drive parçası. Yerel kayıt değiştirilmedi.","A Drive part is missing. The local record was not changed."))
        return Portable.crypt(encryption,api.read(id),name,false)
    }
    fun unlock(allowNew:Boolean) {
        if(files.isEmpty() && allowNew) {
            put(marker,byteArrayOf(5))
            files.putAll(api.list())
        }
        if(files.keys.filter {it.startsWith("sn5.key.")}!=listOf(marker))
            throw DriveStop(tx("Drive parolası eşleşmedi veya kasa eksik. Hiçbir not silinmedi.","The Drive password did not match or the vault is incomplete. No notes were deleted."))
        require(get(marker).contentEquals(byteArrayOf(5)))
    }
    fun revisions():List<DriveRevision> = files.keys.filter {it.startsWith("sn5.r.")}.map {name->
        val p=name.split('.')
        require(p.size==6 && p[5]==tag(name.substringBeforeLast('.').toByteArray()))
        DriveRevision(p[2].toLong().also {require(it>0)},p[3],p[4],name)
    }

    // A commit is visible only after all its encrypted blocks have been stored.
    fun publish(id:Long,parent:String,write:(DataOutputStream)->Unit):DriveRevision {
        val blocks=ArrayList<String>()
        val chunks=object:OutputStream() {
            val buffer=ByteArray(1024*1024)
            var size=0
            override fun write(b:Int) {buffer[size++]=b.toByte();if(size==buffer.size)flush()}
            override fun write(bytes:ByteArray,off:Int,len:Int) {
                var sent=0
                while(sent<len) {
                    val count=minOf(buffer.size-size,len-sent)
                    bytes.copyInto(buffer,size,off+sent,off+sent+count)
                    size+=count;sent+=count
                    if(size==buffer.size) flush()
                }
            }
            override fun flush() {
                if(size==0) return
                require(blocks.size<8192)
                val bytes=buffer.copyOf(size)
                val name="sn5.b."+tag(bytes)
                put(name,bytes)
                blocks.add(name)
                size=0
            }
        }
        DataOutputStream(chunks).use(write)
        val manifest=blocks.joinToString("\n").toByteArray()
        val hash=tag("$id.$parent.".toByteArray()+manifest)
        val prefix="sn5.r.$id.$parent.$hash"
        val name=prefix+"."+tag(prefix.toByteArray())
        put(name,manifest)
        return DriveRevision(id,parent,hash,name)
    }
    fun <T> download(rev:DriveRevision,read:(DataInputStream)->T):T {
        val manifest=get(rev.name)
        require(tag("${rev.id}.${rev.parent}.".toByteArray()+manifest)==rev.hash)
        val list=manifest.decodeToString().split('\n')
        require(list.size in 1..8192 && list.all {it.startsWith("sn5.b.") && it in files})
        val stream=object:InputStream() {
            var index=0
            var source=ByteArrayInputStream(byteArrayOf())
            fun ready():Boolean {
                if(source.available()==0) {
                    if(index==list.size) return false
                    val name=list[index++]
                    val bytes=get(name)
                    require(bytes.isNotEmpty() && "sn5.b."+tag(bytes)==name)
                    source=ByteArrayInputStream(bytes)
                }
                return true
            }
            override fun read():Int=if(ready()) source.read() else -1
            override fun read(b:ByteArray,off:Int,len:Int):Int=if(len==0) 0 else if(ready()) source.read(b,off,len) else -1
        }
        return DataInputStream(BufferedInputStream(stream)).use {input->
            val result=read(input)
            require(input.read()==-1)
            result
        }
    }
}
