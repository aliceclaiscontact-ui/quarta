package com.quarta.app.data

import android.util.Base64
import org.json.JSONObject
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Quarta's browser client uses WebCrypto ECDH P-256 + SHA-256(sharedBits || context)
 * and AES-256-GCM. This implementation intentionally matches that wire format.
 */
object E2eeCrypto {
    private const val PBKDF2_ITERATIONS = 120_000
    private const val AES_KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val P256_BYTES = 32
    private val random = SecureRandom()

    data class EncryptedPrivateKey(
        val encryptedPrivateKey: String,
        val pbkdf2Salt: String,
        val pbkdf2Iv: String
    )

    data class GeneratedIdentity(
        val publicKeyJwk: String,
        val privateKeyJwk: String,
        val encryptedPrivateKey: EncryptedPrivateKey,
        val privateKey: PrivateKey
    )

    data class EncryptedMessage(val ciphertext: String, val iv: String)

    fun generateIdentity(password: String): GeneratedIdentity {
        require(password.isNotEmpty()) { "Пароль не может быть пустым" }
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec("secp256r1"), random)
        val pair = generator.generateKeyPair()
        val publicKey = pair.public as ECPublicKey
        val privateKey = pair.private as ECPrivateKey

        val x = base64Url(unsignedFixed(publicKey.w.affineX, P256_BYTES))
        val y = base64Url(unsignedFixed(publicKey.w.affineY, P256_BYTES))
        val d = base64Url(unsignedFixed(privateKey.s, P256_BYTES))

        val publicJwk = JSONObject()
            .put("kty", "EC")
            .put("crv", "P-256")
            .put("x", x)
            .put("y", y)
            .put("ext", true)
            .put("key_ops", org.json.JSONArray())

        val privateJwk = JSONObject()
            .put("kty", "EC")
            .put("crv", "P-256")
            .put("x", x)
            .put("y", y)
            .put("d", d)
            .put("ext", true)
            .put("key_ops", org.json.JSONArray().put("deriveKey").put("deriveBits"))

