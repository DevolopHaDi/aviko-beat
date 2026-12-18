package com.avikobeat.app.catalog

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 2.5.1: the build's own catalog server (NAVA_MIRROR_BASE, where the bot adds
// songs) is the source of truth for the GitHub build: its answer wins even
// when GitHub answers first, and a failed server leaves the old rules.
class OwnMirrorTest {
    private val own = "https://own.example.workers.dev/catalog/catalog.json"
    private val raw = "https://raw.githubusercontent.com/${Mirrors.REPO}/main/catalog/catalog.json"
    private val cdn = "https://cdn.jsdelivr.net/gh/${Mirrors.REPO}@main/catalog/catalog.json"

    private fun race(answers: Map<String, Pair<Long, Int?>>, window: Long = 1_500) = runBlocking {
        Mirrors.raceFreshest(
            answers.keys.toList(), 5_000, window, 300,
            { u -> val (ms, s) = answers.getValue(u); Thread.sleep(ms); s ?: throw java.io.IOException("down") },
            { s, _ -> s },
            fresh = { it == raw || it == own },
            preferred = { it == own },
        ) { a, b -> a > b }
    }

    @Test fun ownServerWinsOverAFasterGitHub() {
        val r = race(mapOf(raw to (10L to 170), own to (300L to 171)))
        assertEquals(171 to own, r)
    }

    @Test fun ownServerWinsEvenWithALowerSerial() {
        val r = race(mapOf(raw to (10L to 175), own to (200L to 3)))
        assertEquals(3 to own, r)
    }

    @Test fun ownServerDownFallsBackToTheHighestSerial() {
        val t0 = System.currentTimeMillis()
        val r = race(mapOf(cdn to (10L to 160), raw to (50L to 170), own to (100L to null)))
        assertEquals(170 to raw, r)
        assertTrue("no wait for the window once the own server failed", System.currentTimeMillis() - t0 < 1_200)
    }

    @Test fun slowOwnServerStillAnswersWithinTheWindow() {
        val r = race(mapOf(raw to (10L to 170), own to (900L to 172)), window = 1_500)
        assertEquals(172 to own, r)
    }

    @Test fun noOwnServerInTestsMeansNothingIsPreferred() {
        assertFalse(Mirrors.isOwnMirror(raw))
        assertFalse(Mirrors.isOwnMirror(own))
    }

    // Songs the bot added ("media/x.mp3") resolve next to the server's catalog.
    @Test fun relativeAudioResolvesAgainstTheServersCatalogFolder() {
        val json = """{"version":1,"serial":171,"items":[{"id":"a-b","title":"B","artist":"A","audioUrl":"media/a-b.mp3"}]}"""
        val c = CatalogJson.parse(json, "https://aviko-beat.haduproxy.workers.dev/catalog/catalog.json")
        assertEquals("https://aviko-beat.haduproxy.workers.dev/catalog/media/a-b.mp3", c.items.single().audioUrl)
    }

    @Test fun localBaseNormalises() {
        assertEquals("https://aviko-beat.haduproxy.workers.dev/", Mirrors.localBase("https://aviko-beat.haduproxy.workers.dev"))
        assertEquals(null, Mirrors.localBase("http://insecure.example"))
    }
}
