package com.danielape.eartide

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.mutableStateMapOf
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keys that the user has for services in their sources. Stored encrypted, and never part of the source file. */
object SourceKeys {
    private const val ALIAS = "eartide_source_keys"
    private lateinit var sp: SharedPreferences
    private val keys = mutableStateMapOf<String, String>()

    fun open(context: Context) {
        sp = context.getSharedPreferences("source_keys", Context.MODE_PRIVATE)
        sp.all.forEach { (id, v) -> runCatching { keys[id] = decrypt(v as String) } }
    }

    private fun id(source: String, host: String) = SourceFormat.hash(source) + "|" + host

    fun get(source: String, host: String): String? = keys[id(source, host)]

    fun set(source: String, host: String, key: String) {
        if (key.isEmpty()) return
        sp.edit().putString(id(source, host), encrypt(key)).apply()
        keys[id(source, host)] = key
    }

    fun removeAll(source: String) {
        val mine = (keys.keys + sp.all.keys).filter { it.startsWith(SourceFormat.hash(source) + "|") }
        sp.edit().apply { mine.forEach { remove(it) } }.apply()
        mine.forEach { keys.remove(it) }
    }

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun encrypt(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(c.doFinal(s.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(s: String): String {
        val (iv, data) = s.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, iv)) }
        return String(c.doFinal(data))
    }
}