        val privateJson = privateJwk.toString()
        return GeneratedIdentity(
            publicKeyJwk = publicJwk.toString(),
            privateKeyJwk = privateJson,
            encryptedPrivateKey = encryptPrivateKey(privateJson, password),
            privateKey = pair.private
        )
    }

    fun encryptPrivateKey(privateKeyJwk: String, password: String): EncryptedPrivateKey {
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(GCM_IV_BYTES).also(random::nextBytes)
        val wrappingKey = derivePasswordKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(privateKeyJwk.toByteArray(Charsets.UTF_8))
        return EncryptedPrivateKey(base64(encrypted), base64(salt), base64(iv))
    }

    fun decryptPrivateKey(
        encryptedPrivateKey: String,
        saltBase64: String,
        ivBase64: String,
        password: String
    ): PrivateKey {
        val salt = decodeBase64(saltBase64)
        val iv = decodeBase64(ivBase64)
        val encrypted = decodeBase64(encryptedPrivateKey)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, derivePasswordKey(password, salt), GCMParameterSpec(GCM_TAG_BITS, iv))
        val privateJson = cipher.doFinal(encrypted).toString(Charsets.UTF_8)
        return privateKeyFromJwk(privateJson)
    }

    fun privateKeyToJwkJson(profile: QuartaProfile, privateKey: PrivateKey): String {
        val ecPrivate = privateKey as? ECPrivateKey
            ?: error("Неподдерживаемый закрытый ключ")
        val jwk = JSONObject(profile.publicKeyJwkJson)
        jwk.put("d", base64Url(unsignedFixed(ecPrivate.s, P256_BYTES)))
        jwk.put("key_ops", org.json.JSONArray().put("deriveKey").put("deriveBits"))
        return jwk.toString()
    }

    fun privateKeyFromJwk(jwkJson: String): PrivateKey {
        val jwk = JSONObject(jwkJson)
        require(jwk.optString("kty") == "EC" && jwk.optString("crv") == "P-256") {
            "Неподдерживаемый формат ключа Quarta"
        }
        val params = p256Parameters()
        val d = BigInteger(1, decodeBase64Url(jwk.getString("d")))
        return KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(d, params))
    }

    fun publicKeyFromJwk(jwkJson: String): PublicKey {
        val jwk = JSONObject(jwkJson)
        require(jwk.optString("kty") == "EC" && jwk.optString("crv") == "P-256") {
            "Неподдерживаемый публичный ключ Quarta"
        }
        val params = p256Parameters()
        val x = BigInteger(1, decodeBase64Url(jwk.getString("x")))
        val y = BigInteger(1, decodeBase64Url(jwk.getString("y")))
        val point = java.security.spec.ECPoint(x, y)
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, params))
    }

    fun deriveSharedKey(
        myPrivateKey: PrivateKey,
        theirPublicKeyJwk: String,
        chatIdContext: String
    ): SecretKey {
        val other = publicKeyFromJwk(theirPublicKeyJwk)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(myPrivateKey)
        agreement.doPhase(other, true)
        // WebCrypto returns a fixed 32-byte big-endian P-256 secret. Some JCA
        // providers omit leading zero bytes, so normalize to the same width.
        val shared = unsignedFixed(BigInteger(1, agreement.generateSecret()), P256_BYTES)
        val context = chatIdContext.toByteArray(Charsets.UTF_8)
        val combined = ByteBuffer.allocate(shared.size + context.size).put(shared).put(context).array()
        val digest = MessageDigest.getInstance("SHA-256").digest(combined)
        return SecretKeySpec(digest, "AES")
    }

    fun exportChatKeyBase64(key: SecretKey): String =
        base64(key.encoded ?: error("Ключ комнаты нельзя экспортировать"))

    fun generateChatKeyBase64(): String {
        val raw = ByteArray(32).also(random::nextBytes)
        return base64(raw)
    }

    fun wrapChatKeyForMember(
        rawChatKeyBase64: String,
        issuerPrivateKey: PrivateKey,
        memberPublicKeyJwk: String
    ): EncryptedMessage {
        val pairwiseKey = deriveSharedKey(issuerPrivateKey, memberPublicKeyJwk, "group-key-wrap")
        return encryptMessage(pairwiseKey, rawChatKeyBase64)
    }

    fun unwrapChatKeyForMember(
        wrapped: EncryptedMessage,
        memberPrivateKey: PrivateKey,
        issuerPublicKeyJwk: String
    ): SecretKey {
        val pairwiseKey = deriveSharedKey(memberPrivateKey, issuerPublicKeyJwk, "group-key-wrap")
        val rawKeyBase64 = decryptMessage(pairwiseKey, wrapped.ciphertext, wrapped.iv)
        return SecretKeySpec(decodeBase64(rawKeyBase64), "AES")
    }

    fun encryptMessage(key: SecretKey, plaintext: String): EncryptedMessage {
        val iv = ByteArray(GCM_IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedMessage(base64(encrypted), base64(iv))
    }

    fun decryptMessage(key: SecretKey, ciphertextBase64: String, ivBase64: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key,
            GCMParameterSpec(GCM_TAG_BITS, decodeBase64(ivBase64))
        )
        return cipher.doFinal(decodeBase64(ciphertextBase64)).toString(Charsets.UTF_8)
    }

    private fun derivePasswordKey(password: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, AES_KEY_BITS)
        return try {
            val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun p256Parameters(): java.security.spec.ECParameterSpec {
        val parameters = AlgorithmParameters.getInstance("EC")
        parameters.init(ECGenParameterSpec("secp256r1"))
        return parameters.getParameterSpec(java.security.spec.ECParameterSpec::class.java)
    }

    private fun unsignedFixed(value: BigInteger, size: Int): ByteArray {
        val raw = value.toByteArray()
        val source = if (raw.size > size && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
        require(source.size <= size) { "Недопустимая длина P-256 ключа" }
        return ByteArray(size).also { source.copyInto(it, size - source.size) }
    }

    private fun base64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decodeBase64(value: String): ByteArray =
        Base64.decode(value, Base64.DEFAULT)

    private fun base64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    private fun decodeBase64Url(value: String): ByteArray =
        Base64.decode(value, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
