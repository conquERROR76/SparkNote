package com.bykyo.sparknote

import android.util.Base64
import java.io.File
import java.util.UUID
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.crypto.AEADBadTagException

internal data class DrivePreview(val account:DriveUser,val local:Int,val remote:Int,val fresh:Boolean)
internal class DriveSync(private val lib:Library) {
    private val prefs=lib.context.getSharedPreferences("drive5",0)
    private val gate=Mutex()
    var connected by mutableStateOf(prefs.contains("wrapped"))
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf(prefs.getString("status","").orEmpty())
        private set
    val accountLabel get()=prefs.getString("label","").orEmpty()
    val bound get()=prefs.contains("owner")
    private fun verify(user:DriveUser) {
        if(lib.cloud.connected) throw DriveStop("Önce SparkNote sunucusundan çıkış yap. İki hizmet aynı anda eşitlenmez.")
        if(bound && prefs.getString("owner",null)!=user.id) throw DriveStop("Farklı Google hesabı. Bu kütüphanenin bağlı olduğu hesabı seç.")
    }
    suspend fun preview(api:AppFiles)=withContext(Dispatchers.IO) {
        val user=api.account()
        verify(user)
        val files=api.list()
        val count=files.keys.filter {it.startsWith("sn5.r.")}.map {it.split('.').getOrNull(2)}.distinct().size
        DrivePreview(user,withContext(lib.io){lib.store.summaries().size},count,files.isEmpty()&&!bound)
    }
    fun disconnect() {
        if(busy) return
        prefs.edit().remove("wrapped").remove("status").apply()
        connected=false
        status=""
    }
    fun report(e:Throwable) {
        status=when(e) {
            is DriveStop -> e.reason
            is DriveFailure -> when(e.code) {
                401 -> "Oturum yenilenmeli. Google iznini tekrar onayla."
                403 -> "Drive erişimini, kotanı ve API ayarını kontrol et."
                429 -> "Drive istek sınırı. Daha sonra tekrar denenecek."
                else -> "Drive bağlantısı kesildi (${e.code}). Yeniden dene."
            }
            is com.google.android.gms.common.api.ApiException -> "Google yetkilendirme hatası (${e.statusCode}). OAuth kaydını ve Play Hizmetleri’ni kontrol et."
            is AEADBadTagException -> "Veri doğrulanamadı. Bozuk sürüm açılmadı."
            else -> "Eşitleme tamamlanamadı. Bağlantını ve boş alanı kontrol et."
        }
    }
    suspend fun sync(api:AppFiles,preview:DrivePreview?=null,password:String?=null)=gate.withLock {
        busy=true
        try {
            withContext(Dispatchers.IO) {
                val user=api.account()
                verify(user)
                if(preview!=null && preview.account.id!=user.id) throw DriveStop("Hesap değişti. Yeniden bağlan.")
                val key=if(password!=null && preview!=null) Portable.key(password,"SparkNote/Drive5/${user.id}".toByteArray())
                    else Base64.decode(Vault.decode(requireNotNull(prefs.getString("wrapped",null))),Base64.NO_WRAP)
                val files=api.list().toMutableMap()
                val job=currentCoroutineContext()
                val records=DriveRecords(api,key,files){job.ensureActive()}
                records.unlock(preview?.fresh==true && !bound)
                if(preview!=null) {
                    check(prefs.edit().putString("owner",user.id).putString("label",user.label)
                        .putString("wrapped",Vault.encode(Base64.encodeToString(key,Base64.NO_WRAP))).commit())
                    connected=true
                }
                merge(records)
            }
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) {report(e);throw e}
        finally {busy=false}
    }

