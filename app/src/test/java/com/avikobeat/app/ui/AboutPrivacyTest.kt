package com.avikobeat.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasAnyAncestor
import com.github.takahirom.roborazzi.captureRoboImage
import com.avikobeat.app.AppSettings
import com.avikobeat.app.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

// 2.5.4: "Privacy", "About Aviko Beat" and the "Internet" block are one
// sheet ("درباره و حریم خصوصی"), opened from one row in Settings.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-w360dp-h800dp-port-xhdpi")
class AboutPrivacyTest {
    @get:Rule val rule = createComposeRule()

    @Test fun oneSheetWithPrivacyAndInternet() {
        val res = RuntimeEnvironment.getApplication().resources
        rule.setContent {
            NavaTheme(AppSettings()) {
                Box(Modifier.fillMaxSize().background(Color(0xFF101010))) { AboutContent() }
            }
        }
        val inSheet = hasAnyAncestor(hasTestTag("aboutPrivacy"))
        for (id in listOf(R.string.app_name, R.string.about_privacy, R.string.about_privacy_body, R.string.about_network, R.string.about_network_body)) {
            rule.onNode(hasText(res.getString(id)) and inSheet).assertExists()
        }
        val shots = System.getProperty("shotsDir") ?: "build/shots"
        rule.onRoot().captureRoboImage("$shots/about-privacy.png")
    }

    private fun root(): File = listOf(File("src"), File("app/src")).first { it.isDirectory }

    @Test fun settingsHasOneRowForItAndNoInternetBlock() {
        val src = File(root(), "main/java/com/avikobeat/app/ui/SettingsScreen.kt").readText()
        val screen = src.substring(src.indexOf("fun SettingsScreen("), src.indexOf("fun CatalogRefreshRow("))
        assertTrue(screen.contains("R.string.settings_about_privacy"))
        assertFalse("the Internet text lives in the sheet only", screen.contains("about_network"))
        assertFalse(screen.contains("about_privacy_body"))
        assertTrue("the footer stays", screen.contains("IranFooter("))
    }

    // No hosting provider in anything the person reads (strings of every
    // build and language, the release notes).
    @Test fun noHostingProviderInUserText() {
        val words = listOf("cloudflare", "workers.dev", "jsdelivr", "کلادفلر")
        val files = listOf(File(root(), "main/res"), File(root(), "github/res"), File(root(), "myket/res"))
            .flatMap { d -> d.walkTopDown().filter { it.isFile && it.name == "strings.xml" }.toList() }
        assertTrue(files.size >= 6)
        for (f in files) {
            val t = f.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "").lowercase()
            for (w in words) assertFalse("$w in ${f.path}", w in t)
        }
        val notes = File(root(), "../../docs/release-notes/v${com.avikobeat.app.BuildConfig.VERSION_NAME}.md")
        if (notes.isFile) for (w in words) assertFalse("$w in ${notes.name}", w in notes.readText().lowercase())
    }
}
