package com.avikobeat.app

// What this build is (1.5.7). The Myket build is a music player for the
// songs on the phone only: no Aviko Beat catalog, no streaming or downloads,
// no remote config, no in-app update (Myket updates it), no online cover or
// lyrics lookup. Its manifest also drops the INTERNET permission
// (app/src/myket/AndroidManifest.xml), so nothing can reach the network even
// by mistake. The GitHub build is unchanged.
object Flavor {
    const val MYKET = "myket"

    // Tests set this to try the Myket rules in the GitHub variant.
    @androidx.annotation.VisibleForTesting
    @Volatile var overrideLocalOnly: Boolean? = null

    val localOnly: Boolean get() = overrideLocalOnly ?: (BuildConfig.STORE == MYKET)
}
