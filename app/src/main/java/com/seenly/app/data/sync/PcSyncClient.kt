package com.seenly.app.data.sync

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException

/** Blocking socket calls to the PC app. Call from an IO dispatcher. */
internal class PcSyncClient(private val port: Int = PcSyncProtocol.PORT) {

    /** The PC closed the connection without a word: the code does not match. */
    class Refused : IOException("refused")

    fun exchange(host: String, key: ByteArray, request: PcSyncRequest): String {
        val sealed = PcSyncProtocol.sealRequest(key, request)
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = READ_TIMEOUT_MS
            val frame = java.nio.ByteBuffer.allocate(4 + sealed.size).putInt(sealed.size).put(sealed).array()
            socket.getOutputStream().apply { write(frame); flush() }
            val input = DataInputStream(socket.getInputStream())
            val length = try {
                input.readInt()
            } catch (_: EOFException) {
                throw Refused()
            }
            if (length !in 28..MAX_RESPONSE_BYTES) throw IOException("bad length")
            val answer = ByteArray(length).also(input::readFully)
            return PcSyncProtocol.openResponse(key, sealed, answer)
        }
    }

    /** Asks the local network which computer knows this code. */
    fun find(key: ByteArray): String? = DatagramSocket().use { socket ->
        socket.broadcast = true
        socket.soTimeout = FIND_WAIT_MS
        val nonce = PcSyncProtocol.randomBytes(PcSyncProtocol.FIND_NONCE_BYTES)
        val packet = PcSyncProtocol.findPacket(key, nonce)
        repeat(FIND_ATTEMPTS) {
            for (address in broadcastAddresses()) {
                // One unusable interface (VPN, mobile data) must not stop the others.
                runCatching { socket.send(DatagramPacket(packet, packet.size, address, port)) }
            }
            val until = System.nanoTime() + FIND_WAIT_MS * 1_000_000L
            while (System.nanoTime() < until) {
                val answer = DatagramPacket(ByteArray(64), 64)
                try {
                    socket.receive(answer)
                } catch (_: SocketTimeoutException) {
                    break
                }
                if (PcSyncProtocol.isFoundProof(key, nonce, answer.data.copyOf(answer.length))) {
                    return answer.address.hostAddress
                }
            }
        }
        null
    }

    private fun broadcastAddresses(): Set<InetAddress> {
        val own = runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses.asSequence() }
                .mapNotNull { it.broadcast }
                .toSet()
        }.getOrDefault(emptySet())
        return own + InetAddress.getByAddress(ByteArray(4) { -1 })
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 2_500
        const val READ_TIMEOUT_MS = 15_000
        const val FIND_WAIT_MS = 900
        const val FIND_ATTEMPTS = 3
        const val MAX_RESPONSE_BYTES = 64 * 1024 * 1024
    }
}
