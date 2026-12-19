package com.avikobeat.app.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

// 2.5.2: the cover and lyrics lookups, made to work on Iranian domestic
// internet (where lrclib.net and the Western cover services are often
// filtered or slow) and behind a VPN alike. Each request goes out two ways
// at once: straight to the service, and through our Cloudflare Worker's
// /proxy/lyrics or /proxy/cover (a fixed list of upstream hosts, see
// worker/worker.js). The first valid answer wins. Which way won is kept per
// network (Wi-Fi, mobile data, a VPN), so the next request on that network
// starts that way and gives the other a short head start only.
// Only these lookups use the Worker this way; the Myket build reaches
// nothing else on it (Http.refusedInMyket).
// More proxy bases can be added from app-config.json ("lookupProxies") in
// the GitHub build without a new release; the Myket build has no remote
// config and uses the built-in one.
object LookupNet {
    enum class Kind(val path: String) { LYRICS("lyrics"), COVER("cover") }

    const val DEFAULT_PROXY = "https://aviko-beat.haduproxy.workers.dev"
    const val DIRECT = "direct"

    // How long the remembered way goes alone before the other starts too.
    const val HEAD_START_MS = 900L

    // Upstream hosts the Worker accepts per kind (the same list as
    // worker/worker.js); anything else goes direct only.
    private val PROXY_HOSTS = mapOf(
        Kind.LYRICS to listOf("lrclib.net"),
        Kind.COVER to listOf(
            "itunes.apple.com", "mzstatic.com", "api.deezer.com", "dzcdn.net", "musicbrainz.org", "coverartarchive.org", "archive.org",
            "wsrv.nl", "open.spotify.com", "scdn.co", "spotifycdn.com", "mytehranmusic.com", "upmusics.com", "melovaz.ir",
        ),
    )

