@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.avikobeat.app

import android.app.Application
import com.avikobeat.app.db.NavaDatabase
import com.avikobeat.app.library.Library
import com.avikobeat.app.lyrics.LyricsRepository
import com.avikobeat.app.playback.PlayerConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NavaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Nava.init(this)
        // Myket build: measures the songs' sound in the background for the
        // mixes (nothing in the GitHub build). WorkManager may be missing
        // under tests, so a failure here never stops the app.
        runCatching { com.avikobeat.app.sound.SoundJobs.start(this) }
    }

    // Low memory: drop decoded covers (they come back from disk).
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) com.avikobeat.app.art.Artwork.trimMemory()
    }
}

// The app's few long-lived parts, made on first use.
object Nava {
    lateinit var app: Application
        private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun init(app: Application) {
        this.app = app
        Settings.init(app)
        com.avikobeat.app.catalog.RecentSearches.init(app)
        // The mirror that worked last (MirrorHealth), kept across restarts.
        app.getSharedPreferences("net", android.content.Context.MODE_PRIVATE).let { p ->
            com.avikobeat.app.catalog.MirrorHealth.enabled = android.os.Build.FINGERPRINT != "robolectric"
            com.avikobeat.app.catalog.MirrorHealth.restore(p.getString("lastMirror", null))
            com.avikobeat.app.catalog.MirrorHealth.persist = { name -> p.edit().putString("lastMirror", name).apply() }
        }
        com.avikobeat.app.catalog.Categorization.remoteFlag = { config.flags[com.avikobeat.app.catalog.Categorization.FLAG] }
        initListSorts(app)
        com.avikobeat.app.art.Artwork.init(app)
        // 2.5.2: cover and lyrics lookups race the service and our Worker and
        // remember per network which worked (off in Robolectric tests).
        com.avikobeat.app.net.LookupNet.enabled = android.os.Build.FINGERPRINT != "robolectric"
        com.avikobeat.app.net.LookupNet.init(app)
        com.avikobeat.app.power.PowerSaver.init(app)
        com.avikobeat.app.mood.Moods.init(app)
        // The player, the mini bar and the notification find a catalog song
        // the same way Home does, even for a queue this run did not build.
        com.avikobeat.app.playback.MediaItems.catalogLookup = { id ->
            catalog.current()?.byId?.get(id)
                ?: downloads.list.value.firstOrNull { it.item.id == id }?.item
        }
        // Missing covers are filled in the background while charging on Wi-Fi.
        if (android.os.Build.FINGERPRINT != "robolectric") scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // 2.5.2: both builds fill missing covers (the Myket build too).
            runCatching { com.avikobeat.app.art.CoverFillJob.schedule(app) }
            runCatching { com.avikobeat.app.mood.MoodJob.cancel(app) }
        }
        // New Nava songs show up when the app comes back to the front.
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                if (Flavor.localOnly) return
                runCatching { remote.refresh() }
                runCatching { catalog.refresh() }
            }
        })
    }

    // Sort choices of the lists with a sort menu (DataStore). Read on IO from
    // here, so the value is there before the first list is drawn.
    lateinit var listSorts: com.avikobeat.app.data.ListSortStore
        private set

    @Synchronized
    private fun initListSorts(app: Application) {
        val file = java.io.File(app.filesDir, "datastore/list_sorts.txt")
        if (::listSorts.isInitialized && listSortsFile == file) return
        listSortsFile = file
        listSorts = com.avikobeat.app.data.ListSortStore(file, readNow = android.os.Build.FINGERPRINT == "robolectric")
    }
    private var listSortsFile: java.io.File? = null

    val db: NavaDatabase by lazy { NavaDatabase.create(app) }
    val library: Library by lazy { Library(app, scope) }
    val player: PlayerConnection by lazy { PlayerConnection(app, scope) }
    // The owner's remote config (catalog/app-config.json).
    val remote: com.avikobeat.app.catalog.RemoteConfigRepository by lazy { com.avikobeat.app.catalog.RemoteConfigRepository(app, scope) }
    // The config now, or the defaults where the app is not set up (plain unit tests).
    val config: com.avikobeat.app.catalog.RemoteConfig
        get() = if (::app.isInitialized) remote.value else com.avikobeat.app.catalog.RemoteConfig.Default
    val catalog: com.avikobeat.app.catalog.CatalogRepository by lazy { com.avikobeat.app.catalog.CatalogRepository(app, scope) }
    val catalogPlays: com.avikobeat.app.catalog.CatalogPlays by lazy { com.avikobeat.app.catalog.CatalogPlays(app, scope) }
    val downloads: com.avikobeat.app.catalog.Downloads by lazy { com.avikobeat.app.catalog.Downloads(app, scope) }

    // The streaming cache for catalog songs (least recently played goes first).
    @get:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    val mediaCache: androidx.media3.datasource.cache.SimpleCache by lazy {
        androidx.media3.datasource.cache.SimpleCache(
            java.io.File(app.cacheDir, "media"),
            androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor(256L * 1024 * 1024),
            androidx.media3.database.StandaloneDatabaseProvider(app),
        )
    }
    val lyrics: LyricsRepository by lazy { LyricsRepository(app) }
}
