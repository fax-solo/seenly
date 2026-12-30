package com.seenly.app.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

/** Values produced by web/lib/sync.js; web/test/seenly.test.js checks the same ones. */
class PcSyncProtocolTest {

    private val key = PcSyncProtocol.key("ABCD-EFGH-JKMN-PQRS")
    private val nonce = ByteArray(16) { 7 }

    @Test
    fun `matches the PC app`() {
        assertEquals("9ca7e2b7d0a1a441b79d43a76c473b49692cdcc15887398ed87a2f253d931d88", key.hex())
        assertEquals(
            "5345454e4c5931070707070707070707070707070707076488aaa780313af3b68e89f5b917ea9a",
            PcSyncProtocol.findPacket(key, nonce).hex(),
        )
        assertTrue(PcSyncProtocol.isFoundProof(key, nonce, "450ed320271aa379d9d58829daadea25".bytes()))
        assertFalse(PcSyncProtocol.isFoundProof(key, nonce, ByteArray(16)))
    }

    @Test
    fun `opens an answer only for the request it belongs to`() {
        val answer = ("c872f2bdb5931ffcaecd5a4912ce4f187525f309e2da8874d939e8885656296237" +
            "8d50e422341d7c431d5b7e036757e45a52b7959c345b").bytes()
        assertEquals("""{"v":1,"name":"حاسوب"}""", PcSyncProtocol.openResponse(key, ByteArray(12) { 9 }, answer))
        assertThrows(GeneralSecurityException::class.java) {
            PcSyncProtocol.openResponse(key, ByteArray(12) { 8 }, answer)
        }
    }

    @Test
    fun `forgives how the code is typed`() {
        assertEquals("ABCD0123EFGH1145", PcSyncProtocol.normalize("abcd o123-efgh il45"))
        assertTrue(PcSyncProtocol.isComplete("abcd efgh jkmn pqrs"))
        assertFalse(PcSyncProtocol.isComplete("abcd"))
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun String.bytes() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
