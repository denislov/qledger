package com.qmgrjx.ledger.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoBoxTest {

    @Test
    fun aesGcmRoundTripAndTamperDetection() {
        val plain = """{"ledgers":[{"name":"日常账本"}],"balance":191615000}""".toByteArray()
        val encrypted = CryptoBox.encrypt(plain, "strong-passphrase-2026")
        val decrypted = CryptoBox.decrypt(encrypted, "strong-passphrase-2026")
        assertArrayEquals(plain, decrypted)

        // Wrong passphrase must fail GCM authentication
        val wrongResult = runCatching { CryptoBox.decrypt(encrypted, "wrong-password") }
        assertTrue(wrongResult.isFailure)

        // Tampered ciphertext must fail GCM authentication
        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        val tamperedResult = runCatching { CryptoBox.decrypt(tampered, "strong-passphrase-2026") }
        assertTrue(tamperedResult.isFailure)
    }

    @Test
    fun pinHashVerificationWorks() {
        val (hash, salt) = CryptoBox.hashPin("246810")
        assertTrue(CryptoBox.verifyPin("246810", hash, salt))
        assertFalse(CryptoBox.verifyPin("123456", hash, salt))
    }
}
