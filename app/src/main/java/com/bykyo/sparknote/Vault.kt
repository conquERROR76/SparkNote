package com.bykyo.sparknote

import android.app.Application
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class SparkApp:Application() {
    override fun onCreate() {
        super.onCreate()
        Vault.app=this
        Lang.load(this)
        Themes.load(this)
        migrateAppMode(this)
    }
}

object Vault {
    internal lateinit var app:Application
    private const val alias="sparknote-wrapping-v1"
    private const val algorithm="AES/GCM/NoPadding"

    // Android Keystore wraps a random per-installation data key once per process.
    private val key:SecretKey by lazy {
        val prefs=app.getSharedPreferences("vault",0)
        val stored=prefs.getString("wrapped",null)
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val wrapping=ks.getKey(alias,null) as? SecretKey ?: run {
            check(stored==null)
            KeyGenerator.getInstance("AES","AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
                generateKey()
            }
        }
        if(stored!=null) SecretKeySpec(decrypt(wrapping,Base64.decode(stored,Base64.NO_WRAP)),"AES")
        else KeyGenerator.getInstance("AES").run {
            init(256)
            generateKey().also { generated ->
                check(prefs.edit().putString("wrapped",Base64.encodeToString(encrypt(wrapping,generated.encoded),Base64.NO_WRAP)).commit())
            }
        }
    }

    private fun encrypt(k:SecretKey,data:ByteArray):ByteArray {
        val cipher=Cipher.getInstance(algorithm)
        cipher.init(Cipher.ENCRYPT_MODE,k)
        check(cipher.iv.size==12)
        return cipher.iv+cipher.doFinal(data)
    }
    private fun decrypt(k:SecretKey,data:ByteArray):ByteArray {
        require(data.size>=28)
        val cipher=Cipher.getInstance(algorithm)
        cipher.init(Cipher.DECRYPT_MODE,k,GCMParameterSpec(128,data,0,12))
        return cipher.doFinal(data,12,data.size-12)
    }
    fun seal(bytes:ByteArray)=encrypt(key,bytes)
    fun open(bytes:ByteArray)=decrypt(key,bytes)
    fun encode(s:String)=Base64.encodeToString(seal(s.toByteArray()),Base64.NO_WRAP)
    fun decode(s:String)=open(Base64.decode(s,Base64.NO_WRAP)).decodeToString()
}
