package com.seenly.app.data.sync

import com.seenly.app.core.common.AppJson
import com.seenly.app.data.backup.BackupFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Wire format shared with the PC app (web/lib/sync.js); change both together.
 *
 * The pairing code never travels. Both sides derive one key from it and every
 * message is AES-256-GCM encrypted, so nobody else on the network can read or
 * forge a sync.
 */
internal object PcSyncProtocol {
    const val PORT = 4748
    const val CODE_LENGTH = 16
    const val NONCE_BYTES = 12
    const val TAG_BYTES = 16
    const val FIND_NONCE_BYTES = 16
    const val PROOF_BYTES = 16

    private val magic = "SEENLY1".toByteArray()
    private val requestAad = "seenly-sync-request".toByteArray()
    private val responseAad = "seenly-sync-response".toByteArray()
    private val random = SecureRandom()

    /** Accepts any case, spaces or dashes, and the usual O/0 and I/L/1 mix-ups. */
    fun normalize(code: String): String = code.uppercase(java.util.Locale.ROOT)
        .filter { it in '0'..'9' || it in 'A'..'Z' }
        .replace('O', '0')
        .replace('I', '1')
        .replace('L', '1')

    fun isComplete(code: String): Boolean = normalize(code).length == CODE_LENGTH

    fun key(code: String): ByteArray = hmac(normalize(code).toByteArray(), "seenly-sync-v1".toByteArray())

    fun randomBytes(size: Int): ByteArray = ByteArray(size).also(random::nextBytes)

    /** Nonce followed by ciphertext and tag. */
    fun sealRequest(key: ByteArray, request: PcSyncRequest): ByteArray {
        val nonce = randomBytes(NONCE_BYTES)
        val cipher = cipher(Cipher.ENCRYPT_MODE, key, nonce, requestAad)
        return nonce + cipher.doFinal(AppJson.encodeToString(request).toByteArray())
    }

    /** The answer is bound to [request], so an older answer cannot be replayed. */
    @Throws(GeneralSecurityException::class)
    fun openResponse(key: ByteArray, request: ByteArray, response: ByteArray): String {
        if (response.size < NONCE_BYTES + TAG_BYTES) throw GeneralSecurityException("short message")
        val cipher = cipher(
            Cipher.DECRYPT_MODE,
            key,
            response.copyOf(NONCE_BYTES),
            responseAad + request.copyOf(NONCE_BYTES),
        )
        return String(cipher.doFinal(response, NONCE_BYTES, response.size - NONCE_BYTES), Charsets.UTF_8)
    }

    fun findPacket(key: ByteArray, nonce: ByteArray): ByteArray =
        magic + nonce + hmac(key, "find".toByteArray() + nonce).copyOf(PROOF_BYTES)

    fun isFoundProof(key: ByteArray, nonce: ByteArray, answer: ByteArray): Boolean =
        MessageDigest.isEqual(answer, hmac(key, "found".toByteArray() + nonce).copyOf(PROOF_BYTES))

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(data)
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
            updateAAD(aad)
        }
}

@Serializable
internal data class PcSyncRequest(
    val v: Int = 1,
    /** Which PC library [after] belongs to; the PC starts over when it is another one. */
    val pc: String? = null,
    val after: Long = 0,
    val name: String = "",
)

@Serializable
internal data class PcSyncResponse(
    val v: Int,
    val pc: String,
    val name: String = "",
    val seq: Long,
    val more: Boolean = false,
    /** Ids of events the PC saw being played, as opposed to ticked by hand. */
    val played: List<Long> = emptyList(),
    val backup: BackupFile,
)
