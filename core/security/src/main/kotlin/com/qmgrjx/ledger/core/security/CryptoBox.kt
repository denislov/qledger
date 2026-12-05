package com.qmgrjx.ledger.core.security

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end authenticated encryption for WebDAV & local backups.
 * Format: MAGIC("QLG1", 4B) || SALT(16B) || IV(12B) || AES-256-GCM ciphertext + 128-bit auth tag.
 * Key derivation: PBKDF2WithHmacSHA256 (120,000 iterations).
 */
object CryptoBox {
    private val MAGIC = byteArrayOf('Q'.code.toByte(), 'L'.code.toByte(), 'G'.code.toByte(), '1'.code.toByte())
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val PBKDF2_ITERATIONS = 120_000

    private val random = SecureRandom()

    fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray {
        require(passphrase.length >= 4) { "加密主密码长度至少 4 位" }
        val salt = ByteArray(SALT_LEN).also(random::nextBytes)
        val iv = ByteArray(IV_LEN).also(random::nextBytes)
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        val cipherText = cipher.doFinal(plainBytes)

        return ByteBuffer.allocate(MAGIC.size + SALT_LEN + IV_LEN + cipherText.size)
            .put(MAGIC)
            .put(salt)
            .put(iv)
            .put(cipherText)
            .array()
    }

    fun decrypt(encryptedBytes: ByteArray, passphrase: String): ByteArray {
        val headerSize = MAGIC.size + SALT_LEN + IV_LEN
        require(encryptedBytes.size > headerSize) { "无效的加密备份文件" }
        val buf = ByteBuffer.wrap(encryptedBytes)
        val magic = ByteArray(MAGIC.size).also { buf.get(it) }
        require(magic.contentEquals(MAGIC)) { "不支持的备份文件格式" }

        val salt = ByteArray(SALT_LEN).also { buf.get(it) }
        val iv = ByteArray(IV_LEN).also { buf.get(it) }
        val cipherText = ByteArray(buf.remaining()).also { buf.get(it) }

        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        return cipher.doFinal(cipherText)
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun hashPin(pin: String): Pair<String, String> {
        val saltBytes = ByteArray(SALT_LEN).also(random::nextBytes)
        val saltHex = saltBytes.joinToString("") { "%02x".format(it) }
        val key = deriveKey(pin, saltBytes).encoded
        val hashHex = key.joinToString("") { "%02x".format(it) }
        return hashHex to saltHex
    }

    fun verifyPin(pin: String, expectedHashHex: String, saltHex: String): Boolean {
        if (expectedHashHex.isBlank() || saltHex.isBlank()) return false
        val saltBytes = runCatching {
            saltHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        }.getOrNull() ?: return false
        val computed = deriveKey(pin, saltBytes).encoded.joinToString("") { "%02x".format(it) }
        return MessageDigest.isEqual(computed.toByteArray(), expectedHashHex.toByteArray())
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }
}
