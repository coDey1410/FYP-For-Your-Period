// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class KdfParams(val memoryKib: Int, val passes: Int, val lanes: Int) {
    val sane: Boolean get() = memoryKib in 1024..MAX_MEMORY_KIB && passes in 1..8 && lanes in 1..4 && memoryKib >= 8 * lanes
    companion object {
        /** A hostile file may ask for any cost. Refuse anything a mid-range phone could not afford. */
        const val MAX_MEMORY_KIB = 128 * 1024
        val FILE = KdfParams(64 * 1024, 3, 1)
        /** Lighter: runs on every unlock. The PIN is a UI gate, so its hash is not what protects the data. */
        val PIN = KdfParams(19 * 1024, 2, 1)
    }
}

internal val random = SecureRandom()

internal fun argon2(secret: ByteArray, salt: ByteArray, p: KdfParams, size: Int = 32): ByteArray {
    require(p.sane) { "Unreasonable key derivation cost" }
    val out = ByteArray(size)
    Argon2BytesGenerator().apply {
        init(Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(p.memoryKib).withIterations(p.passes).withParallelism(p.lanes).withSalt(salt).build())
    }.generateBytes(secret, out)
    return out
}

sealed class VaultError(message: String) : Exception(message) {
    class NotOurs : VaultError("this doesn't look like a file from this app")
    class Newer : VaultError("this was made by a newer version of the app. update, then try again")
    /** GCM cannot tell these two apart, and neither should we pretend to. */
    class WrongKey : VaultError("that didn't open it. check the passphrase, or the file may be damaged")
}

/**
 * Passphrase-encrypted envelope, shared by backups and partner snapshots.
 *
 *     magic(4) version(1) memoryKib(4) passes(4) lanes(4) salt(16) nonce(12) | AES-256-GCM ciphertext + tag(16)
 *
 * Everything before the bar is authenticated as AAD, so changing the kind or the KDF cost breaks the tag.
 */
object Vault {
    enum class Kind(val magic: String) { BACKUP("FYPB"), SNAPSHOT("FYPS") }
    private const val VERSION: Byte = 1
    private const val SALT = 16
    private const val NONCE = 12
    private const val TAG = 16
    internal const val HEADER = 4 + 1 + 12 + SALT + NONCE

    fun seal(kind: Kind, plain: ByteArray, passphrase: String, params: KdfParams = KdfParams.FILE): ByteArray {
        val salt = ByteArray(SALT).also(random::nextBytes)
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER).put(kind.magic.toByteArray(Charsets.US_ASCII)).put(VERSION)
            .putInt(params.memoryKib).putInt(params.passes).putInt(params.lanes).put(salt).put(nonce).array()
        return header + cipher(Cipher.ENCRYPT_MODE, passphrase, salt, nonce, params, header).doFinal(plain)
    }

    fun open(kind: Kind, blob: ByteArray, passphrase: String): ByteArray {
        if (blob.size < 5 || String(blob, 0, 4, Charsets.US_ASCII) != kind.magic) throw VaultError.NotOurs()
        if (blob[4] > VERSION) throw VaultError.Newer()
        if (blob[4] != VERSION || blob.size < HEADER + TAG) throw VaultError.NotOurs()
        val b = ByteBuffer.wrap(blob).apply { position(5) }
        val params = KdfParams(b.getInt(), b.getInt(), b.getInt())
        if (!params.sane) throw VaultError.NotOurs()
        val salt = ByteArray(SALT).also(b::get)
        val nonce = ByteArray(NONCE).also(b::get)
        return try {
            cipher(Cipher.DECRYPT_MODE, passphrase, salt, nonce, params, blob.copyOf(HEADER)).doFinal(blob, HEADER, blob.size - HEADER)
        } catch (e: GeneralSecurityException) { throw VaultError.WrongKey() }
    }

    private fun cipher(mode: Int, passphrase: String, salt: ByteArray, nonce: ByteArray, p: KdfParams, aad: ByteArray): Cipher {
        val key = argon2(Passphrase.canonical(passphrase).toByteArray(), salt, p)
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG * 8, nonce))
            updateAAD(aad)
            key.fill(0)
        }
    }
}

object Passphrase {
    /** Crockford base32: no I, L, O or U, so it survives handwriting. */
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private const val KEY_CHARS = 28
    const val MIN = 10

    /** 140 random bits as seven groups of four. */
    fun recoveryKey(): String = (1..KEY_CHARS).map { ALPHABET[random.nextInt(32)] }.chunked(4).joinToString("-") { it.joinToString("") }

    /** The same phrase must give the same key from any keyboard; a recovery key may be typed without dashes or in lower case. */
    fun canonical(text: String): String {
        val key = text.filterNot { it == '-' || it.isWhitespace() }.uppercase()
        if (key.length == KEY_CHARS && key.all { it in ALPHABET }) return key
        return Normalizer.normalize(text.trim(), Normalizer.Form.NFKC)
    }

    enum class Strength(val hint: String, val accepted: Boolean) {
        SHORT("at least $MIN characters, please", false),
        GUESSABLE("easy to guess. mix it up a little", false),
        FAIR("okay. four unrelated words would be stronger", true),
        STRONG("strong", true),
    }

    /** A hint, not a measurement: length and variety only, no dictionary. */
    fun strength(text: String): Strength {
        val t = text.trim()
        val distinct = t.lowercase().toSet().size
        val runs = t.zipWithNext().count { (a, b) -> b - a in -1..1 }
        return when {
            t.length < MIN -> Strength.SHORT
            distinct < 5 || runs > t.length / 2 || t.all(Char::isDigit) -> Strength.GUESSABLE
            t.length >= 20 || (t.length >= 16 && distinct >= 10) -> Strength.STRONG
            else -> Strength.FAIR
        }
    }
}
