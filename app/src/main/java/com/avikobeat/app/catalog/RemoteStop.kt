package com.avikobeat.app.catalog

import com.avikobeat.app.BuildConfig

// The owner's emergency stop (killSwitch) and maintenance note come from the
// live catalog/app-config.json on main. CI runs the debug build on an
// emulator (smoke test) and the benchmark build (macrobenchmark); when the
// owner has the app stopped, those runs would only ever see the stop screen.
// So debug and benchmark builds ignore both; a release build (what people
// install) follows them exactly as before. Nothing else in the config is
// touched, and nothing is changed in the published file.
object RemoteStop {
    // Only these build types ignore the stop; "release" never does.
    private val IGNORED_IN = setOf("debug", "benchmark")

    fun ignoredIn(buildType: String): Boolean = buildType in IGNORED_IN

    val ignored: Boolean = ignoredIn(BuildConfig.BUILD_TYPE)

    // The config as this build applies it.
    fun effective(c: RemoteConfig, ignore: Boolean = ignored): RemoteConfig =
        if (!ignore || (!c.killSwitch.enabled && !c.maintenance.enabled)) c
        else c.copy(killSwitch = Notice(), maintenance = Notice())
}
