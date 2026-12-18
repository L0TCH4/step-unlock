package app.stepunlock

object Config {
    const val STEPS_PER_BLOCK = 100
    const val SECONDS_PER_BLOCK = 60       // 100 steps = 1 minute
    const val MAX_BALANCE_SECONDS = 3600   // most you can store at once: 60 minutes (no daily earning cap)

    // --- DNS VPN ---
    const val VPN_CLIENT_IP = "10.111.222.1"
    const val VPN_DNS_IP = "10.111.222.2"      // fake DNS server; only traffic to it enters the tunnel
    const val UPSTREAM_DNS = "1.1.1.1"
    const val SHORT_TTL = 10                   // seconds; makes apps re-ask often so a block takes effect quickly

    // Always refused so browsers can't bypass system DNS (DoH). Firefox turns DoH off when
    // use-application-dns.net doesn't resolve.
    val DOH_HOSTS = listOf(
        "use-application-dns.net", "mozilla.cloudflare-dns.com", "cloudflare-dns.com",
        "dns.google", "dns.quad9.net", "dns.nextdns.io", "doh.opendns.com",
    )

    fun hostMatches(host: String, domains: List<String>): Boolean {
        val h = host.trim().lowercase().trimEnd('.')
        return domains.any { h == it || h.endsWith(".$it") }
    }
}

