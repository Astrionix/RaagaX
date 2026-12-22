package com.music.raaga.data.connect

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/**
 * Finds phones running Raaga on local networks using BitChord's two-path strategy:
 *
 * 1. **One-shot unicast mDNS** (`_raaga._tcp.local` PTR query with the QU bit `0x8000`
 *    sent twice from an ephemeral UDP port on every non-loopback IPv4 interface).
 *    Avoids binding port `5353` (owned by Windows' mDNS service) and avoids Windows
 *    Firewall dropping unsolicited inbound UDP on "Public" hotspot/tether networks.
 * 2. **Default gateway fallback** (reads the OS routing table plus each subnet's `.1`),
 *    since on a phone hotspot or USB tether the phone *is* the gateway.
 */
object ConnectDiscovery {
    private const val MDNS_GROUP = "224.0.0.251"
    private const val MDNS_PORT = 5353
    private const val SERVICE = "${ConnectProtocol.SERVICE_TYPE}.local"
    private const val TYPE_A = 1
    private const val TYPE_PTR = 12
    private const val TYPE_TXT = 16
    private const val TYPE_SRV = 33
    private const val UNICAST_RESPONSE = 0x8000

    data class Found(
        val id: String?,
        val name: String?,
        val host: String,
        val port: Int,
        val via: String, // "mdns" | "gateway" | "remembered"
    )

    fun ipv4Interfaces(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .map { it.hostAddress }
            .filter { !it.startsWith("127.") && !it.startsWith("169.254.") }
            .distinct()
    }.getOrDefault(emptyList())

    fun networkSignature(): String = ipv4Interfaces().sorted().joinToString(",")

    fun browse(waitMs: Long = 1500L): List<Found> {
        val found = LinkedHashMap<String, Found>()
        val query = encodeQuery(SERVICE)
        val group = runCatching { InetAddress.getByName(MDNS_GROUP) }.getOrNull() ?: return emptyList()
        val ifaces = ipv4Interfaces()
        val threads = ifaces.map { ip ->
            Thread {
                val bindAddr = runCatching { InetAddress.getByName(ip) }.getOrNull() ?: return@Thread
                runCatching {
                    DatagramSocket(0, bindAddr).use { socket ->
                        socket.soTimeout = 250
                        val sendPacket = DatagramPacket(query, query.size, group, MDNS_PORT)
                        socket.send(sendPacket)
                        val deadline = System.currentTimeMillis() + waitMs
                        var resent = false
                        val sentAt = System.currentTimeMillis()
                        val buf = ByteArray(4096)
                        while (System.currentTimeMillis() < deadline) {
                            if (!resent && System.currentTimeMillis() - sentAt >= 300L) {
                                resent = true
                                runCatching { socket.send(sendPacket) }
                            }
                            try {
                                val resp = DatagramPacket(buf, buf.size)
                                socket.receive(resp)
                                val slice = resp.data.copyOfRange(resp.offset, resp.offset + resp.length)
                                val entries = parseResponse(slice, resp.address.hostAddress ?: continue)
                                synchronized(found) {
                                    for (entry in entries) {
                                        val key = entry.id ?: "${entry.host}:${entry.port}"
                                        found.putIfAbsent(key, entry)
                                    }
                                }
                            } catch (_: java.net.SocketTimeoutException) {
                                // Keep polling until deadline.
                            }
                        }
                    }
                }
            }.apply { isDaemon = true; start() }
        }
        threads.forEach { runCatching { it.join(waitMs + 500L) } }
        return synchronized(found) { found.values.toList() }
    }

    @Volatile
    private var cachedGateways: Pair<String, List<String>>? = null

    fun gateways(): List<String> {
        val sig = networkSignature()
        cachedGateways?.takeIf { it.first == sig }?.let { return it.second }
        val out = LinkedHashSet<String>()
        val table = runCatching { readRouteTable() }.getOrDefault("")
        val osName = System.getProperty("os.name", "").lowercase()
        out.addAll(parseGateways(table, osName))
        val own = ipv4Interfaces()
        for (addr in own) {
            val parts = addr.split('.')
            if (parts.size == 4) {
                out.add("${parts[0]}.${parts[1]}.${parts[2]}.1")
            }
        }
        out.removeAll(own.toSet())
        val result = out.filter { !it.startsWith("0.") && !it.startsWith("255.") && !it.startsWith("127.") }
        cachedGateways = sig to result
        return result
    }

    fun parseGateways(table: String, osNameLower: String): List<String> {
        val out = LinkedHashSet<String>()
        val isWin = osNameLower.contains("win")
        val isMac = osNameLower.contains("mac")
        for (rawLine in table.lineSequence()) {
            val cols = rawLine.trim().split(Regex("\\s+"))
            val candidate = when {
                isWin && cols.size >= 3 && cols[0] == "0.0.0.0" && cols[1] == "0.0.0.0" -> cols[2]
                isMac && cols.size >= 2 && cols[0] == "default" -> cols[1]
                !isWin && !isMac && cols.size >= 3 && cols[0] == "default" && cols[1] == "via" -> cols[2]
                else -> null
            }
            if (candidate != null && IPV4_REGEX.matches(candidate)) {
                out.add(candidate)
            }
        }
        return out.toList()
    }

    private fun readRouteTable(): String {
        val osName = System.getProperty("os.name", "").lowercase()
        val cmd = when {
            osName.contains("win") -> listOf("route", "print", "-4", "0.0.0.0")
            osName.contains("mac") -> listOf("netstat", "-rn", "-f", "inet")
            else -> listOf("ip", "-4", "route", "show", "default")
        }
        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val finished = proc.waitFor(3, TimeUnit.SECONDS)
        if (!finished) {
            proc.destroyForcibly()
            return ""
        }
        return proc.inputStream.bufferedReader().use { it.readText() }
    }