    @Volatile var extraBases: List<String> = emptyList()
        set(v) { field = v.map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") && it.length > 8 }.distinct().take(4) }

    // Off in Robolectric tests (NavaApp), so they never reach the Worker.
    @Volatile var enabled: Boolean = true

    fun proxyBases(): List<String> = (listOf(DEFAULT_PROXY) + extraBases).distinct()

    fun proxyHosts(): Set<String> = proxyBases().map { it.substringAfter("://").substringBefore('/').substringBefore(':').lowercase() }.toSet()

    private fun hostOf(url: String) = url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore(':').lowercase()

    fun proxyable(kind: Kind, url: String): Boolean {
        if (!url.startsWith("https://")) return false
        val h = hostOf(url)
        return PROXY_HOSTS.getValue(kind).any { h == it || h.endsWith(".$it") }
    }

    fun proxied(kind: Kind, url: String, base: String): String =
        "$base/proxy/${kind.path}?u=" + URLEncoder.encode(url, "UTF-8")

    // ---- the network we are on, and which way worked on it ----

    @Volatile var networkKey: String = "start"
        private set
    private val winners = ConcurrentHashMap<String, String>()
    private val changesState = MutableStateFlow(0)

    // Goes up when the network changes (Wi-Fi, data, a VPN on or off):
    // lookups that failed are worth asking again.
    val changes: StateFlow<Int> = changesState.asStateFlow()

    fun winner(): String? = winners[networkKey]

    @androidx.annotation.VisibleForTesting
    fun setNetwork(key: String) {
        if (key == networkKey) return
        networkKey = key
        changesState.value = changesState.value + 1
    }

    @androidx.annotation.VisibleForTesting
    fun reset() {
        winners.clear()
        networkKey = "start"
        extraBases = emptyList()
        enabled = true
    }

    fun init(context: Context) {
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    setNetwork("${network.networkHandle}:${if (vpn) "vpn" else if (wifi) "wifi" else "other"}")
                }

                override fun onLost(network: Network) = setNetwork("none")
            })
        }
    }

    // ---- the race ----

    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "lookup").apply { isDaemon = true } }

    class Answer(val code: Int, val body: ByteArray?, val via: String)

    // A valid answer ends the race; anything else (a block page, a server
    // error, a failed connection) waits for the other way.
    fun fetch(
        kind: Kind,
        url: String,
        max: Int,
        timeoutMs: Long = 4_000,
        valid: (Int, ByteArray?) -> Boolean,
        open: (String, Int, Int) -> Pair<Int, ByteArray?> = { u, c, r -> Http.fetch(u, max, c, r) },
    ): Answer {
        val ways = buildList {
            add(DIRECT)
            if (enabled && proxyable(kind, url)) addAll(proxyBases())
        }
        val first = winner()?.takeIf { it in ways }
        val ordered = if (first != null) listOf(first) + ways.filter { it != first } else ways
        val net = networkKey
        val cs = ExecutorCompletionService<Answer>(pool)
        val futures = ArrayList<Future<Answer>>()
        val connectMs = timeoutMs.toInt().coerceAtMost(4_000)
        val readMs = timeoutMs.toInt().coerceAtMost(4_000)
        fun start(way: String) {
            futures += cs.submit(
                java.util.concurrent.Callable {
                    val target = if (way == DIRECT) url else proxied(kind, url, way)
                    val (code, body) = open(target, connectMs, readMs)
                    Answer(code, body, way)
                },
            )
        }
        val deadline = System.currentTimeMillis() + timeoutMs + HEAD_START_MS + 500
        var started = 0
        // With a remembered way: it alone first, the rest after the head start.
        if (first != null) { start(ordered[0]); started = 1 } else { ordered.forEach(::start); started = ordered.size }
        val headStartEnds = System.currentTimeMillis() + HEAD_START_MS
        var done = 0
        var lastError: Exception? = null
        var lastInvalid: Answer? = null
        try {
            while (done < started || started < ordered.size) {
                val now = System.currentTimeMillis()
                if (now >= deadline) break
                if (started < ordered.size && (now >= headStartEnds || done == started)) {
                    ordered.drop(started).forEach(::start)
                    started = ordered.size
                    continue
                }
                val wait = if (started < ordered.size) (headStartEnds - now).coerceAtLeast(1) else deadline - now
                val f = cs.poll(wait, TimeUnit.MILLISECONDS) ?: continue
                done++
                val a = try { f.get() } catch (e: java.util.concurrent.ExecutionException) {
                    lastError = (e.cause as? Exception) ?: e
                    continue
                }
                if (valid(a.code, a.body)) {
                    winners[net] = a.via
                    return a
                }
                lastInvalid = a
            }
        } finally {
            futures.forEach { it.cancel(true) }
        }
        lastInvalid?.let { return it }
        throw (lastError as? IOException) ?: IOException("lookup failed: ${lastError?.message ?: "timeout"}")
    }

    // ---- what counts as an answer ----

    fun jsonAnswer(code: Int, body: ByteArray?): Boolean =
        code in 200..299 && body != null && body.firstOrNull { it > ' '.code.toByte() }?.let { it == '{'.code.toByte() || it == '['.code.toByte() } == true

    // A JSON answer, or a clean "not found" from the service itself.
    fun jsonOrMissing(code: Int, body: ByteArray?): Boolean = code == 404 || jsonAnswer(code, body)

    fun imageAnswer(code: Int, body: ByteArray?): Boolean {
        if (code !in 200..299 || body == null || body.size < 12) return false
        val b = body
        val jpeg = b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()
        val png = b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte()
        val webp = b[0] == 'R'.code.toByte() && b[1] == 'I'.code.toByte() && b[8] == 'W'.code.toByte() && b[9] == 'E'.code.toByte()
        val gif = b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte()
        return jpeg || png || webp || gif
    }

    // Text through the race, for the cover sources' JSON searches.
    fun text(kind: Kind, url: String, max: Int = 1024 * 1024, timeoutMs: Long = 3_500): String {
        val a = fetch(kind, url, max, timeoutMs, ::jsonAnswer)
        if (!jsonAnswer(a.code, a.body)) throw IOException("HTTP ${a.code} $url")
        return String(a.body!!, Charsets.UTF_8)
    }
}
