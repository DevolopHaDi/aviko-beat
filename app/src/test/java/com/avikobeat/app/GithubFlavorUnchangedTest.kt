package com.avikobeat.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// 1.5.7 changes the Myket build only: the local mixes are its Home, and the
// GitHub build shows none of them and does not even make them.
class GithubFlavorUnchangedTest {
    private val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
    private fun src(rel: String) = File(root, "com/avikobeat/app/$rel").readText()

    @Test fun libraryHasNoMixShelf() {
        assertFalse("the GitHub Library has no mixes shelf", "LocalMix" in src("ui/LibraryScreen.kt"))
    }

    @Test fun mixesAreOnlyMadeInTheMyketBuild() {
        val vm = src("ui/MainViewModel.kt")
        assertTrue(
            "localMixes returns nothing unless Flavor.localOnly",
            "if (!com.avikobeat.app.Flavor.localOnly || lib.songs.isEmpty()) emptyList()" in vm,
        )
    }

    @Test fun mixHomeAndLocalSearchOnlyBehindTheFlavor() {
        val main = src("ui/MainScreen.kt")
        for (needle in listOf("LocalHomeScreen(", "LocalSearchScreen(")) {
            val at = main.indexOf(needle)
            if (at < 0) continue
            val line = main.substring(main.lastIndexOf('\n', at) + 1, main.indexOf('\n', at).let { if (it < 0) main.length else it })
            val before = main.substring(maxOf(0, at - 400), at)
            assertTrue("$needle is reached only when Flavor.localOnly: $line", "localOnly" in line || "localOnly" in before)
        }
    }
}
