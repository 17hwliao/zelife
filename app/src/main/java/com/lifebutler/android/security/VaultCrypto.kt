package com.lifebutler.android.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface CryptoEngine {
    fun encrypt(plainText: String): String
    fun decrypt(cipherPayload: String): String
}

/**
 * Hardware-backed Android Keystore AES-256-GCM encryption for password vault & API secrets.
 * Payload format: v1:<base64_iv_12bytes>:<base64_ciphertext_and_tag>
 */
class AndroidKeyStoreCrypto(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : CryptoEngine {

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val encoder = Base64.getEncoder()
        return "$VERSION_PREFIX:${encoder.encodeToString(iv)}:${encoder.encodeToString(encrypted)}"
    }

    override fun decrypt(cipherPayload: String): String {
        if (cipherPayload.isEmpty()) return ""
        if (!cipherPayload.startsWith("$VERSION_PREFIX:")) {
            return cipherPayload
        }
        val parts = cipherPayload.split(":")
        require(parts.size == 3) { "Invalid encrypted payload format" }
        val decoder = Base64.getDecoder()
        val iv = decoder.decode(parts[1])
        val cipherBytes = decoder.decode(parts[2])
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, StandardCharsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "lifebutler_vault_master_aes256_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val VERSION_PREFIX = "v1"
        private const val TAG_LENGTH_BITS = 128
    }
}

/**
 * Pure JVM AES-256-GCM implementation for unit testing and non-Android verification.
 */
class InMemoryAesGcmCrypto : CryptoEngine {
    private val secretKey: SecretKey = KeyGenerator.getInstance("AES").apply {
        init(256, SecureRandom())
    }.generateKey()
    private val random = SecureRandom()

    override fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val encoder = Base64.getEncoder()
        return "v1:${encoder.encodeToString(iv)}:${encoder.encodeToString(encrypted)}"
    }

    override fun decrypt(cipherPayload: String): String {
        if (cipherPayload.isEmpty()) return ""
        val parts = cipherPayload.split(":")
        require(parts.size == 3 && parts[0] == "v1") { "Invalid payload" }
        val decoder = Base64.getDecoder()
        val iv = decoder.decode(parts[1])
        val cipherBytes = decoder.decode(parts[2])
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
    }
}

object PasswordGenerator {
    private const val LOWER = "abcdefghjkmnpqrstuvwxyz"
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#\$%&*?-_"
    private val random = SecureRandom()

    fun generate(
        length: Int = 16,
        useUpper: Boolean = true,
        useDigits: Boolean = true,
        useSymbols: Boolean = true
    ): String {
        val safeLen = length.coerceIn(8, 64)
        val requiredSets = mutableListOf(LOWER)
        if (useUpper) requiredSets.add(UPPER)
        if (useDigits) requiredSets.add(DIGITS)
        if (useSymbols) requiredSets.add(SYMBOLS)

        val allChars = requiredSets.joinToString("")
        val chars = CharArray(safeLen)
        requiredSets.forEachIndexed { idx, set ->
            chars[idx] = set[random.nextInt(set.length)]
        }
        for (i in requiredSets.size until safeLen) {
            chars[i] = allChars[random.nextInt(allChars.length)]
        }
        // Fisher-Yates shuffle
        for (i in chars.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    fun strengthLabel(password: String): String {
        var score = 0
        if (password.length >= 10) score++
        if (password.length >= 14) score++
        if (password.any { it.isLowerCase() } && password.any { it.isUpperCase() }) score++
        if (password.any { it.isDigit() }) score++
        if (password.any { !it.isLetterOrDigit() }) score++
        return when {
            score >= 4 -> "强"
            score >= 2 -> "中"
            else -> "弱"
        }
    }
}
