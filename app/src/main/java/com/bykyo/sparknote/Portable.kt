package com.bykyo.sparknote

import java.io.*
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.*
import javax.crypto.spec.*

internal const val PRIVATE="spark.private.v1"
internal object Portable {
    private val rng=SecureRandom()
    fun salt()=ByteArray(16).also(rng::nextBytes)
    fun key(password:String,salt:ByteArray):ByteArray {
        require(password.length>=10)
        val spec=PBEKeySpec(password.toCharArray(),salt,600000,256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
    fun crypt(key:ByteArray,bytes:ByteArray,aad:String,encrypt:Boolean):ByteArray {
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        val iv=if(encrypt) ByteArray(12).also(rng::nextBytes) else bytes.copyOfRange(0,12)
        c.init(if(encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv))
        c.updateAAD(aad.toByteArray())
        return if(encrypt) iv+c.doFinal(bytes) else c.doFinal(bytes,12,bytes.size-12)
    }

    // Independently authenticated, ordered blocks and a mandatory authenticated end marker.
    fun pack(out:OutputStream,key:ByteArray,domain:String,write:(DataOutputStream)->Unit) {
        val sink=DataOutputStream(out)
        val nonce=UUID.randomUUID().toString()
        sink.writeUTF(nonce)
        val stream=object:OutputStream() {
            var index=0L
            override fun write(b:Int)=write(byteArrayOf(b.toByte()))
            override fun write(bytes:ByteArray,off:Int,len:Int) {
                var pos=off
                do {
                    val end=minOf(pos+65536,off+len)
                    val block=crypt(key,bytes.copyOfRange(pos,end),"$domain/$nonce/${index++}",true)
                    sink.writeInt(block.size)
                    sink.write(block)
                    pos=end
                } while(pos<off+len)
            }
        }
        val data=DataOutputStream(BufferedOutputStream(stream,65536))
        write(data)
        data.flush()
        stream.write(byteArrayOf())
        sink.flush()
    }
    fun <T> unpack(input:InputStream,key:ByteArray,domain:String,read:(DataInputStream)->T):T {
        val src=DataInputStream(input)
        val nonce=src.readUTF()
        require(nonce.length==36)
        val stream=object:InputStream() {
            var index=0L
            var block=ByteArrayInputStream(byteArrayOf())
            var done=false
            override fun read():Int=if(ensure()) block.read() else -1
            override fun read(b:ByteArray,off:Int,len:Int):Int=if(len==0) 0 else if(ensure()) block.read(b,off,len) else -1
            fun ensure():Boolean {
                if(done) return false
                if(block.available()==0) {
                    val raw=ByteArray(src.readInt().also { require(it in 28..65564) })
                    src.readFully(raw)
                    val plain=crypt(key,raw,"$domain/$nonce/${index++}",false)
                    if(plain.isEmpty()) { done=true;return false }
                    block=ByteArrayInputStream(plain)
                }
                return true
            }
        }
        val data=DataInputStream(BufferedInputStream(stream))
        val result=read(data)
        require(data.read()==-1 && src.read()==-1)
        return result
    }
    private fun DataOutputStream.blob(b:ByteArray) {writeInt(b.size);write(b)}
    private fun DataInputStream.count(max:Int)=readInt().also {require(it in 0..max)}
    private fun DataInputStream.blob(limit:Int=1024*1024)=ByteArray(count(limit)).also {readFully(it)}
    fun writeNote(dst:DataOutputStream,n:Note,dir:File)=with(dst) {
        writeLong(n.id);writeUTF(n.kind.name);writeLong(n.parent);writeBoolean(n.inbox)
        writeLong(n.trash);writeLong(n.modified)
        for(s in listOf(n.title,n.body,n.source)) blob(s.toByteArray())
        writeBoolean(n.sheet.light);writeInt(n.sheet.pattern);writeFloat(n.sheet.pageWidth)
        writeInt(n.sheet.lines.size)
        n.sheet.lines.forEach {writeLong(it.uid);blob(it.encode())}
        val pdf=File(dir,"pdf_notebooks/${n.id}.pdf")
        val meta=File(dir,"pdf_notebooks/${n.id}.meta")
        val attached=pdf.isFile && pdf.length()>0
        val metadata=if(attached&&meta.isFile) meta.readBytes().let {raw->runCatching {Vault.open(raw)}.getOrDefault(raw)} else byteArrayOf()
        blob(metadata)
        for(media in listOf(n.images,n.audio,if(attached) listOf("pdf_notebooks/${n.id}.pdf") else emptyList())) {
            writeInt(media.size)
            for(name in media) {
                val f=File(dir,name)
                require((f==pdf || f.canonicalFile.parentFile==dir.canonicalFile) && f.isFile)
                writeUTF(f.extension);val size=f.length();writeLong(size);flush()
                check(f.inputStream().use {it.copyTo(this)}==size);flush()
            }
        }
    }
    fun readNote(src:DataInputStream,dir:File):Imported=with(src) {
        val id=readLong().also { require(it>0) }
        val kind=Kind.valueOf(readUTF());val parent=readLong();val inbox=readBoolean()
        val trash=readLong();val modified=readLong()
        val title=blob().decodeToString();val body=blob().decodeToString();val source=blob().decodeToString()
        val sheet=Sheet(readBoolean(),readInt(),readFloat(),List(count(250000)) {
            val uid=readLong();Stroke.decode(uid,blob())
        })
        val buffer=ByteArray(65536)
        fun media()=List(count(4096)) {
            val ext=readUTF().also {require(it.matches(Regex("[a-zA-Z0-9]{1,12}")))}
            val name="${UUID.randomUUID()}.$ext"
            var size=readLong().also {require(it>=0)}
            File(dir,name).outputStream().use { out ->
                while(size>0) {
                    val len=minOf(size,buffer.size.toLong()).toInt()
                    readFully(buffer,0,len);out.write(buffer,0,len);size-=len
                }
            }
            name
        }
        val meta=blob()
        val note=Note(id,kind,parent,title,body,inbox,trash,source,media(),modified,sheet,media())
        val pdfs=media()
        require(pdfs.size<=1)
        Imported(note,pdfs.singleOrNull()?.let {File(dir,it)},meta)
    }

    class Imported(val note:Note,private val pdf:File?,private val meta:ByteArray) {
        fun attach(dir:File,id:Long) {
            val folder=File(dir,"pdf_notebooks")
            val target=File(folder,"$id.pdf")
            val info=File(folder,"$id.meta")
            if(pdf==null && !target.exists()) return
            PdfPageRenderer.evictNote(id)
            folder.mkdirs()
            if(pdf!=null) {
                check(pdf.renameTo(target))
                info.writeBytes(if(meta.isEmpty()) meta else Vault.seal(meta))
            } else {
                check(target.renameTo(File(folder,"${UUID.randomUUID()}.detached")))
            }
        }
    }
}


internal fun Note.independentCopy(dir:File):Note {
    fun duplicate(name:String):String {
        val next=UUID.randomUUID().toString()+"."+File(name).extension
        File(dir,name).copyTo(File(dir,next))
        return next
    }
    val copy=copy(images=images.map(::duplicate),audio=audio.map(::duplicate),id=Note().id,modified=System.currentTimeMillis())
    for(ext in listOf("meta","pdf")) {
        val file=File(dir,"pdf_notebooks/$id.$ext")
        if(file.exists()) file.copyTo(File(dir,"pdf_notebooks/${copy.id}.$ext"))
    }
    return copy
}
