package com.seenly.app.data.cloud

import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Turns the password into the key the server knows the user by. The password itself never
 * leaves the phone, and the slow computing makes guessing it from the key expensive.
 */
internal object CloudKeys {

    private const val ROUNDS = 600_000
    private const val CODE_LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val CODE_LENGTH = 20

    /** The way names are kept, so "Sam" and "sam" are one account. */
    fun name(typed: String): String = Normalizer.normalize(typed.trim(), Normalizer.Form.NFKC).lowercase(Locale.ROOT)

    fun login(name: String, password: String): String {
        val exact = Normalizer.normalize(password, Normalizer.Form.NFKC)
        // Plain letters only, because Android versions differ in how they read others.
        val plain = encode(exact.toByteArray(Charsets.UTF_8)).toCharArray()
        val spec = PBEKeySpec(plain, sha("seenly-login-v1|$name"), ROUNDS, 256)
        return try {
            encode(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
        } finally {
            spec.clearPassword()
            plain.fill('0')
        }
    }

    /** The code is random and long, so it needs no slow computing. */
    fun recovery(name: String, code: String): String = encode(sha("seenly-recovery-v1|$name|${readCode(code)}"))

    fun newCode(random: SecureRandom = SecureRandom()): String =
        (1..CODE_LENGTH).map { CODE_LETTERS[random.nextInt(CODE_LETTERS.length)] }
            .joinToString("").chunked(5).joinToString("-")

    /** Forgives lower case, other dashes and letters that look like digits. */
    fun readCode(typed: String): String = typed.uppercase(Locale.ROOT)
        .replace('O', '0').replace('I', '1').replace('L', '1')
        .filter { it in CODE_LETTERS }

    private fun sha(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
