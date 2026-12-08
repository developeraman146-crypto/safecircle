package com.safecircle.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN hashing — PRIVACY/SAFETY-CRITICAL.
 *
 * Rules enforced here, and nothing above this layer can change them:
 *
 *  1. The PIN itself is NEVER stored, logged, or written to disk. Only a salted hash is kept.
 *     That means even someone with root and a copy of the database cannot read the buddy's PIN.
 *  2. The hash is PBKDF2-HMAC-SHA256 with [ITERATIONS] iterations and a 16-byte random salt.
 *     This makes offline brute-force of a 6-digit PIN take long enough that a determined
 *     attacker needs real hardware — and the PIN is explicitly not a primary secret.
 *  3. Verification is constant-time to avoid timing leaks.
 *  4. There is no "recover PIN" path. If the buddy forgets, the documented recovery is:
 *     the *user* re-runs setup with their buddy present (see docs/BUDDY_SETUP.md). The app
 *     cannot recover it because the app does not have it.
 *
 * Why each generation is versioned: so a future hardening can re-hash existing PINs at
 * unlock time without breaking older installs.
 */
object PinHasher {

    const val ITERATIONS = 210_000
    const val KEY_LENGTH_BITS = 256
    const val SALT_BYTES = 16

    /** A stored PIN record: algorithm parameters + salt + hash. No PIN. */
    data class Record(
        val algo: String,
        val iterations: Int,
        val saltHex: String,
        val hashHex: String,
    )

    fun newSalt(): ByteArray {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        return salt
    }

    fun hash(pin: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        // PINs are normalised so a full-width Bengali/ASCII digit keypad produces the same PIN.
        val normalised = normaliseDigits(pin)
        val spec = PBEKeySpec(normalised.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun create(pin: String): Record {
        val salt = newSalt()
        val hash = hash(pin, salt)
        return Record("pbkdf2-sha256", ITERATIONS, salt.toHex(), hash.toHex())
    }

    /** Constant-time verification. Returns false on any malformed record. */
    fun verify(pin: String, record: Record): Boolean {
        if (record.algo != "pbkdf2-sha256") return false
        if (record.iterations < 10_000) return false // refuse weak/legacy records
        val salt = record.saltHex.hexToBytesOrNull() ?: return false
        val expected = record.hashHex.hexToBytesOrNull() ?: return false
        val actual = hash(pin, salt, record.iterations)
        return MessageDigest.isEqual(expected, actual)
    }

    /** 4–8 digits only. Rejects anything else so the keypad is the only input path. */
    fun isAcceptable(pin: String): Boolean = pin.length in 4..8 && pin.all { it in '0'..'9' }

    /** Maps Bengali (০-৯) and Devanagari (०-९) digits to ASCII so the keypad is locale-proof. */
    fun normaliseDigits(s: String): String = buildString(s.length) {
        for (c in s) {
            when (c) {
                in '০'..'৯' -> append('0' + (c - '০'))
                in '०'..'९' -> append('0' + (c - '०'))
                else -> append(c)
            }
        }
    }
}

/** Hex helpers — used for salts and hashes everywhere, so keep them in one place. */
fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

fun String.hexToBytesOrNull(): ByteArray? {
    if (length % 2 != 0) return null
    val out = ByteArray(length / 2)
    for (i in out.indices) {
        val hi = Character.digit(this[i * 2], 16)
        val lo = Character.digit(this[i * 2 + 1], 16)
        if (hi < 0 || lo < 0) return null
        out[i] = ((hi shl 4) or lo).toByte()
    }
    return out
}
