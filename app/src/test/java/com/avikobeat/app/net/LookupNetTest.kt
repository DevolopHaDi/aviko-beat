package com.avikobeat.app.net

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Collections

// 2.5.2: lookups race the service against the Worker's /proxy/ and keep
// what worked per network.
class LookupNetTest {
    @Before fun clean() = LookupNet.reset()
    @After fun after() = LookupNet.reset()

    private val lrclib = "https://lrclib.net/api/get?artist_name=Adele&track_name=Hello"
    private val json = "{\"id\":1}".toByteArray()

    @Test fun onlyAllowListedHostsGoThroughTheWorker() {
        assertTrue(LookupNet.proxyable(LookupNet.Kind.LYRICS, lrclib))
        assertFalse(LookupNet.proxyable(LookupNet.Kind.LYRICS, "https://example.com/api"))
        assertFalse(LookupNet.proxyable(LookupNet.Kind.LYRICS, "https://lrclib.net.evil.com/api"))
        assertFalse(LookupNet.proxyable(LookupNet.Kind.LYRICS, "https://clashgram.org/v1/lyrics"))
        assertTrue(LookupNet.proxyable(LookupNet.Kind.COVER, "https://is1-ssl.mzstatic.com/image/x.jpg"))
        assertFalse(LookupNet.proxyable(LookupNet.Kind.COVER, "http://itunes.apple.com/search"))
        assertEquals(
            "https://aviko-beat.haduproxy.workers.dev/proxy/lyrics?u=https%3A%2F%2Flrclib.net%2Fapi%2Fget%3Fartist_name%3DAdele%26track_name%3DHello",
            LookupNet.proxied(LookupNet.Kind.LYRICS, lrclib, LookupNet.DEFAULT_PROXY),
        )
    }

    @Test fun filteredDirectLosesToTheWorkerAndTheWinnerIsRemembered() {
        LookupNet.setNetwork("mobile")
        val asked = Collections.synchronizedList(ArrayList<String>())
        val open = { u: String, _: Int, _: Int ->
            asked += u
            if (u.startsWith("https://lrclib.net")) { Thread.sleep(3_000); throw java.io.IOException("filtered") }
            200 to json
        }
        val t0 = System.currentTimeMillis()
        val a = LookupNet.fetch(LookupNet.Kind.LYRICS, lrclib, 1024, 4_000, LookupNet::jsonAnswer, open)
        assertEquals(LookupNet.DEFAULT_PROXY, a.via)
        assertTrue("first valid answer, no waiting for the filtered host", System.currentTimeMillis() - t0 < 2_000)
        assertEquals(LookupNet.DEFAULT_PROXY, LookupNet.winner())
        // Next time on this network the Worker goes first, alone.
        asked.clear()
        val b = LookupNet.fetch(LookupNet.Kind.LYRICS, lrclib, 1024, 4_000, LookupNet::jsonAnswer, open)
        assertEquals(LookupNet.DEFAULT_PROXY, b.via)
        assertEquals(1, asked.size)
        // Another network (a VPN came on) starts with no memory.
        LookupNet.setNetwork("vpn")
        assertEquals(null, LookupNet.winner())
    }

    @Test fun blockPageIsNotAnAnswer() {
        val open = { u: String, _: Int, _: Int ->
            if (u.startsWith("https://lrclib.net")) 200 to "<html>blocked</html>".toByteArray() else { Thread.sleep(200); 200 to json }
        }
        val a = LookupNet.fetch(LookupNet.Kind.LYRICS, lrclib, 1024, 4_000, LookupNet::jsonAnswer, open)
        assertEquals(LookupNet.DEFAULT_PROXY, a.via)
    }

    @Test fun notFoundFromTheServiceIsAnAnswer() {
        val open = { _: String, _: Int, _: Int -> 404 to null }
        assertEquals(404, LookupNet.fetch(LookupNet.Kind.LYRICS, lrclib, 1024, 4_000, LookupNet::jsonOrMissing, open).code)
    }

    @Test fun everyWayDownThrows() {
        val open = { _: String, _: Int, _: Int -> throw java.io.IOException("offline") }
        try {
            LookupNet.fetch(LookupNet.Kind.LYRICS, lrclib, 1024, 1_000, LookupNet::jsonAnswer, open)
            throw AssertionError("expected an IOException")
        } catch (e: java.io.IOException) {
            // expected
        }
    }

    @Test fun otherHostsGoDirectOnly() {
        val asked = Collections.synchronizedList(ArrayList<String>())
        LookupNet.fetch(LookupNet.Kind.COVER, "https://example.com/a.json", 1024, 1_000, LookupNet::jsonAnswer) { u, _, _ -> asked += u; 200 to json }
        assertEquals(listOf("https://example.com/a.json"), asked.toList())
    }

    @Test fun extraProxyFromTheConfig() {
        LookupNet.extraBases = listOf("https://mirror.example.ir/", "http://plain.example")
        assertEquals(listOf(LookupNet.DEFAULT_PROXY, "https://mirror.example.ir"), LookupNet.proxyBases())
    }

    @Test fun imageCheck() {
        assertTrue(LookupNet.imageAnswer(200, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertFalse(LookupNet.imageAnswer(200, "<html>blocked page</html>".toByteArray()))
    }

    // The Myket build reaches only the lookups: never the catalog, the
    // Worker outside /proxy/, jsDelivr, GitHub or Telegram.
    @Test fun myketRefusesCatalogWorkerGithubAndTelegram() {
        for (u in listOf(
            "https://aviko-beat.haduproxy.workers.dev/catalog/catalog.json",
            "https://aviko-beat.haduproxy.workers.dev/catalog/app-config.json",
            "https://other.workers.dev/proxy/lyrics?u=x",
            "https://cdn.jsdelivr.net/gh/DevolopHaDi/aviko-beat@main/catalog/catalog.json",
            "https://raw.githubusercontent.com/DevolopHaDi/aviko-beat/main/catalog/catalog.json",
            "https://api.github.com/repos/DevolopHaDi/aviko-beat/releases/latest",
            "https://github.com/DevolopHaDi/aviko-beat/releases",
            "https://api.telegram.org/bot/getMe",
            "https://t.me/avikobeat",
        )) assertTrue(u, Http.refusedInMyket(u))
        for (u in listOf(
            lrclib,
            LookupNet.proxied(LookupNet.Kind.LYRICS, lrclib, LookupNet.DEFAULT_PROXY),
            "https://itunes.apple.com/search?term=x",
            "https://mytehranmusic.com/wp-json/wp/v2/posts",
        )) assertFalse(u, Http.refusedInMyket(u))
    }

    @Test fun userAgent() {
        assertEquals("AvikoBeat/2.5.2 (https://github.com/DevolopHaDi/aviko-beat)", Http.userAgentFor("2.5.2", "https://github.com"))
        assertFalse("no GitHub link in the Myket build", "github" in Http.userAgentFor("2.5.2", "").lowercase())
    }
}
