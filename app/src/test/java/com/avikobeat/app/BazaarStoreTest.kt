package com.avikobeat.app

import com.avikobeat.app.catalog.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 1.5.10: the Cafe Bazaar build is updated by Bazaar like Myket's by Myket.
class BazaarStoreTest {
    @Test fun marketsAreMyketAndBazaar() {
        assertTrue(Store.isMarket(Store.MYKET))
        assertTrue(Store.isMarket(Store.BAZAAR))
        assertFalse(Store.isMarket(Store.GITHUB))
    }

    @Test fun bazaarLinks() {
        assertEquals("bazaar://details?id=com.avikobeat.app", Store.BAZAAR_DETAILS)
        assertEquals("https://cafebazaar.ir/app/com.avikobeat.app", Store.BAZAAR_WEB)
    }
}
