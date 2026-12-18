package com.avikobeat.app.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// CI ignores the owner's emergency stop and maintenance in debug and
// benchmark builds only; a release build still honours both.
class RemoteStopTest {
    private val stopped = RemoteConfigJson.parse(
        """
        {"schema": 1, "serial": 12,
         "maintenance": {"enabled": true, "message": "تعمیر"},
         "killSwitch": {"enabled": true, "message": "برمیگردیم به زودی"},
         "flags": {"lyrics": false},
         "messages": [{"id": "m1", "kind": "banner", "body": "سلام"}]}
        """.trimIndent(),
    )!!

    @Test fun releaseStillHonoursTheKillSwitch() {
        assertFalse(RemoteStop.ignoredIn("release"))
        val c = RemoteStop.effective(stopped, RemoteStop.ignoredIn("release"))
        assertSame(stopped, c)
        assertTrue(c.killSwitch.enabled)
        assertEquals("برمیگردیم به زودی", c.killSwitch.message)
        assertTrue(c.maintenance.enabled)
    }

    @Test fun debugAndBenchmarkIgnoreStopAndMaintenanceOnly() {
        for (type in listOf("debug", "benchmark")) {
            assertTrue(type, RemoteStop.ignoredIn(type))
            val c = RemoteStop.effective(stopped, true)
            assertFalse(c.killSwitch.enabled)
            assertFalse(c.maintenance.enabled)
            // Everything else stays as published.
            assertEquals(12, c.serial)
            assertEquals(false, c.flags["lyrics"])
            assertEquals(listOf("m1"), c.messages.map { it.id })
        }
    }

    @Test fun unknownBuildTypesHonourTheStop() {
        assertFalse(RemoteStop.ignoredIn(""))
        assertFalse(RemoteStop.ignoredIn("staging"))
    }

    @Test fun theseUnitTestsRunADebugBuild() {
        // :app:testGithubDebugUnitTest
        assertTrue(RemoteStop.ignored)
    }
}
