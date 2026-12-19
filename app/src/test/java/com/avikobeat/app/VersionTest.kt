package com.avikobeat.app

import com.avikobeat.app.ui.footerVersion
import org.junit.Assert.assertEquals
import org.junit.Test

// The version this branch releases, and the package (com.avikobeat.app since 2.5,
// new release key; never changes again).
class VersionTest {
    @Test fun version252() {
        assertEquals("2.5.2", BuildConfig.VERSION_NAME)
        assertEquals(19, BuildConfig.VERSION_CODE)
        assertEquals("۲.۵.۲", footerVersion(BuildConfig.VERSION_NAME, persian = true))
    }

    @Test fun packageUnchanged() {
        assertEquals("com.avikobeat.app", BuildConfig.APPLICATION_ID)
    }
}
