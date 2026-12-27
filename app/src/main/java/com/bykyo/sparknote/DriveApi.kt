package com.bykyo.sparknote

import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

internal const val DRIVE_SCOPE="https://www.googleapis.com/auth/drive.appdata"
internal data class DriveUser(val id:String,val label:String)
internal class DriveFailure(val code:Int):IOException()

// The adapter deliberately has no update, move, permission or delete operations.
internal interface AppFiles {
    fun account():DriveUser
    fun list():Map<String,String>
    fun read(id:String):ByteArray
    fun create(name:String,data:ByteArray):String
}

internal class DriveApi(private val token:String):AppFiles {
    private val base="https://www.googleapis.com"
    private fun call(path:String,body:ByteArray?=null,type:String="application/json"):ByteArray {
        val conn=URL(base+path).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout=15000
            conn.readTimeout=45000
            conn.instanceFollowRedirects=false
            conn.useCaches=false
            conn.setRequestProperty("Authorization","Bearer $token")
            if(body!=null) {
                conn.requestMethod="POST"
                conn.doOutput=true
                conn.setRequestProperty("Content-Type",type)
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use {it.write(body)}
            }
            if(conn.responseCode !in 200..299) throw DriveFailure(conn.responseCode)
            return conn.inputStream.use {input->
                val out=ByteArrayOutputStream()
                val buffer=ByteArray(32768)
                while(true) {
                    val n=input.read(buffer)
                    if(n<0) break
                    require(out.size()+n<=2*1024*1024)
                    out.write(buffer,0,n)
                }
                out.toByteArray()
            }
        } finally {conn.disconnect()}
    }
    override fun account():DriveUser {
        val user=JSONObject(call("/drive/v3/about?fields=user(permissionId,emailAddress,displayName)").decodeToString()).getJSONObject("user")
        val id=user.getString("permissionId").also {require(it.isNotBlank() && it!="null")}
        return DriveUser(id,user.optString("emailAddress").ifBlank {user.optString("displayName","Google Drive")})
    }
    override fun list():Map<String,String> {
        val files=mutableMapOf<String,String>()
        var page=""
        val query=URLEncoder.encode("trashed = false and name contains 'sn5.'","UTF-8")
        do {
            val path="/drive/v3/files?spaces=appDataFolder&pageSize=500&fields=nextPageToken,incompleteSearch,files(id,name)&q=$query"+page
            val json=JSONObject(call(path).decodeToString())
            check(!json.optBoolean("incompleteSearch"))
            val items=json.getJSONArray("files")
            for(i in 0 until items.length()) {
                val obj=items.getJSONObject(i)
                val name=obj.getString("name")
                if(name.startsWith("sn5.")) files[name]=obj.getString("id")
            }
            val next=json.optString("nextPageToken")
            page=if(next.isEmpty()) "" else "&pageToken="+URLEncoder.encode(next,"UTF-8")
        } while(page.isNotEmpty())
        return files
    }
    override fun read(id:String):ByteArray {
        require(id.matches(Regex("[A-Za-z0-9_-]+")))
        return call("/drive/v3/files/$id?alt=media")
    }
    override fun create(name:String,data:ByteArray):String {
        require(name.startsWith("sn5.") && data.size<=2*1024*1024)
        val boundary="sn"+UUID.randomUUID()
        val meta=JSONObject().put("name",name).put("parents",JSONArray().put("appDataFolder"))
            .put("mimeType","application/octet-stream")
        val start="--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n"
        val bytes=start.toByteArray()+data+"\r\n--$boundary--\r\n".toByteArray()
        val response=call("/upload/drive/v3/files?uploadType=multipart&fields=id",bytes,"multipart/related; boundary=$boundary")
        return JSONObject(response.decodeToString()).getString("id")
    }
}