    // ---- Minimal mDNS wire codec ------------------------------------------------

    fun encodeQuery(name: String): ByteArray {
        val encoded = encodeName(name)
        val buf = ByteBuffer.allocate(12 + encoded.size + 4)
        buf.putShort(4, 1.toShort()) // QDCOUNT = 1
        buf.position(12)
        buf.put(encoded)
        buf.putShort(TYPE_PTR.toShort())
        buf.putShort((UNICAST_RESPONSE or 1).toShort())
        return buf.array()
    }

    private fun encodeName(name: String): ByteArray {
        val parts = name.split('.').filter { it.isNotEmpty() }
        val total = parts.sumOf { 1 + it.toByteArray(Charsets.UTF_8).size } + 1
        val out = ByteArray(total)
        var pos = 0
        for (p in parts) {
            val bytes = p.toByteArray(Charsets.UTF_8)
            out[pos++] = bytes.size.toByte()
            bytes.copyInto(out, pos)
            pos += bytes.size
        }
        out[pos] = 0
        return out
    }

    private data class DnsRecord(val name: String, val type: Int, val dataAt: Int, val dataLen: Int)

    fun parseResponse(packet: ByteArray, fromIp: String): List<Found> = runCatching {
        if (packet.size < 12) return emptyList()
        val buf = ByteBuffer.wrap(packet)
        val flags = buf.getShort(2).toInt() and 0xFFFF
        if ((flags and 0x8000) == 0) return emptyList()
        val qd = buf.getShort(4).toInt() and 0xFFFF
        val an = buf.getShort(6).toInt() and 0xFFFF
        val ns = buf.getShort(8).toInt() and 0xFFFF
        val ar = buf.getShort(10).toInt() and 0xFFFF

        var at = 12
        repeat(qd) {
            at = readName(packet, at).second + 4
        }
        val records = ArrayList<DnsRecord>(an + ns + ar)
        repeat(an + ns + ar) {
            if (at >= packet.size) return@repeat
            val (name, next) = readName(packet, at)
            if (next + 10 > packet.size) return@repeat
            val type = buf.getShort(next).toInt() and 0xFFFF
            val len = buf.getShort(next + 8).toInt() and 0xFFFF
            val dataAt = next + 10
            if (dataAt + len > packet.size) return@repeat
            records += DnsRecord(name.lowercase(), type, dataAt, len)
            at = dataAt + len
        }

        val serviceLower = SERVICE.lowercase()
        val instances = records
            .filter { it.type == TYPE_PTR && it.name == serviceLower }
            .map { readName(packet, it.dataAt).first }

        instances.mapNotNull { instance ->
            val key = instance.lowercase()
            val srv = records.firstOrNull { it.type == TYPE_SRV && it.name == key } ?: return@mapNotNull null
            if (srv.dataLen < 6) return@mapNotNull null
            val port = buf.getShort(srv.dataAt + 4).toInt() and 0xFFFF
            val target = readName(packet, srv.dataAt + 6).first.lowercase()
            val a = records.firstOrNull { it.type == TYPE_A && it.name == target && it.dataLen == 4 }
            val host = if (a != null) {
                (0 until 4).joinToString(".") { (packet[a.dataAt + it].toInt() and 0xFF).toString() }
            } else {
                fromIp
            }
            val txt = records.firstOrNull { it.type == TYPE_TXT && it.name == key }
            val attrs = if (txt != null) parseTxt(packet, txt.dataAt, txt.dataLen) else emptyMap()
            val suffix = ".$SERVICE"
            val shortName = if (instance.endsWith(suffix, ignoreCase = true)) {
                instance.dropLast(suffix.length)
            } else instance
            Found(id = attrs["id"], name = shortName, host = host, port = port, via = "mdns")
        }
    }.getOrDefault(emptyList())

    private fun readName(packet: ByteArray, start: Int, depth: Int = 0): Pair<String, Int> {
        val labels = ArrayList<String>()
        var at = start
        var end = -1
        while (at < packet.size) {
            val len = packet[at].toInt() and 0xFF
            if (len == 0) {
                at += 1
                break
            }
            if ((len and 0xC0) == 0xC0) {
                require(depth <= 10 && at + 1 < packet.size) { "invalid dns pointer" }
                val ptr = ((len and 0x3F) shl 8) or (packet[at + 1].toInt() and 0xFF)
                if (end < 0) end = at + 2
                val rest = readName(packet, ptr, depth + 1).first
                if (rest.isNotEmpty()) labels += rest
                at = -1
                break
            }
            val str = String(packet, at + 1, len, Charsets.UTF_8)
            labels += str
            at += 1 + len
        }
        return labels.joinToString(".") to (if (end >= 0) end else at)
    }

    private fun parseTxt(packet: ByteArray, start: Int, len: Int): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var at = start
        val end = (start + len).coerceAtMost(packet.size)
        while (at < end) {
            val entryLen = packet[at].toInt() and 0xFF
            if (at + 1 + entryLen > end) break
            val entry = String(packet, at + 1, entryLen, Charsets.UTF_8)
            val eq = entry.indexOf('=')
            if (eq > 0) out[entry.substring(0, eq).lowercase()] = entry.substring(eq + 1)
            at += 1 + entryLen
        }
        return out
    }

    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
}