    // Downloads remain in app cache until the manifest and every chunk have authenticated.
    private fun install(incoming:Portable.Imported,n:Note,hash:String,branch:Boolean) {
        val dir=lib.context.filesDir
        val cache=lib.context.cacheDir
        val backups=mutableListOf<Pair<File,File>>()
        val media=mutableListOf<Pair<File,File>>()
        try {
            lib.store.importDrive(n,hash,branch) {
                for(name in n.images+n.audio) {
                    val src=File(cache,name)
                    val target=File(dir,name)
                    check(!target.exists() && src.renameTo(target))
                    media.add(target to src)
                }
                for(ext in listOf("pdf","meta")) {
                    val file=File(dir,"pdf_notebooks/${n.id}.$ext")
                    if(file.exists()) {
                        val saved=File(cache,UUID.randomUUID().toString())
                        check(file.renameTo(saved))
                        backups.add(saved to file)
                    }
                }
                PdfPageRenderer.evictNote(n.id)
                incoming.attach(dir,n.id)
            }
        } catch(e:Throwable) {
            for((src,dst) in backups+media) src.renameTo(dst)
            throw e
        }
    }

    private suspend fun merge(records:DriveRecords) {
        val db=lib.store
        val dir=lib.context.filesDir
        val versions=withContext(lib.io) {db.driveVersions().toMutableMap()}
        val local=withContext(lib.io) {db.summaries().associateBy {it.id}}
        val previous=records.revisions()
        val known=previous.map {it.hash}.toHashSet()
        if(versions.values.any {it.first!="0" && it.first !in known})
            throw DriveStop("Bilinen bir Drive sürümü eksik. Yerel kayıtların üzerine yazılmadı.")
        previous.groupBy {it.id}.values.forEach {resolveDriveTree(it)}
        var sent=0
        var received=0
        var copies=0
        var changed=false
        var skipped=0
        val failed=mutableSetOf<Long>()
        try {
            for((id,summary) in local) {
                currentCoroutineContext().ensureActive()
                val base=versions[id]
                if(base?.second==summary.modified) continue
                val note=withContext(lib.io){db.full(id)}?:continue
                val rev=try {
                    records.publish(id,base?.first?:"0") {Portable.writeNote(it,note,dir)}
                } catch(e:java.io.FileNotFoundException) {failed.add(id);skipped++;continue}
                  catch(e:IllegalArgumentException) {failed.add(id);skipped++;continue}
                withContext(lib.io) {db.markDrive(id,rev.hash,note.modified)}
                versions[id]=rev.hash to note.modified
                sent++
            }
            val itemsById=records.revisions().groupBy {it.id}
            for((id,items) in itemsById) {
                currentCoroutineContext().ensureActive()
                if(id in failed || id !in local && id in versions) continue
                val plan=resolveDriveTree(items)
                suspend fun load(rev:DriveRevision)=records.download(rev) {
                    Portable.readNote(it,lib.context.cacheDir).also {imported->require(imported.note.id==id)}
                }
                for(other in plan.conflicts) {
                    if(withContext(lib.io){db.seenBranch(other.hash)}) continue
                    val branchId=java.nio.ByteBuffer.wrap(java.util.Base64.getUrlDecoder().decode(other.hash)).long.and(Long.MAX_VALUE)
                    if(branchId in local || branchId in versions || itemsById.containsKey(branchId)) continue
                    val incoming=load(other)
                    val n=incoming.note
                    val copy=n.copy(id=branchId,trash=0,
                        title=if(n.source==PRIVATE) "" else n.title+" (çakışma kopyası)")
                    withContext(NonCancellable+lib.io) {
                        install(incoming,copy,other.hash,true)
                        changed=true
                    }
                    copies++
                }
                val head=plan.head
                if(head.hash==versions[id]?.first) continue
                val incoming=load(head)
                currentCoroutineContext().ensureActive()
                withContext(NonCancellable+lib.io) {
                    val current=db.full(id)
                    if(current?.modified!=versions[id]?.second) {skipped++;return@withContext}
                    install(incoming,incoming.note,head.hash,false)
                    received++
                    changed=true
                }
            }
        } finally {if(changed) withContext(NonCancellable){lib.refreshLibrary()}}
        val time=LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM HH:mm"))
        status="$time · $sent gönderildi · $received alındı"+(if(copies>0) " · $copies çakışma kopyası" else "")+
            (if(skipped>0) " · $skipped kayıt bekliyor, ekleri kontrol et" else "")
        prefs.edit().putString("status",status).apply()
    }
}
