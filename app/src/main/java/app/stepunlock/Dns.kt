package app.stepunlock

class DnsQuery(val srcIp: ByteArray, val dstIp: ByteArray, val srcPort: Int, val payload: ByteArray)

object Dns {
    private fun u16(b: ByteArray, o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
    private fun put16(b: ByteArray, o: Int, v: Int) { b[o] = (v shr 8).toByte(); b[o + 1] = v.toByte() }

    /** Extracts the DNS payload of an IPv4/UDP packet addressed to [dnsIp]:53. */
    fun parseQuery(buf: ByteArray, n: Int, dnsIp: ByteArray): DnsQuery? {
        if (n < 28 || (buf[0].toInt() shr 4) != 4) return null
        val ihl = (buf[0].toInt() and 0x0F) * 4
        if (buf[9].toInt() != 17 || n < ihl + 8) return null
        val dst = buf.copyOfRange(16, 20)
        if (!dst.contentEquals(dnsIp) || u16(buf, ihl + 2) != 53) return null
        val len = minOf(u16(buf, ihl + 4) - 8, n - ihl - 8)
        if (len < 12) return null
        return DnsQuery(buf.copyOfRange(12, 16), dst, u16(buf, ihl), buf.copyOfRange(ihl + 8, ihl + 8 + len))
    }

    /** First question: (lowercase name, offset just after the question). */
    fun question(p: ByteArray): Pair<String, Int>? {
        var o = 12
        val sb = StringBuilder()
        while (true) {
            if (o >= p.size) return null
            val l = p[o].toInt() and 0xFF
            if (l == 0) { o++; break }
            if ((l and 0xC0) != 0 || o + 1 + l > p.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(p, o + 1, l, Charsets.ISO_8859_1))
            o += 1 + l
        }
        if (o + 4 > p.size) return null
        return sb.toString().lowercase() to o + 4
    }

    /** NXDOMAIN reply to [q] (question ends at [qEnd]). */
    fun nxdomain(q: ByteArray, qEnd: Int): ByteArray {
        val r = q.copyOf(qEnd)
        put16(r, 2, 0x8000 or (u16(q, 2) and 0x7900) or 0x0080 or 3)
        put16(r, 4, 1)
        for (i in 6..11) r[i] = 0
        return r
    }

    /** Sets every answer TTL to [ttl] seconds (in place). */
    fun shortenTtl(r: ByteArray, ttl: Int) {
        try {
            var o = 12
            repeat(u16(r, 4)) { o = skipName(r, o) + 4 }
            repeat(u16(r, 6) + u16(r, 8) + u16(r, 10)) {
                o = skipName(r, o)
                if (u16(r, o) != 41) { // 41 = EDNS OPT, its "TTL" holds flags
                    r[o + 4] = 0; r[o + 5] = 0; r[o + 6] = 0; r[o + 7] = ttl.toByte()
                }
                o += 10 + u16(r, o + 8)
            }
        } catch (_: IndexOutOfBoundsException) { }
    }

    private fun skipName(r: ByteArray, start: Int): Int {
        var p = start
        while (true) {
            val l = r[p].toInt() and 0xFF
            if (l == 0) return p + 1
            if ((l and 0xC0) == 0xC0) return p + 2
            p += 1 + l
        }
    }

    /** Wraps a DNS reply into an IPv4/UDP packet back to the asker. */
    fun buildPacket(q: DnsQuery, dns: ByteArray): ByteArray {
        val total = 28 + dns.size
        val b = ByteArray(total)
        b[0] = 0x45; b[8] = 64; b[9] = 17
        put16(b, 2, total)
        q.dstIp.copyInto(b, 12); q.srcIp.copyInto(b, 16)
        var sum = 0
        for (i in 0 until 20 step 2) sum += u16(b, i)
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        put16(b, 10, sum.inv() and 0xFFFF)
        put16(b, 20, 53); put16(b, 22, q.srcPort); put16(b, 24, 8 + dns.size) // UDP checksum 0 = none
        dns.copyInto(b, 28)
        return b
    }
}
