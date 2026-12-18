package com.avikobeat.app

import com.avikobeat.app.catalog.Store
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// 2.5.1: Myket is the only store build; the Cafe Bazaar build is gone.
class StoreTest {
    @Test fun onlyMyketIsAMarket() {
        assertTrue(Store.isMarket(Store.MYKET))
        assertFalse(Store.isMarket(Store.GITHUB))
        assertFalse(Store.isMarket("bazaar"))
    }

    @Test fun noBazaarFlavorOrSources() {
        val gradle = listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.exists() && "productFlavors" in it.readText() }
        assertFalse("no bazaar flavor", Regex("""create\("bazaar"\)""").containsMatchIn(gradle.readText()))
        val src = listOf(File("src"), File("app/src")).first { File(it, "main").exists() }
        assertFalse("no src/bazaar", File(src, "bazaar").exists())
    }
}
