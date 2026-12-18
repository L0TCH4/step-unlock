package app.stepunlock

import android.content.Context
import java.time.LocalDate

/**
 * Blocked apps and domains. Adding applies immediately; removing is queued and applies the next day,
 * so you can't lift a block in a moment of weakness.
 */
object Targets {
    private val DEFAULT_APPS = setOf(
        "com.twitter.android", "com.instagram.android", "com.zhiliaoapp.musically",
        "com.facebook.katana", "com.reddit.frontpage", "com.google.android.youtube",
    )
    private val DEFAULT_DOMAINS = setOf(
        "x.com", "twitter.com", "instagram.com", "tiktok.com", "facebook.com",
        "reddit.com", "redd.it", "youtube.com", "youtu.be",
    )

    private class Snapshot(val day: String, val apps: Set<String>, val domains: List<String>)
    @Volatile private var cache: Snapshot? = null

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("targets", Context.MODE_PRIVATE)
    private fun today() = LocalDate.now().toString()

    @Synchronized
    private fun load(c: Context): Snapshot {
        val t = today()
        cache?.let { if (it.day == t) return it }
        val sp = sp(c)
        var apps: Set<String> = sp.getStringSet("apps", null)?.toSet() ?: DEFAULT_APPS
        var doms: Set<String> = sp.getStringSet("domains", null)?.toSet() ?: DEFAULT_DOMAINS
        val pending = (sp.getStringSet("pending", emptySet()) ?: emptySet()).toMutableSet()
        val iter = pending.iterator()
        while (iter.hasNext()) {
            val parts = iter.next().split("|", limit = 3)
            if (parts.size == 3 && parts[0] < t) {
                if (parts[1] == "a") apps = apps - parts[2] else doms = doms - parts[2]
                iter.remove()
            }
        }
        sp.edit().putStringSet("apps", apps).putStringSet("domains", doms).putStringSet("pending", pending).apply()
        return Snapshot(t, apps, doms.sorted()).also { cache = it }
    }

    fun apps(c: Context): Set<String> = load(c).apps
    fun domains(c: Context): List<String> = load(c).domains

    private fun pending(c: Context, kind: String): Set<String> =
        (sp(c).getStringSet("pending", emptySet()) ?: emptySet())
            .mapNotNull { e -> e.split("|", limit = 3).takeIf { it.size == 3 && it[1] == kind }?.get(2) }
            .toSet()

    fun pendingApps(c: Context) = pending(c, "a")
    fun pendingDomains(c: Context) = pending(c, "d")

    @Synchronized
    private fun edit(c: Context, f: (MutableSet<String>, MutableSet<String>, MutableSet<String>) -> Unit) {
        val s = load(c)
        val a = s.apps.toMutableSet()
        val d = s.domains.toMutableSet()
        val p = (sp(c).getStringSet("pending", emptySet()) ?: emptySet()).toMutableSet()
        f(a, d, p)
        sp(c).edit().putStringSet("apps", a).putStringSet("domains", d).putStringSet("pending", p).apply()
        cache = null
    }

    fun addApp(c: Context, pkg: String) = edit(c) { a, _, p -> a.add(pkg); p.removeAll { it.endsWith("|a|$pkg") } }
    fun addDomain(c: Context, d: String) = edit(c) { _, ds, p -> ds.add(d); p.removeAll { it.endsWith("|d|$d") } }

    fun requestRemoveApp(c: Context, pkg: String) = edit(c) { _, _, p ->
        p.removeAll { it.endsWith("|a|$pkg") }; p.add("${today()}|a|$pkg")
    }
    fun requestRemoveDomain(c: Context, d: String) = edit(c) { _, _, p ->
        p.removeAll { it.endsWith("|d|$d") }; p.add("${today()}|d|$d")
    }
    fun cancelRemoveApp(c: Context, pkg: String) = edit(c) { _, _, p -> p.removeAll { it.endsWith("|a|$pkg") } }
    fun cancelRemoveDomain(c: Context, d: String) = edit(c) { _, _, p -> p.removeAll { it.endsWith("|d|$d") } }

    /** "https://www.Reddit.com/r/x" -> "reddit.com"; null if it doesn't look like a domain. */
    fun normalizeDomain(raw: String): String? {
        val h = raw.trim().lowercase().removePrefix("https://").removePrefix("http://")
            .substringBefore('/').substringBefore('?').substringBefore(':').removePrefix("www.")
        return if (Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+$").matches(h)) h else null
    }
}
