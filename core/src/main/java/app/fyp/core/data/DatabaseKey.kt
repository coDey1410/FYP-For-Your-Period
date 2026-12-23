// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 256 random bits encrypt the database. They are stored only wrapped by an AES-GCM key that lives in the
 * Android Keystore and cannot leave the device. Destroying either half makes the database unreadable.
 */
object DatabaseKey {
    private const val ALIAS = "fyp.db.wrap.v1"
    private const val STORE = "AndroidKeyStore"
    private const val IV_BYTES = 12

    private fun file(context: Context) = File(context.noBackupFilesDir, "db.key")

    fun loadOrCreate(context: Context): ByteArray {
        val file = file(context)
        if (file.exists()) {
            val blob = file.readBytes()
            val wrap = KeyStore.getInstance(STORE).apply { load(null) }.getKey(ALIAS, null) as? SecretKey
                ?: throw IllegalStateException("Database key was lost from the Keystore")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrap, GCMParameterSpec(128, blob, 0, IV_BYTES))
            return raw(cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES))
        }
        // Never mint a new key over existing data: that would lock the user out of it silently.
        check(!context.getDatabasePath(FypDatabase.FILE).exists()) { "Database exists but its key file is missing" }
        val secret = ByteArray(32).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, createWrapKey()) }
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(cipher.iv + cipher.doFinal(secret))
        check(tmp.renameTo(file)) { "Could not save the database key" }
        return raw(secret)
    }

    /** Cryptographic erase. After this the database file is noise even if its bytes survive on flash. */
    fun destroy(context: Context) {
        KeyStore.getInstance(STORE).apply { load(null) }.deleteEntry(ALIAS)
        file(context).delete()
    }

    /** SQLCipher's raw-key syntax, which skips its passphrase KDF. The key is already uniformly random. */
    private fun raw(secret: ByteArray) = secret.joinToString("", "x'", "'") { "%02x".format(it) }.toByteArray(Charsets.US_ASCII)

    private fun createWrapKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build(),
        )
        generateKey()
    }
}
