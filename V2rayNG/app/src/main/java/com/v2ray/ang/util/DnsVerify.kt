package com.v2ray.ang.util

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket

/**
 * Real DNS-chain verification for auto-connect ("自快").
 *
 * The core's measureDelay dials a domain through the outbound, so the node
 * resolves it server-side and a broken client DNS chain still looks healthy
 * (node connected, browser ERR_NAME_NOT_RESOLVED). This instead sends a real
 * DNS query for [host] through the local SOCKS inbound (UDP associate); the
 * core hijacks port 53 to its DNS module, which resolves via the configured
 * DoH servers through the proxy — exactly the path a browser query takes.
 */
object DnsVerify {

    /**
     * @return true when an A-record answer for [host] comes back through the
     * local SOCKS inbound at 127.0.0.1:[socksPort].
     */
    fun verifyViaSocks(
        socksPort: Int,
        username: String?,
        password: String?,
        host: String = "github.com",
        timeoutMs: Int = 6000,
    ): Boolean {
        repeat(2) {
            if (queryOnce(socksPort, username, password, host, timeoutMs)) return true
        }
        return false
    }

    private fun queryOnce(
        socksPort: Int,
        username: String?,
        password: String?,
        host: String,
        timeoutMs: Int,
    ): Boolean {
        var tcp: Socket? = null
        var udp: DatagramSocket? = null
        try {
            tcp = Socket(InetAddress.getByName("127.0.0.1"), socksPort)
            tcp.soTimeout = timeoutMs
            val out = DataOutputStream(tcp.getOutputStream())
            val input = DataInputStream(tcp.getInputStream())

            // SOCKS5 greeting: no-auth, plus user/pass when configured.
            if (username != null && password != null) {
                out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
            } else {
                out.write(byteArrayOf(0x05, 0x01, 0x00))
            }
            out.flush()
            if (input.readUnsignedByte() != 0x05) return false
            when (input.readUnsignedByte()) {
                0x00 -> Unit
                0x02 -> {
                    if (username == null || password == null) return false
                    val u = username.toByteArray(Charsets.UTF_8)
                    val p = password.toByteArray(Charsets.UTF_8)
                    out.write(0x01)
                    out.write(u.size); out.write(u)
                    out.write(p.size); out.write(p)
                    out.flush()
                    if (input.readUnsignedByte() != 0x01) return false
                    if (input.readUnsignedByte() != 0x00) return false
                }
                else -> return false
            }

            // UDP ASSOCIATE with 0.0.0.0:0 (core picks the relay endpoint).
            out.write(byteArrayOf(0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            out.flush()
            if (input.readUnsignedByte() != 0x05) return false
            if (input.readUnsignedByte() != 0x00) return false // REP
            input.readUnsignedByte() // RSV
            val relayAddr: InetAddress = when (input.readUnsignedByte()) {
                0x01 -> {
                    val b = ByteArray(4); input.readFully(b)
                    InetAddress.getByAddress(b)
                }
                0x03 -> {
                    val len = input.readUnsignedByte()
                    val b = ByteArray(len); input.readFully(b)
                    InetAddress.getByName(String(b, Charsets.UTF_8))
                }
                0x04 -> {
                    val b = ByteArray(16); input.readFully(b)
                    InetAddress.getByAddress(b)
                }
                else -> return false
            }
            val relayPort = input.readUnsignedShort()
            val relayHost = if (relayAddr.isAnyLocalAddress) {
                InetAddress.getByName("127.0.0.1")
            } else {
                relayAddr
            }

            // DNS query for A records of host, wrapped in a SOCKS5 UDP header
            // addressed to 1.1.1.1:53 (hijacked by the core to its DNS module).
            val query = buildDnsQuery(host)
            val packet = ByteArray(10 + query.size)
            // RSV(2) FRAG(1) ATYP=IPv4(1) 1.1.1.1 port 53
            packet[3] = 0x01
            packet[4] = 1; packet[5] = 1; packet[6] = 1; packet[7] = 1
            packet[8] = 0; packet[9] = 53
            System.arraycopy(query, 0, packet, 10, query.size)

            udp = DatagramSocket()
            udp.soTimeout = timeoutMs
            udp.send(DatagramPacket(packet, packet.size, relayHost, relayPort))

            val buf = ByteArray(2048)
            val resp = DatagramPacket(buf, buf.size)
            udp.receive(resp)
            // Skip SOCKS5 UDP header: RSV FRAG ATYP + address + port.
            if (resp.length < 10) return false
            var offset = 4
            offset += when (buf[3].toInt()) {
                0x01 -> 4
                0x03 -> 1 + (buf[4].toInt() and 0xFF)
                0x04 -> 16
                else -> return false
            }
            offset += 2 // port
            if (resp.length < offset + 12) return false
            // DNS header: QR bit set, RCODE 0, ANCOUNT > 0.
            val flags = ((buf[offset + 2].toInt() and 0xFF) shl 8) or (buf[offset + 3].toInt() and 0xFF)
            val anCount = ((buf[offset + 6].toInt() and 0xFF) shl 8) or (buf[offset + 7].toInt() and 0xFF)
            return (flags and 0x8000) != 0 && (flags and 0x000F) == 0 && anCount > 0
        } catch (e: Exception) {
            return false
        } finally {
            try { udp?.close() } catch (_: Exception) {}
            try { tcp?.close() } catch (_: Exception) {}
        }
    }

    private fun buildDnsQuery(host: String): ByteArray {
        val labels = host.split('.').filter { it.isNotEmpty() }
        val size = 12 + labels.sumOf { it.length + 1 } + 1 + 4
        val q = ByteArray(size)
        q[0] = 0x53; q[1] = 0x4C // transaction id "SL"
        q[2] = 0x01 // RD
        q[5] = 0x01 // QDCOUNT = 1
        var i = 12
        for (label in labels) {
            q[i++] = label.length.toByte()
            for (c in label) q[i++] = c.code.toByte()
        }
        q[i++] = 0
        q[i++] = 0; q[i++] = 1 // QTYPE A
        q[i++] = 0; q[i] = 1 // QCLASS IN
        return q
    }
}
