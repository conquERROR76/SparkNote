package com.bykyo.sparknote

import android.util.Base64
import androidx.compose.runtime.*
import java.io.*
import java.net.*
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.*

internal class ServiceError(val status:Int):IOException()
internal class AccountSync(private val lib:Library) {
    private val prefs=lib.context.getSharedPreferences("sync1",0)
    private val mutex=Mutex()
    var connected by mutableStateOf(prefs.contains("session"))
        private set
    var status by mutableStateOf(prefs.getString("last","").orEmpty())
        private set
    val owner get()=prefs.getString("owner",null)
    val address get()=prefs.getString("url","").orEmpty()
    private fun session()=JSONObject(Vault.decode(requireNotNull(prefs.getString("session",null))))
    private fun <T> request(url:String,method:String,token:String="",send:((OutputStream)->Unit)?=null,read:(InputStream)->T):T {
        val conn=URL(url).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects=false
            conn.connectTimeout=12000
            conn.readTimeout=60000
            conn.requestMethod=method
            conn.useCaches=false
            conn.setRequestProperty("Accept-Encoding","identity")
            if(token.isNotEmpty()) conn.setRequestProperty("Authorization","Bearer $token")
            if(send!=null) {
                conn.doOutput=true
                conn.setRequestProperty("Content-Type",if(method=="PUT") "application/octet-stream" else "application/json")
                conn.setChunkedStreamingMode(65536)
                conn.outputStream.buffered().use(send)
            }
            if(conn.responseCode!=200) throw ServiceError(conn.responseCode)
            return conn.inputStream.buffered().use(read)
        } finally {conn.disconnect()}
    }
    private fun InputStream.text()=bufferedReader().readText()
    suspend fun signIn(rawUrl:String,user:String,password:String,register:Boolean)=withContext(Dispatchers.IO) {
        mutex.withLock {
            require(!lib.drive.connected)
            val url=rawUrl.trim().trimEnd('/')
            val uri=URI(url)
            val debug=lib.context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE !=0
            require((uri.scheme=="https" || debug && uri.scheme=="http" && uri.host=="127.0.0.1") &&
                uri.host!=null && uri.userInfo==null && uri.query==null && uri.fragment==null)
            val name=user.trim().lowercase()
            require(name.matches(Regex("[a-z0-9_.-]{3,40}")))
            require(owner==null || owner==name && address==url)
            val root=Portable.key(password,"SparkNote/sync1/$name".toByteArray())
            fun derive(label:String)=MessageDigest.getInstance("SHA-256").digest(label.toByteArray()+root)
            val auth=derive("auth").joinToString("") {"%02x".format(it)}
            val body=JSONObject().put("name",name).put("secret",auth).toString().toByteArray()
            val route=if(register) "register" else "login"
            val data=request("$url/$route","POST",send={ it.write(body) }) { JSONObject(it.text()) }
            data.put("key",Base64.encodeToString(derive("data"),Base64.NO_WRAP))
            check(prefs.edit().putString("owner",name).putString("url",url)
                .putString("session",Vault.encode(data.toString())).commit())
            connected=true
        }
    }
    suspend fun logout()=withContext(Dispatchers.IO) {
        mutex.withLock {
            val token=runCatching {session().getString("token")}.getOrNull()
            check(prefs.edit().remove("session").remove("last").commit())
            connected=false
            status=""
            token!=null && runCatching {request("$address/logout","POST",token){it.text()}}.isSuccess
        }
    }
    suspend fun background() {
        try { sync() } catch(e:CancellationException) {throw e}
        catch(e:Exception) {status=message(e)}
    }
    fun message(e:Throwable)=when((e as? ServiceError)?.status) {
        401->tx("Oturum geçersiz veya bilgiler yanlış. Tekrar giriş yap.","Session expired or wrong details. Sign in again.")
        403->tx("Sunucuda yeni kayıt kapalı.","New sign-ups are closed on this server.")
        409->tx("Kullanıcı adı alınmış veya sürüm değişti. Yeniden dene.","Username is taken or the version changed. Try again.")
        413->tx("Not veya hesap depolama sınırını aşıyor.","The note or account exceeds the storage limit.")
        429->tx("Çok fazla deneme. Bir dakika bekle.","Too many attempts. Wait a minute.")
        else->if(e is IllegalArgumentException) tx("Sunucu, kullanıcı adı veya parolayı kontrol et.","Check the server, username or password.")
            else tx("Eşitleme tamamlanamadı. Bağlantıyı ve sunucuyu kontrol et.","Sync did not finish. Check the connection and the server.")
    }
    suspend fun sync()=withContext(Dispatchers.IO) {
        mutex.withLock {
            val session=session()
            val token=session.getString("token")
            val key=Base64.decode(session.getString("key"),Base64.NO_WRAP)
            val url="$address/notes"
            val listing=request(url,"GET",token) {JSONArray(it.text())}
            val remote=(0 until listing.length()).map {listing.getJSONObject(it)}.associateBy {it.getString("id").toLong()}
            val local=withContext(lib.io) {lib.store.summaries().associateBy {it.id}}
            var changes=0
            var conflicts=0
            var refresh=false
            try {
                var incomplete:ServiceError?=null
                for(id in local.keys+remote.keys) {
                    try {
                    ensureActive()
                    val previous=prefs.getLong("r$id",0)
                    val stamp=prefs.getLong("t$id",0)
                    val note=local[id]
                    val row=remote[id]
                    val rev=row?.getLong("rev")?:0
                    val deleted=row?.optInt("removed")==1
                    val endpoint="$url/$id?rev=$rev"
                    fun mark(version:Long,time:Long) {
                        check(prefs.edit().putLong("r$id",version).putLong("t$id",time).commit())
                    }
                    if(rev<previous) throw ServiceError(409)
                    if(rev>previous) {
                        val incoming=if(deleted) null else request(endpoint,"GET",token) { input ->
                            Portable.unpack(input,key,"note/$id") { Portable.readNote(it,lib.context.filesDir) }.also {require(it.note.id==id)}
                        }
                        withContext(NonCancellable+lib.io) {
                            val current=lib.store.full(id)
                            // An edit started while the download was in progress. Retry after it is saved.
                            if(current?.modified!=note?.modified) throw ServiceError(409)
                            if(current!=null && current.modified!=stamp) {
                                // Keep both branches. A folder retains its local children under the original ID.
                                val copy=current.independentCopy(lib.context.filesDir).copy(
                                    title=if(current.source==PRIVATE) "" else current.title+" (yerel kopya)",
                                    trash=0,parent=0,inbox=false)
                                lib.store.applyChanges(listOf(copy),false,true)
                                conflicts++
                            }
                            if(incoming!=null) {
                                incoming.attach(lib.context.filesDir,id)
                                lib.store.applyChanges(listOf(incoming.note),false,true)
                            }
                            else if(current!=null) lib.store.applyChanges(listOf(current),true,true)
                            mark(rev,incoming?.note?.modified?:0)
                            refresh=true
                        }
                        changes++
                    } else if(note!=null && (note.modified!=stamp || rev==0L)) {
                        val full=withContext(lib.io){lib.store.full(id)}?:continue
                        val version=request(endpoint,"PUT",token,{output->
                            Portable.pack(output,key,"note/$id"){Portable.writeNote(it,full,lib.context.filesDir)}
                        }) {JSONObject(it.text()).getLong("rev")}
                        mark(version,full.modified)
                        changes++
                    } else if(note==null && stamp!=0L && !deleted && rev>0) {
                        val version=request(endpoint,"DELETE",token){JSONObject(it.text()).getLong("rev")}
                        mark(version,0)
                        changes++
                    }
                    } catch(e:ServiceError) {
                        if(e.status!=413 && e.status!=409) throw e
                        incomplete=e
                    }
                }
                incomplete?.let {throw it}
            } finally { if(refresh) withContext(NonCancellable) {lib.refreshLibrary()} }
            val time=java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm"))
            status=tx("{0} · {1} değişiklik","{0} · {1} changes", time, changes)+if(conflicts>0) tx(" · {0} yerel kopya"," · {0} local copies", conflicts) else ""
            prefs.edit().putString("last",status).apply()
        }
    }
}
