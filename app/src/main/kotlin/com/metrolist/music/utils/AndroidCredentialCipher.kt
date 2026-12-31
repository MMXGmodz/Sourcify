package com.metrolist.music.utils

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AndroidCredentialCipher(private val alias: String) {
    private val ANDROID_KEYSTORE = "AndroidKeyStore"
    private val TRANSFORMATION = "AES/GCM/NoPadding"
    private val GCM_IV_SIZE = 12
    private val GCM_TAG_SIZE = 128

    private var keyStore: KeyStore? = null

    @Synchronized
    private fun getKeyStore(): KeyStore {
        keyStore?.let { return it }
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        keyStore = ks
        return ks
    }

    @Volatile
    private var testKey: SecretKey? = null

    fun setTestKey(key: SecretKey?) {
        testKey = key
    }

    fun getOrCreateKey(): SecretKey {
        testKey?.let { return it }
        getKeyStore().getKey(alias, null)?.let { return it as SecretKey }
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance("AES", ANDROID_KEYSTORE).apply { init(spec) }.generateKey()
    }

    fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        if (iv.size != GCM_IV_SIZE) {
            throw IllegalStateException("Unexpected IV size: ${iv.size}")
        }
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(GCM_IV_SIZE + ciphertext.size)
        iv.copyInto(combined, destinationOffset = 0, startIndex = 0, endIndex = GCM_IV_SIZE)
        ciphertext.copyInto(combined, destinationOffset = GCM_IV_SIZE)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decrypt(encrypted: String): String {
        val combined = Base64.decode(encrypted, Base64.NO_WRAP)
        if (combined.size < GCM_IV_SIZE) {
            throw IllegalArgumentException("Encrypted data too short")
        }
        val iv = combined.copyOfRange(0, GCM_IV_SIZE)
        val ciphertext = combined.copyOfRange(GCM_IV_SIZE, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_SIZE, iv))
        return String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
    }
}
