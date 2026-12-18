package com.avikobeat.app

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Runs in the Myket variant (CI: testMyketDebugUnitTest --tests MyketBuildTest;
// skipped in the GitHub variant): the build is local-only and its merged
// manifest asks for no network permission.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MyketBuildTest {
    @Test fun myketBuildIsLocalOnlyWithoutNetworkPermission() {
        assumeTrue(BuildConfig.STORE == Flavor.MYKET)
        assertTrue(Flavor.localOnly)
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        @Suppress("DEPRECATION")
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        val asked = info.requestedPermissions.orEmpty().toSet()
        assertFalse("INTERNET in $asked", "android.permission.INTERNET" in asked)
        assertFalse("ACCESS_NETWORK_STATE in $asked", "android.permission.ACCESS_NETWORK_STATE" in asked)
        assertTrue("still reads the phone's songs", asked.any { it.endsWith("READ_MEDIA_AUDIO") || it.endsWith("READ_EXTERNAL_STORAGE") })
        assertTrue(com.avikobeat.app.Nava.remote.value.serial == com.avikobeat.app.catalog.RemoteConfig.Default.serial)
        // 1.5.8: WorkManager (sound analysis) adds no reboot receiver permission either.
        assertFalse("RECEIVE_BOOT_COMPLETED in $asked", "android.permission.RECEIVE_BOOT_COMPLETED" in asked)
        assertTrue("the Myket build measures the songs' sound", com.avikobeat.app.sound.SoundJobs.available)
        // 2.5.1: no receiver left behind for a broadcast the build can not get.
        @Suppress("DEPRECATION")
        val receivers = ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_RECEIVERS)
            .receivers.orEmpty().map { it.name }
        assertFalse("RescheduleReceiver in $receivers", receivers.any { it.endsWith("RescheduleReceiver") })
        assertFalse("DiagnosticsReceiver in $receivers", receivers.any { it.endsWith("DiagnosticsReceiver") })
    }

    // Myket rule (1.5.8): no link to GitHub, the Telegram bot or channel, or
    // any download place other than Myket in the Myket build's text. Every
    // string the app can show, in both languages, is read and checked.
    @Test fun myketTextHasNoOtherDownloadPlaces() {
        assumeTrue(BuildConfig.STORE == Flavor.MYKET)
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val banned = listOf("github.com", "githubusercontent", "t.me/", "telegram.me", "tmpfiles", "cafebazaar", "play.google", "@avikobeat")
        val bad = ArrayList<String>()
        for (locale in listOf("fa", "en")) {
            val conf = android.content.res.Configuration(ctx.resources.configuration).apply { setLocale(java.util.Locale.forLanguageTag(locale)) }
            val res = ctx.createConfigurationContext(conf).resources
            for (f in R.string::class.java.fields) {
                val text = runCatching { res.getString(f.getInt(null)) }.getOrNull() ?: continue
                banned.filter { text.contains(it, ignoreCase = true) }.forEach { bad += "$locale ${f.name}: $it" }
            }
        }
        assertTrue("links to other places in the Myket build: $bad", bad.isEmpty())
        // The only store link the app opens is Myket's.
        assertTrue(com.avikobeat.app.catalog.Store.MYKET_DETAILS.startsWith("myket://") || "myket.ir" in com.avikobeat.app.catalog.Store.MYKET_DETAILS)
        // The URLs the shared code is built from are empty in this build.
        assertEquals("", BuildConfig.GH_WEB)
        assertEquals("", BuildConfig.GH_RAW)
        assertEquals("", BuildConfig.GH_API)
    }

    @Test fun githubBuildHasNoBackgroundWork() {
        assumeTrue(BuildConfig.STORE == "github")
        assertFalse(com.avikobeat.app.sound.SoundJobs.available)
        assertTrue("no WorkManager in the GitHub build", runCatching { Class.forName("androidx.work.WorkManager") }.isFailure)
    }

    @Test fun githubBuildKeepsTheCatalog() {
        assumeTrue(BuildConfig.STORE == "github")
        assertFalse(Flavor.localOnly)
    }
}
