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
        if(lib.cloud.connected) throw DriveStop(tx("Önce SparkNote sunucusundan çıkış yap. İki hizmet aynı anda eşitlenmez.","Sign out of the SparkNote server first. The two services cannot sync at the same time."))
        if(bound && prefs.getString("owner",null)!=user.id) throw DriveStop(tx("Farklı Google hesabı. Bu kütüphanenin bağlı olduğu hesabı seç.","Different Google account. Choose the account this library is linked to."))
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
                401 -> tx("Oturum yenilenmeli. Google iznini tekrar onayla.","The session must be renewed. Approve Google access again.")
                403 -> tx("Drive erişimini, kotanı ve API ayarını kontrol et.","Check Drive access, your quota and the API setup.")
                429 -> tx("Drive istek sınırı. Daha sonra tekrar denenecek.","Drive request limit reached. It will retry later.")
                else -> tx("Drive bağlantısı kesildi ({0}). Yeniden dene.","Drive connection was lost ({0}). Try again.", e.code)
            }
            is com.google.android.gms.common.api.ApiException -> tx("Google yetkilendirme hatası ({0}). OAuth kaydını ve Play Hizmetleri’ni kontrol et.","Google authorization error ({0}). Check the OAuth registration and Play services.", e.statusCode)
            is AEADBadTagException -> tx("Veri doğrulanamadı. Bozuk sürüm açılmadı.","Data could not be verified. The damaged version was not opened.")
            else -> tx("Eşitleme tamamlanamadı. Bağlantını ve boş alanı kontrol et.","Sync did not finish. Check your connection and free space.")
        }
    }
    suspend fun sync(api:AppFiles,preview:DrivePreview?=null,password:String?=null)=gate.withLock {
        busy=true
        try {
            withContext(Dispatchers.IO) {
                val user=api.account()
                verify(user)
                if(preview!=null && preview.account.id!=user.id) throw DriveStop(tx("Hesap değişti. Yeniden bağlan.","The account changed. Reconnect."))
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
            throw DriveStop(tx("Bilinen bir Drive sürümü eksik. Yerel kayıtların üzerine yazılmadı.","A known Drive version is missing. Local records were not overwritten."))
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
                        title=if(n.source==PRIVATE) "" else n.title+" "+tx("(çakışma kopyası)","(conflict copy)"))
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
        status=tx("{0} · {1} gönderildi · {2} alındı","{0} · {1} sent · {2} received", time, sent, received)+(if(copies>0) tx(" · {0} çakışma kopyası"," · {0} conflict copies", copies) else "")+
            (if(skipped>0) tx(" · {0} kayıt bekliyor, ekleri kontrol et"," · {0} records waiting, check attachments", skipped) else "")
        prefs.edit().putString("status",status).apply()
    }
}
