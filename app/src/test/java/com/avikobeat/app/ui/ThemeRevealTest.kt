package com.avikobeat.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.createComposeRule
import com.avikobeat.app.AppSettings
import com.avikobeat.app.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.hypot

// 2.5.4: the light/dark reveal. The tap-origin math, the cover radius, when
// it animates at all, and the reduced-motion path (an instant switch).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-port-xhdpi")
class ThemeRevealTest {
    @get:Rule val rule = createComposeRule()

    private val a04 = Size(720f, 1600f)

    @Test fun originIsTheTapInsideTheRoot() {
        // The root starts below nothing (edge to edge): the tap is the origin.
        assertEquals(Offset(600f, 1200f), ThemeReveal.origin(Offset(600f, 1200f), Offset.Zero, a04))
        // A root moved on the screen (a window inset, split screen): moved back.
        assertEquals(Offset(560f, 1100f), ThemeReveal.origin(Offset(600f, 1200f), Offset(40f, 100f), a04))
        // Outside the root (a sheet over the navigation bar): kept on its edge.
        assertEquals(Offset(720f, 1600f), ThemeReveal.origin(Offset(900f, 1700f), Offset.Zero, a04))
        assertEquals(Offset(0f, 0f), ThemeReveal.origin(Offset(-5f, -9f), Offset.Zero, a04))
        // No tap ("follow the phone", a change by the phone): the middle.
        assertEquals(Offset(360f, 800f), ThemeReveal.origin(null, Offset(40f, 100f), a04))
    }

    @Test fun radiusReachesTheFarthestCorner() {
        assertEquals(hypot(720f, 1600f), ThemeReveal.coverRadius(Offset.Zero, a04), 0.01f)
        assertEquals(hypot(720f, 1600f), ThemeReveal.coverRadius(Offset(720f, 1600f), a04), 0.01f)
        assertEquals(hypot(360f, 800f), ThemeReveal.coverRadius(Offset(360f, 800f), a04), 0.01f)
        // From the bottom right quarter the top left corner is the one to cover.
        assertEquals(hypot(600f, 1200f), ThemeReveal.coverRadius(Offset(600f, 1200f), a04), 0.01f)
    }

    @Test fun whenToAnimate() {
        assertEquals(ThemeReveal.Mode.NONE, ThemeReveal.mode(changed = false, reduceMotion = false, onScreen = true))
        assertEquals(ThemeReveal.Mode.REVEAL, ThemeReveal.mode(changed = true, reduceMotion = false, onScreen = true))
        // Reduced motion: instant.
        assertEquals(ThemeReveal.Mode.INSTANT, ThemeReveal.mode(changed = true, reduceMotion = true, onScreen = true))
        // Changed by the phone while the app is in the background: instant.
        assertEquals(ThemeReveal.Mode.INSTANT, ThemeReveal.mode(changed = true, reduceMotion = false, onScreen = false))
        assertTrue(ThemeReveal.DURATION_MS in 400..500)
    }

    @Test fun tapRequestIsUsedOnceAndCenterForFollowThePhone() {
        ThemeReveal.take()
        ThemeReveal.noteTap(Offset(100f, 200f), nowMs = 1_000)
        ThemeReveal.requestFromApp(fromCenter = false, nowMs = 1_200)
        assertEquals(Offset(100f, 200f), ThemeReveal.take(nowMs = 1_300)?.originOnScreen)
        assertNull("used once", ThemeReveal.take(nowMs = 1_400))
        ThemeReveal.noteTap(Offset(100f, 200f), nowMs = 2_000)
        ThemeReveal.requestFromApp(fromCenter = true, nowMs = 2_100)
        val r = ThemeReveal.take(nowMs = 2_200)
        assertTrue(r != null && r.originOnScreen == null)
        // An old tap is not used.
        ThemeReveal.noteTap(Offset(1f, 1f), nowMs = 0)
        ThemeReveal.requestFromApp(fromCenter = false, nowMs = 10_000)
        assertNull(ThemeReveal.take(nowMs = 10_001)?.originOnScreen)
        // An old request is not used.
        ThemeReveal.requestFromApp(fromCenter = true, nowMs = 0)
        assertNull(ThemeReveal.take(nowMs = 60_000))
    }

    // Reduced motion: the new colors are on the very next frame, with no
    // animation running and nothing captured.
    @Test fun reducedMotionSwitchesAtOnce() {
        var dark by mutableStateOf(true)
        var shown: Boolean? = null
        var background = androidx.compose.ui.graphics.Color.Unspecified
        rule.setContent {
            ThemeRevealHost(wantDark = dark, reduceMotion = true, onScreen = { true }) { d ->
                shown = d
                NavaTheme(AppSettings(theme = if (d) ThemeMode.DARK else ThemeMode.LIGHT), d) {
                    background = MaterialTheme.colorScheme.background
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        rule.waitForIdle()
        assertEquals(true, shown)
        val darkBackground = background
        ThemeReveal.noteTap(Offset(10f, 10f))
        ThemeReveal.requestFromApp(fromCenter = false)
        val start = rule.mainClock.currentTime
        dark = false
        rule.waitForIdle()
        assertEquals(false, shown)
        // At once: no 450 ms animation ran on the test clock.
        assertTrue(rule.mainClock.currentTime - start < ThemeReveal.DURATION_MS)
        assertTrue(background != darkBackground)
    }
}
