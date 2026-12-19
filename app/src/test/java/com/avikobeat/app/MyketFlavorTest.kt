package com.avikobeat.app

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

// The Myket build is a player for the songs on the phone. Since 2.5.2 (owner)
// it goes online only to look up covers and lyrics; the catalog, the remote
// config, updates and downloads stay out. Its rules are tried here in the
// GitHub variant through Flavor.overrideLocalOnly; MyketBuildTest checks the
// real Myket variant.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MyketFlavorTest {
    @Before fun localOnly() { Flavor.overrideLocalOnly = true }
    @After fun back() { Flavor.overrideLocalOnly = null }

    // Every request for our catalog servers, GitHub or Telegram fails at
    // once; the cover and lyrics lookups are allowed.
    @Test fun catalogServersRefusedLookupsAllowed() {
        for (u in listOf(
            "https://raw.githubusercontent.com/DevolopHaDi/aviko-beat/main/catalog/index.json",
            "https://cdn.jsdelivr.net/gh/DevolopHaDi/aviko-beat@main/catalog/catalog.json",
            com.avikobeat.app.net.LookupNet.DEFAULT_PROXY + "/catalog/catalog.json",
            com.avikobeat.app.net.LookupNet.DEFAULT_PROXY + "/catalog/app-config.json",
            "https://api.telegram.org/bot/getMe",
        )) {
            try {
                com.avikobeat.app.net.Http.text(u)
                fail("not reachable from the Myket build: $u")
            } catch (e: com.avikobeat.app.net.Http.LocalOnly) {
                // expected: an IOException, so every caller treats it as "offline"
                assertTrue(e is java.io.IOException)
            }
        }
        for (url in com.avikobeat.app.catalog.Mirrors.CATALOG_URLS + com.avikobeat.app.catalog.Mirrors.CONFIG_URLS + com.avikobeat.app.catalog.Mirrors.COVER_INDEX_URLS) {
            assertTrue("catalog url reachable from the Myket build: $url", com.avikobeat.app.net.Http.refusedInMyket(url))
        }
        assertFalse(com.avikobeat.app.net.Http.refusedInMyket("https://lrclib.net/api/get?artist_name=a&track_name=b"))
        assertFalse(com.avikobeat.app.net.Http.refusedInMyket("https://itunes.apple.com/search?term=a"))
    }

    @Test fun noCatalogNoRemoteConfigNoDownloads() {
        ApplicationProvider.getApplicationContext<android.app.Application>()
        Nava.catalog.refresh(force = true)
        assertFalse("the catalog is never fetched", Nava.catalog.flow.value.loading)
        assertEquals(null, Nava.catalog.flow.value.catalog)
        Nava.remote.refresh(force = true)
        assertEquals("built-in defaults only", com.avikobeat.app.catalog.RemoteConfig.Default.serial, Nava.remote.value.serial)
        assertFalse(com.avikobeat.app.playback.NetPlayback.mayReadAhead(ApplicationProvider.getApplicationContext()))
        // Covers: no catalog and no community index (both on our catalog servers).
        for (name in listOf("catalog", "index", "spotify-link")) assertFalse(name, com.avikobeat.app.art.CoverFinder.usable(name))
        for (name in listOf("itunes", "deezer", "musicbrainz", "spotify")) assertTrue(name, com.avikobeat.app.art.CoverFinder.usable(name))
    }

    // The Myket manifest keeps the network permissions (2.5.2) and drops
    // only the reboot permission.
    @Test fun myketManifestKeepsTheNetwork() {
        val f = listOf(File("src/myket/AndroidManifest.xml"), File("app/src/myket/AndroidManifest.xml")).first { it.exists() }
        val xml = f.readText()
        for (p in listOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE")) {
            assertFalse("$p kept", Regex("""android:name="$p"\s+tools:node="remove"""").containsMatchIn(xml))
        }
        assertTrue(Regex("""android:name="android.permission.RECEIVE_BOOT_COMPLETED"\s+tools:node="remove"""").containsMatchIn(xml))
    }

    // Every way out to the network goes through net/Http.kt (which refuses
    // the catalog servers in the Myket build) or the player's http source
    // (replaced in the Myket build). A new path elsewhere fails this test.
    @Test fun noOtherNetworkPathInTheSources() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val allowed = mapOf(
            "openConnection(" to setOf("net/Http.kt"),
            "DefaultHttpDataSource" to setOf("playback/PlaybackService.kt"),
            "java.net.Socket" to emptySet(),
            "OkHttpClient" to emptySet(),
        )
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val rel = f.relativeTo(File(root, "com/avikobeat/app")).invariantSeparatorsPath
            val text = f.readText()
            for ((needle, ok) in allowed) {
                if (needle in text && rel !in ok) fail("$needle in $rel: route it through net/Http.kt or guard it with Flavor.localOnly")
            }
        }
        val http = File(root, "com/avikobeat/app/net/Http.kt").readText()
        assertTrue(Regex("""fun open\([^)]*\)[^{]*\{\s*(//[^\n]*\n\s*)*if \(com\.avikobeat\.app\.Flavor\.localOnly && refusedInMyket\(url\)\) throw LocalOnly\(\)""").containsMatchIn(http))
        val service = File(root, "com/avikobeat/app/playback/PlaybackService.kt").readText()
        assertTrue("the player has no http source in the Myket build", "if (com.avikobeat.app.Flavor.localOnly) androidx.media3.datasource.DefaultDataSource.Factory(this, OfflineDataSource.Factory())" in service)
    }

    @Test fun offlineSourceRefusesTheNetwork() {
        val ds = com.avikobeat.app.playback.OfflineDataSource.Factory().createDataSource()
        try {
            ds.open(androidx.media3.datasource.DataSpec(android.net.Uri.parse("https://example.com/a.mp3")))
            fail("opened a url")
        } catch (e: java.io.IOException) {
            // expected
        }
    }
}
