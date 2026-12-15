package com.garulf.musicassistanttv

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Connection(val url: String, val token: String, val playerId: String? = null)

class ConnectionStore internal constructor(
    private val prefs: SharedPreferences,
    private val key: () -> SecretKey,
    private val deleteKey: () -> Unit,
) {
    constructor(context: Context) : this(
        context.getSharedPreferences("connection", Context.MODE_PRIVATE),
        ::connectionKey,
        { keyStore().deleteEntry(KEY_ALIAS) },
    )

    @Synchronized
    fun load(): Connection? = try {
        val saved = prefs.all
        if (saved.isEmpty()) {
            null
        } else {
            val url = saved.getValue("url") as String
            val iv = Base64.getDecoder().decode(saved.getValue("iv") as String)
            val encrypted = Base64.getDecoder().decode(saved.getValue("token") as String)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            cipher.updateAAD(url.toByteArray())
            Connection(url, cipher.doFinal(encrypted).decodeToString(), saved["player"] as? String)
        }
    } catch (_: Exception) {
        throw MusicError("Cannot unlock the saved connection. Forget the server and reconnect.")
    }

    @Synchronized
    fun save(connection: Connection) {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(connection.url.toByteArray())
            val encrypted = cipher.doFinal(connection.token.toByteArray())
            val encoder = Base64.getEncoder()
            check(
                prefs.edit()
                    .putString("url", connection.url)
                    .putString("iv", encoder.encodeToString(cipher.iv))
                    .putString("token", encoder.encodeToString(encrypted))
                    .putString("player", connection.playerId)
                    .commit(),
            )
        } catch (_: Exception) {
            throw MusicError("Cannot save the connection securely on this TV.")
        }
    }

    @Synchronized
    fun select(playerId: String) {
        if (prefs.contains("url") && !prefs.edit().putString("player", playerId).commit()) {
            throw MusicError("Cannot save the selected player.")
        }
    }

    @Synchronized
    fun clear() {
        try {
            check(prefs.edit().clear().commit())
            deleteKey()
        } catch (_: Exception) {
            throw MusicError("Cannot remove the saved connection.")
        }
    }
}

private const val KEY_ALIAS = "music-assistant-connection"
private const val TRANSFORMATION = "AES/GCM/NoPadding"

private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

private fun connectionKey(): SecretKey {
    val existing = keyStore().getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing
    val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, purposes)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(spec)
        generateKey()
    }
}
