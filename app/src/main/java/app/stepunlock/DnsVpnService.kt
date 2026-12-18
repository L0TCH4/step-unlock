package app.stepunlock

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

/**
 * Only DNS traffic (to a fake server) enters the tunnel. Lookups of blocked domains get NXDOMAIN
 * unless the timer is running; everything else is forwarded to the real DNS server.
 */
class DnsVpnService : VpnService() {
    companion object {
        @Volatile var running = false
        const val ACTION_STOP = "app.stepunlock.STOP_VPN"
    }

    private var tun: ParcelFileDescriptor? = null
    private val pool = Executors.newCachedThreadPool()
    private val dnsIp = InetAddress.getByName(Config.VPN_DNS_IP).address
    private val upstream = InetAddress.getByName(Config.UPSTREAM_DNS)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopVpn(); stopSelf(); return START_NOT_STICKY }
        if (!running) startVpn()
        return START_STICKY
    }

    override fun onRevoke() { stopVpn(); super.onRevoke() }
    override fun onDestroy() { stopVpn(); super.onDestroy() }

    private fun startVpn() {
        val pfd = Builder()
            .setSession("StepUnlock")
            .setMtu(1500)
            .addAddress(Config.VPN_CLIENT_IP, 32)
            .addDnsServer(Config.VPN_DNS_IP)
            .addRoute(Config.VPN_DNS_IP, 32)
            .setBlocking(true)
            .establish() ?: return
        tun = pfd
        running = true
        Thread { loop(pfd) }.start()
    }

    private fun stopVpn() {
        running = false
        try { tun?.close() } catch (_: IOException) { }
        tun = null
    }

    private fun loop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buf = ByteArray(32767)
        try {
            while (running) {
                val n = input.read(buf)
                if (n < 0) break
                val q = Dns.parseQuery(buf, n, dnsIp) ?: continue
                val (name, qEnd) = Dns.question(q.payload) ?: continue
                val watched = Config.hostMatches(name, Targets.domains(this))
                val blocked = Config.hostMatches(name, Config.DOH_HOSTS) ||
                    (watched && !Wallet.canScroll(this))
                if (blocked) {
                    write(output, Dns.buildPacket(q, Dns.nxdomain(q.payload, qEnd)))
                } else {
                    pool.execute { forward(q, watched, output) }
                }
            }
        } catch (_: IOException) { }
        running = false
    }

    private fun forward(q: DnsQuery, watched: Boolean, output: FileOutputStream) {
        try {
            DatagramSocket().use { s ->
                protect(s) // keep this socket outside the VPN
                s.soTimeout = 3000
                s.send(DatagramPacket(q.payload, q.payload.size, upstream, 53))
                val r = ByteArray(4096)
                val p = DatagramPacket(r, r.size)
                s.receive(p)
                val resp = r.copyOf(p.length)
                if (watched) Dns.shortenTtl(resp, Config.SHORT_TTL)
                write(output, Dns.buildPacket(q, resp))
            }
        } catch (_: IOException) { }
    }

    private fun write(out: FileOutputStream, pkt: ByteArray) {
        synchronized(out) { try { out.write(pkt) } catch (_: IOException) { } }
    }
}
