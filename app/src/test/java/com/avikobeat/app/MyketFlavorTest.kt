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

// The Myket build (1.5.7) is a player for the songs on the phone only. Its
// rules are tried here in the GitHub variant through Flavor.overrideLocalOnly;
// MyketBuildTest checks the real Myket variant.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MyketFlavorTest {
    @Before fun localOnly() { Flavor.overrideLocalOnly = true }
    @After fun back() { Flavor.overrideLocalOnly = null }

    @Test fun everyRequestFailsAtOnce() {
        for (u in listOf("https://raw.githubusercontent.com/DevolopHaDi/aviko-beat/main/catalog/index.json", "https://example.com/a.mp3")) {
            try {
                com.avikobeat.app.net.Http.text(u)
                fail("no network in the Myket build: $u")
            } catch (e: com.avikobeat.app.net.Http.LocalOnly) {
                // expected: an IOException, so every caller treats it as "offline"
                assertTrue(e is java.io.IOException)
            }
        }
    }

    @Test fun noCatalogNoRemoteConfigNoDownloads() {
        ApplicationProvider.getApplicationContext<android.app.Application>()
        Nava.catalog.refresh(force = true)
        assertFalse("the catalog is never fetched", Nava.catalog.flow.value.loading)
        assertEquals(null, Nava.catalog.flow.value.catalog)
        Nava.remote.refresh(force = true)
        assertEquals("built-in defaults only", com.avikobeat.app.catalog.RemoteConfig.Default.serial, Nava.remote.value.serial)
        assertFalse(com.avikobeat.app.playback.NetPlayback.mayReadAhead(ApplicationProvider.getApplicationContext()))
        assertFalse(com.avikobeat.app.art.Artwork.isOnline())
    }

    // The Myket manifest drops the network permissions, so even a path this
    // test misses can not reach the network.
    @Test fun myketManifestRemovesTheNetwork() {
        val f = listOf(File("src/myket/AndroidManifest.xml"), File("app/src/myket/AndroidManifest.xml")).first { it.exists() }
        val xml = f.readText()
        for (p in listOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE")) {
            assertTrue("$p removed", Regex("""android:name="$p"\s+tools:node="remove"""").containsMatchIn(xml))
        }
    }

    // Every way out to the network goes through net/Http.kt (which refuses in
    // the Myket build) or the player's http source (replaced in the Myket
    // build). A new path elsewhere fails this test until it is guarded.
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
        assertTrue(Regex("""fun open\([^)]*\)[^{]*\{\s*(//[^\n]*\n\s*)*if \(com\.avikobeat\.app\.Flavor\.localOnly\) throw LocalOnly\(\)""").containsMatchIn(http))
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
