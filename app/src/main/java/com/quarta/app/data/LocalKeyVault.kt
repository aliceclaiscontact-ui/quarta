package com.quarta.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps a decrypted account identity key encrypted by an Android Keystore key.
 * The original password is never saved. If app data/Keystore keys are lost,
 * the user can sign in again and unlock the server-stored password envelope.
 */
class LocalKeyVault(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("quarta_identity_vault", Context.MODE_PRIVATE)

    fun store(uid: String, privateKeyJwk: String) {
        val alias = aliasFor(uid)
        val key = getOrCreateKey(alias)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(privateKeyJwk.toByteArray(Charsets.UTF_8))
        val payload = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) +
            "." + Base64.encodeToString(encrypted, Base64.NO_WRAP)
        prefs.edit().putString(storageKey(uid), payload).apply()
    }

    fun load(uid: String): java.security.PrivateKey? {
        val payload = prefs.getString(storageKey(uid), null) ?: return null
        val parts = payload.split(".", limit = 2)
        if (parts.size != 2) return null
        return runCatching {
            val key = getExistingKey(aliasFor(uid)) ?: return null
            val iv = Base64.decode(parts[0], Base64.DEFAULT)
            val encrypted = Base64.decode(parts[1], Base64.DEFAULT)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val jwk = cipher.doFinal(encrypted).toString(Charsets.UTF_8)
            E2eeCrypto.privateKeyFromJwk(jwk)
        }.getOrNull()
    }

    fun remove(uid: String) {
        prefs.edit().remove(storageKey(uid)).apply()
        runCatching {
            val store = keyStore()
            val alias = aliasFor(uid)
            if (store.containsAlias(alias)) store.deleteEntry(alias)
        }
    }

    private fun storageKey(uid: String) = "identity_$uid"
    private fun aliasFor(uid: String) = "quarta_identity_$uid"

    private fun getOrCreateKey(alias: String): SecretKey {
        getExistingKey(alias)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun getExistingKey(alias: String): SecretKey? {
        val store = keyStore()
        if (!store.containsAlias(alias)) return null
        return store.getKey(alias, null) as? SecretKey
    }

    private fun keyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
}
