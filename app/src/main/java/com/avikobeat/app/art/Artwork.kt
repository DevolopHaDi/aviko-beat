package com.avikobeat.app.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Immutable
import androidx.palette.graphics.Palette
import com.avikobeat.app.Settings
import com.avikobeat.app.data.LibraryGrouping
import com.avikobeat.app.data.Song
import com.avikobeat.app.data.TextNorm
import com.avikobeat.app.library.MediaStoreScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.avikobeat.app.net.Http
import com.avikobeat.app.catalog.Mirrors
import java.io.File
import java.io.IOException
import java.security.MessageDigest

@Immutable
data class ArtColors(
    val dominant: Int,
    val vibrant: Int,
    val dark: Int,
    val light: Int,
)

// Covers for songs, catalog songs and links. A cover the user picked first,
// then the song's own picture (inside the file, via MediaStore), then one
// found online for this exact song (see CoverFinder), saved to disk; until
// then the UI shows a quiet placeholder and fades the real cover in when it
// arrives. A miss is never final: it is retried with a backoff and whenever
// the network changes (a VPN going on, Wi-Fi coming back).
@OptIn(ExperimentalCoroutinesApi::class)
object Artwork {
    private lateinit var appContext: Context
    private val io = Dispatchers.IO.limitedParallelism(4)
    private val net = Dispatchers.IO.limitedParallelism(2)

    private val memory: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(48L * 1024 * 1024).toInt(),
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    // Songs known to have no picture inside: not decoded again this run.
    private val noEmbedded: MutableSet<Long> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val colors = LruCache<String, ArtColors>(64)

    // Online lookups: the same song is looked up once however many places ask,
    // and at most three songs at a time so a list cannot starve the player.
    private val lookupSlots = kotlinx.coroutines.sync.Semaphore(3)
    private val inFlight = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<File?>>()
    @Volatile private var pausedUntil = 0L
    @Volatile private var lastRequest = 0L

    fun init(context: Context) {
        appContext = context.applicationContext
        watchNetwork()
    }

    private val coverDir by lazy { File(appContext.filesDir, "covers").apply { mkdirs() } }

    // ---- songs ----

    // What is already in memory, without waiting (no flash of a placeholder).
    // Tests and screenshots: a ready picture for a song, both sizes.
    @androidx.annotation.VisibleForTesting
    fun putForTest(songId: Long, bitmap: Bitmap) {
        memory.put("s:$songId:$MAX_BUCKET", bitmap)
    }

    @androidx.annotation.VisibleForTesting
    fun putUrlForTest(url: String, bitmap: Bitmap) {
        CatalogCovers.urlKey(url)?.let { memory.put("${it.id}:$MAX_BUCKET", bitmap) }
    }

    @androidx.annotation.VisibleForTesting
    fun putCatalogForTest(id: String, coverUrl: String, bitmap: Bitmap) {
        CatalogCovers.songKey(id, coverUrl)?.let { memory.put("${it.id}:$MAX_BUCKET", bitmap) }
    }

    // Pictures are decoded at the size they are drawn, rounded up to one of
    // these steps, so a 50dp row never holds a full-size bitmap.
    private val BUCKETS = intArrayOf(128, 192, 256, 384, 512, 720)
    private const val MAX_BUCKET = 720

    fun bucket(sizePx: Int): Int = BUCKETS.firstOrNull { it >= sizePx } ?: MAX_BUCKET

    // The picture in memory at this size or any larger one (drawn scaled
    // down), without waiting: what a screen shows on its first frame.
    private fun peek(prefix: String, sizePx: Int): Bitmap? {
        val b = bucket(sizePx)
        for (s in BUCKETS) if (s >= b) memory.get("$prefix:$s")?.let { return it }
        return null
    }

    private fun dropAll(prefix: String) {
        for (s in BUCKETS) memory.remove("$prefix:$s")
    }

    fun peekSong(id: Long, sizePx: Int): Bitmap? = peek("s:$id", sizePx)
    fun peekUrl(url: String, sizePx: Int): Bitmap? = CatalogCovers.urlKey(url)?.let { peek(it.id, sizePx) }
    fun peekCatalog(id: String, coverUrl: String, sizePx: Int): Bitmap? = CatalogCovers.songKey(id, coverUrl)?.let { peek(it.id, sizePx) }

    // priority: the cover on screen in the player (or its neighbours); asked
    // at once, without the small delay list rows wait.
    suspend fun song(song: Song, sizePx: Int, online: Boolean = true, priority: Boolean = false): Bitmap? {
        // 2.5.2: both builds look covers up online (the Myket build too).
        val bucket = bucket(sizePx)
        val key = "s:${song.id}:$bucket"
        peek("s:${song.id}", sizePx)?.let { return it }
        memory.get(key)?.let { return it }
        // A cover the user chose wins; then the song's own (LocalArt).
        val embedded = withContext(io) {
            if (hasManual(song.id)) decodeFile(manualFile(song.id), bucket)?.let { return@withContext it }
            if (embeddedBlocked(song)) null else localArt(song, bucket)
        }
        if (embedded != null) {
            memory.put(key, embedded)
            return embedded
        }
        val album = song.album.takeIf { !LibraryGrouping.isUnknown(it) }.orEmpty()
        val seconds = (song.durationMs / 1000).toInt()
        // A cover already found online comes from disk at once; a new search
        // waits a moment so rows that only flash by while scrolling ask nothing.
        val file = withContext(io) { onlineCover(song.artist, song.title, false, seconds, album, songId = song.id, path = song.path) }
            ?: if (online) {
                if (!priority) delay(350)
                onlineCover(song.artist, song.title, true, seconds, album, priority, song.id, song.path)
            } else null
        file ?: return null
        val bmp = withContext(io) { decodeFile(file, bucket) } ?: return null
        memory.put(key, bmp)
        return bmp
    }

    // Loads covers of rows about to scroll in (memory and disk only).
    suspend fun prefetch(songs: List<Song>, sizePx: Int) {
        for (s in songs) {
            if (peekSong(s.id, sizePx) == null) song(s, sizePx, online = false)
        }
    }

    // Songs known to have no picture inside, kept across starts so their
    // files are not opened again on every launch. Keyed by id, date and size,
    // so a replaced file is looked at again.
    // noart2.txt since 1.5.8: the 1.5.7 noart.txt also held songs where only
    // MediaStore's thumbnail failed (often only for a moment); it is dropped.
    // noart3.txt since 2.5.1: marks written by 2.5 and older are dropped once,
    // so phone songs wrongly remembered as "no picture" are looked at again.
    private val noArtFile by lazy {
        for (old in listOf("noart.txt", "noart2.txt")) File(coverDir, old).takeIf { it.exists() }?.delete()
        File(coverDir, "noart3.txt")
    }
    @Volatile private var noArtLoaded = false

    private fun artKey(song: Song) = LocalArt.fingerprint(song)

    private fun knownWithoutArt(song: Song): Boolean {
        if (!noArtLoaded) synchronized(this) {
            if (!noArtLoaded) {
                runCatching { if (noArtFile.exists()) noArtFile.readLines().forEach { if (it.isNotBlank()) noEmbeddedKeys += it.trim() } }
                noArtLoaded = true
            }
        }
        return song.id in noEmbedded || artKey(song) in noEmbeddedKeys
    }

    private fun markWithoutArt(song: Song) {
        noEmbedded += song.id
        val k = artKey(song)
        if (noEmbeddedKeys.add(k)) runCatching { synchronized(this) { noArtFile.appendText(k + "\n") } }
    }

    private val noEmbeddedKeys: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    // The song's own picture (LocalArt.kt). A picture found by a slow step
    // (the file opened and read) is kept on disk at LOCAL_SIZE, keyed by the
    // file's fingerprint, so it is read from the file once.
    private val localDir by lazy { File(coverDir, "local").apply { mkdirs() } }
    private const val LOCAL_SIZE = 512

    private fun localFile(song: Song): File {
        val k = MessageDigest.getInstance("SHA-1").digest(LocalArt.fingerprint(song).toByteArray()).joinToString("") { "%02x".format(it) }
        return File(localDir, "$k.jpg")
    }

    private val local by lazy {
        LocalArt(
            thumbnail = { song, size -> mediaStoreThumb(song, size) },
            retriever = { song ->
                // The MediaStore uri first; 2.5.1: then the file's path (some
                // phones' retrievers fail on the uri but read the file).
                val viaUri = runCatching {
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(appContext, MediaStoreScanner.songUri(song.id))
                        r.embeddedPicture
                    } finally {
                        runCatching { r.release() }
                    }
                }
                viaUri.getOrNull() ?: song.path.takeIf { it.isNotBlank() && File(it).canRead() }?.let { path ->
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(path)
                        r.embeddedPicture
                    } finally {
                        runCatching { r.release() }
                    }
                } ?: viaUri.getOrThrow()
            },
            openBytes = { song ->
                val pfd = appContext.contentResolver.openFileDescriptor(MediaStoreScanner.songUri(song.id), "r")
                pfd?.let { ChannelBytes(java.io.FileInputStream(it.fileDescriptor), it) }
            },
            albumThumbnail = { song, size ->
                if (Build.VERSION.SDK_INT >= 29 && song.albumId >= 0) {
                    soft(appContext.contentResolver.loadThumbnail(
                        android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, song.albumId),
                        Size(size, size), null,
                    ), size)
                } else null
            },
            decodeBytes = { b, size -> decodeBytes(b, size) },
            decodeFile = { f, size -> if (f.canRead()) decodeFile(f, size) else null },
        )
    }

    private fun localArt(song: Song, size: Int): Bitmap? {
        val saved = localFile(song)
        if (saved.exists()) decodeFile(saved, size)?.let { return it }
        if (knownWithoutArt(song)) return null
        val r = local.find(song, size)
        val f = r.found
        if (f == null) {
            if (r.definitive) markWithoutArt(song)
            return null
        }
        if (f.source != LocalArt.Source.MEDIASTORE) runCatching {
            val small = fit(f.bitmap.copy(Bitmap.Config.ARGB_8888, false), LOCAL_SIZE) ?: return@runCatching
            val tmp = File(saved.path + ".tmp")
            tmp.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            if (small !== f.bitmap) small.recycle()
            tmp.renameTo(saved)
        }
        return f.bitmap
    }

    // MediaStore's thumbnail of the song (Android 10+), or the album art row
    // below 10. Throws FileNotFoundException when MediaStore has none.
    private fun mediaStoreThumb(song: Song, size: Int): Bitmap? =
        if (Build.VERSION.SDK_INT >= 29) {
            soft(appContext.contentResolver.loadThumbnail(MediaStoreScanner.songUri(song.id), Size(size, size), null), size)
        } else albumArt(song.albumId, size)

    // The player reads pixels (colors, the blurred backdrop); list rows only draw.
    private fun soft(b: Bitmap, size: Int): Bitmap =
        if (size > 256 && Build.VERSION.SDK_INT >= 26 && b.config == Bitmap.Config.HARDWARE) {
            // The copy is kept; the hardware one is freed now, not at the next GC.
            b.copy(Bitmap.Config.ARGB_8888, false).also { if (it != null) b.recycle() } ?: b
        } else b

    // The generated cover of a song's album as a picture, for the
    // notification and lock screen when the song has no picture at all.
    fun generated(song: Song, sizePx: Int): Bitmap? = runCatching {
        val side = sizePx.coerceIn(64, 512)
        val key = "g:" + LocalArt.albumSeed(song) + ":" + side
        memory.get(key)?.let { return@runCatching it }
        val b = GeneratedArt.draw(appContext, LocalArt.albumSeed(song), side)
        memory.put(key, b)
        b
    }.getOrNull()

    // Before Android 10 MediaStore keeps a decoded copy of each album's
    // picture; reading it is much cheaper than opening the audio file.
    private fun albumArt(albumId: Long, size: Int): Bitmap? {
        if (albumId < 0) return null
        val uri = android.content.ContentUris.withAppendedId(android.net.Uri.parse("content://media/external/audio/albumart"), albumId)
        return runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { decodeBytes(it, size) }
        }.getOrNull()
    }

    // ---- online covers ----

    private fun cacheName(artist: String, title: String): String {
        val k = TextNorm.searchKey(if (LibraryGrouping.isUnknown(artist)) "" else artist) + "|" + TextNorm.searchKey(title)
        return MessageDigest.getInstance("SHA-1").digest(k.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    // Bumped when covers missing on screen are worth asking for again (the
    // network came back or changed, a retry delay ran out, a cover was set).
    private val tick = MutableStateFlow(0)
    val retryTick: StateFlow<Int> = tick.asStateFlow()
    @Volatile private var networkChangedAt = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var retryJob: Job? = null

    private fun watchNetwork() {
        runCatching {
            val cm = appContext.getSystemService(ConnectivityManager::class.java)
            // A new default network (whatever it is: Wi-Fi, mobile data, a
            // VPN) only means covers that failed may be asked for again. The
            // requests themselves always go out the system's default route.
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) = changed()
            })
        }
    }

    // The first callback is the network the app started on, not a change.
    @Volatile private var sawNetwork = false

    private fun changed() {
        // Another network: which of our mirrors works is learned again.
        if (sawNetwork) com.avikobeat.app.catalog.MirrorHealth.networkChanged() else sawNetwork = true
        networkChangedAt = System.currentTimeMillis()
        pausedUntil = 0
        tick.value++
        // The Nava songs list follows the network too.
        runCatching {
            val c = com.avikobeat.app.Nava.catalog
            val v = c.flow.value
            if (v.catalog == null || v.offline) com.avikobeat.app.Nava.scope.launch { c.refresh(force = true) }
        }
    }

    fun trimMemory() {
        memory.evictAll()
        colors.evictAll()
    }

    // A new picture was saved (a catalog cover downloaded, a lookup found
    // one). Covers still on the placeholder elsewhere (the player, the mini
    // bar, the notification) ask again; several arrivals close together are
    // one bump.
    private val arrivedFlow = MutableStateFlow(0)
    val arrived: StateFlow<Int> = arrivedFlow.asStateFlow()
    private var arrivedJob: Job? = null

    // 2.5.2: the first arrival is passed on at once (the playing song's cover
    // reaches the notification with no wait); more within 600 ms are one
    // later bump.
    @Volatile private var lastArrivedAt = 0L

    private fun coverArrived() {
        if (arrivedJob?.isActive == true) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastArrivedAt >= 600) {
            lastArrivedAt = now
            arrivedFlow.value++
            return
        }
        arrivedJob = scope.launch {
            delay(600)
            lastArrivedAt = android.os.SystemClock.elapsedRealtime()
            // Only the player, the mini bar and the notification listen to
            // this. Lists keep the 1.4.0 rule (they ask again only after a
            // network change or a timed retry): restarting every cover still
            // loading on each arrival cancelled their loads over and over.
            arrivedFlow.value++
        }
    }

    private fun scheduleRetry(afterMs: Long) {
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            delay(afterMs.coerceAtMost(30 * 60_000L))
            tick.value++
        }
    }

    // Online covers on disk: one record per track (the source url, or a miss
    // with when to ask again) and one picture per source url.
    private val store by lazy {
        CoverStore(coverDir, CoverStore.RoomRecords(com.avikobeat.app.Nava.db.dao(), CoverStore.FileRecords(coverDir)))
    }

    private fun trackKey(songId: Long, artist: String, title: String) =
        if (songId >= 0) "id:$songId" else "name:" + cacheName(artist, title)

    // The saved cover of a track, looked up online when missing. Disk is
    // always read first: the track's own record, then a cover saved for the
    // same artist and title by an earlier version.
    // Always on the disk threads: the records are in the database.
    suspend fun onlineCover(
        artist: String, title: String, allowNetwork: Boolean = true, durationSec: Int = 0, album: String = "",
        priority: Boolean = false, songId: Long = -1, path: String = "",
    ): File? = withContext(io) { onlineCoverOnDisk(artist, title, allowNetwork, durationSec, album, priority, songId, path) }

    private suspend fun onlineCoverOnDisk(
        artist: String, title: String, allowNetwork: Boolean, durationSec: Int, album: String,
        priority: Boolean, songId: Long, path: String,
    ): File? {
        // 2.5.3: the tags cleaned (artist in the title, uploader as artist,
        // "unknown"). Without any artist only a song of known length is looked
        // up, and then only an exact title of the same length is taken.
        if (title.isBlank()) return null
        val tags = com.avikobeat.app.data.SongTags.clean(title, artist, path)
        if (tags.titles.isEmpty() || (tags.artists.isEmpty() && durationSec <= 0)) return null
        val track = trackKey(songId, artist, title)
        val name = cacheName(artist, title)
        val legacy = File(coverDir, "$name.jpg")
        store.cached(track)?.let { return it }
        if (legacy.exists()) return legacy
        if (!CoverRetryPolicy.shouldTry(store.miss(track), System.currentTimeMillis(), networkChangedAt)) return null
        if (!allowNetwork || !Settings.value.onlineCovers || !com.avikobeat.app.Nava.config.flag("onlineCovers") || !isOnline()) return null
        if (!priority && SystemClock.elapsedRealtime() < pausedUntil) return null
        // One lookup per track: compute is atomic, so two screens asking at
        // the same moment share one job instead of starting two.
        val job = inFlight.compute(track) { _, old ->
            old?.takeIf { !it.isCompleted } ?: scope.async(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                coverLookupJob(track, tags, durationSec, album)
            }
        }!!
        job.start()
        // The lookup goes on for other callers when this one leaves.
        return job.await()
    }

    private suspend fun coverLookupJob(track: String, tags: com.avikobeat.app.data.SongTags.Clean, durationSec: Int, album: String): File? {
        val self = kotlinx.coroutines.currentCoroutineContext()[Job]
        return try {
            // Through the app's download gate (NetScheduler): at most two
            // cover jobs at a time, and none while a song buffers.
            lookupSlots.withPermit {
                com.avikobeat.app.net.Net.scheduler.run(com.avikobeat.app.net.NetPriority.COVER) { lookup(track, tags, durationSec, album) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            // Only this job's entry: a newer lookup for the track stays.
            if (self != null) inFlight.remove(track, self)
        }
    }

    private suspend fun lookup(track: String, tags: com.avikobeat.app.data.SongTags.Clean, durationSec: Int, album: String): File? {
        val r = store.resolve(
            track, System.currentTimeMillis(), networkChangedAt,
            find = {
                val found = CoverFinder.find(tags, durationSec, album)
                CoverStore.Found(found.candidates.map { it.artUrl }, found.allAnswered)
            },
            fetch = ::fetchImage,
            encode = ::shrinkForDisk,
        )
        if (r.file != null) { trimSoon(); coverArrived() }
        val miss = r.miss
        if (r.file == null && miss != null && !miss.allAnswered) {
            // List rows wait a little after a network failure; the player does not.
            pausedUntil = SystemClock.elapsedRealtime() + 20_000
            scheduleRetry(CoverRetryPolicy.delayMs(miss))
        }
        return r.file
    }

    // The bytes of a picture, through the mirrors that open from Iran first.
    private fun fetchImage(url: String): ByteArray {
        var last: Exception? = null
        for (u in CoverSearchJson.imageUrls(url, com.avikobeat.app.Nava.config.coverSourceOn("wsrv"))) {
            try {
                // 2.5.2: straight and through our Worker at once (LookupNet).
                val a = com.avikobeat.app.net.LookupNet.fetch(com.avikobeat.app.net.LookupNet.Kind.COVER, u, 4 * 1024 * 1024, 4_000, com.avikobeat.app.net.LookupNet::imageAnswer)
                val bytes = a.body?.takeIf { com.avikobeat.app.net.LookupNet.imageAnswer(a.code, it) } ?: throw IOException("HTTP ${a.code} $u")
                // Only real images are kept.
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth < 64 || bounds.outHeight < 64) throw IOException("not an image")
                return bytes
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("no image")
    }

    // Kept at the largest size the app draws, so later loads decode less.
    private fun shrinkForDisk(bytes: ByteArray): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (maxOf(bounds.outWidth, bounds.outHeight) <= SAVED_MAX * 5 / 4) return bytes
        val bmp = decodeBytes(bytes, SAVED_MAX) ?: return bytes
        return java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
    }

    // ---- covers the user picked ----

    private val manualDir by lazy { File(coverDir, "manual").apply { mkdirs() } }
    private fun manualFile(songId: Long) = File(manualDir, "$songId.jpg")
    fun hasManual(songId: Long) = ::appContext.isInitialized && manualFile(songId).exists()

    // Copies a picture from the gallery, scaled down, as this song's cover.
    suspend fun setManualCover(songId: Long, uri: android.net.Uri): Boolean = withContext(io) {
        try {
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext false
            val bmp = decodeBytes(bytes, 900) ?: return@withContext false
            val side = minOf(bmp.width, bmp.height)
            val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
            val scaled = if (side > 900) Bitmap.createScaledBitmap(square, 900, 900, true) else square
            val tmp = File(manualDir, "$songId.tmp")
            tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            tmp.renameTo(manualFile(songId))
            forget(songId)
            true
        } catch (_: Exception) {
            false
        } catch (_: OutOfMemoryError) {
            false
        }
    }

    fun clearManualCover(songId: Long) {
        manualFile(songId).delete()
        forget(songId)
    }

    private fun forget(songId: Long) {
        dropAll("s:$songId")
        noEmbedded -= songId
        // The keys are LocalArt.fingerprint ("v2|<id>|..."); 2.5 looked for
        // "<id>:" and never cleared one.
        noEmbeddedKeys.removeAll { it.startsWith(LocalArt.fingerprintPrefix(songId)) }
        tick.value++
    }

    // 2.5.1: the picture the player read from the playing song's file
    // (PlaybackService, TrackPicture). Kept as the song's own cover on disk
    // (the same place a picture read from the file by LocalArt goes), so every
    // screen shows what the notification shows, decoded once, never looked
    // up online. Not over a cover the user picked or reported, nor over one
    // already saved for this file. True when it is new for the screens.
    suspend fun adoptPlayerPicture(song: Song, bytes: ByteArray): Boolean = withContext(io) {
        if (!::appContext.isInitialized) return@withContext false
        if (hasManual(song.id) || embeddedBlocked(song)) return@withContext false
        val saved = localFile(song)
        if (saved.exists() && saved.length() > 0) return@withContext false
        val bmp = decodeBytes(bytes, LOCAL_SIZE) ?: return@withContext false
        val ok = runCatching {
            val tmp = File(saved.path + ".tmp")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            tmp.renameTo(saved)
        }.getOrDefault(false)
        if (!ok) return@withContext false
        // Already drawn from the same file through MediaStore: nothing to redo.
        val shown = peek("s:${song.id}", 1) != null && !knownWithoutArt(song) && store.cached(trackKey(song.id, song.artist, song.title)) == null
        if (shown) return@withContext false
        forget(song.id)
        coverArrived()
        true
    }

    fun isOnline(): Boolean = runCatching {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    // ---- pictures by url (station logos) and by artist/title (links) ----

    // Catalog songs, playlists and artist photos all come through here: one
    // file per song on disk, found by the song and its cover's path in the
    // repo (never by mirror), memory first, then disk, then the mirrors
    // raced for the picture. A cover loaded on one screen shows at once on
    // every other.
    private val catalogDir by lazy { File(coverDir, "catalog") }
    private val covers by lazy { CatalogCovers(catalogDir, ::raceImage, ::shrinkForDisk) }
    private val disk = Dispatchers.IO.limitedParallelism(3)

    // allowNetwork false: memory and disk only (what can show at once).
    suspend fun url(url: String, sizePx: Int, allowNetwork: Boolean = true): Bitmap? {
        if (url.isBlank() || isBlocked(url)) return null
        return picture(CatalogCovers.urlKey(url) ?: return null, url, sizePx, legacyName = url, allowNetwork = allowNetwork)
    }

    suspend fun catalog(id: String, coverUrl: String, sizePx: Int, allowNetwork: Boolean = true): Bitmap? {
        if (coverUrl.isBlank() || isBlocked(coverUrl)) return null
        return picture(CatalogCovers.songKey(id, coverUrl) ?: return null, coverUrl, sizePx, legacyName = coverUrl, saved = id, allowNetwork = allowNetwork)
    }

    // saved: a catalog song whose picture was kept with its download, used
    // when the cover cache no longer has it (offline, or after a clear).
    private suspend fun picture(k: CatalogCovers.Key, url: String, sizePx: Int, legacyName: String?, saved: String? = null, allowNetwork: Boolean = true): Bitmap? {
        peek(k.id, sizePx)?.let { return it }
        val bucket = bucket(sizePx)
        // Disk first, on its own threads, so a saved cover never waits
        // behind downloads.
        val onDisk = withContext(disk) {
            covers.cached(k) ?: legacyName?.let { n -> covers.adopt(k, File(appContext.cacheDir, "logos/" + CatalogCovers.sha1(n))) }
                ?: saved?.let { id -> runCatching { com.avikobeat.app.Nava.downloads.cover(id) }.getOrNull() }
        }
        val file = onDisk ?: run {
            if (!allowNetwork || !isOnline()) return null
            covers.get(k, imageSources(url), scope)
        } ?: return null
        val bmp = withContext(disk) { decodeFile(file, bucket) } ?: return null
        memory.put("${k.id}:$bucket", bmp)
        if (onDisk == null) { trimSoon(); coverArrived() }
        return bmp
    }

    // Every place the picture can come from: for a repo file each mirror
    // (the one that answered last time first), otherwise the url and the
    // image proxy.
    private fun imageSources(url: String): List<String> {
        val all = if (Mirrors.split(url) != null) Mirrors.alternatives(url)
        else CoverSearchJson.imageUrls(url, com.avikobeat.app.Nava.config.coverSourceOn("wsrv"))
        val good = goodHost ?: return all
        return all.sortedBy { if (it.startsWith(good)) 0 else 1 }
    }

    @Volatile private var goodHost: String? = null

    // All sources at once (each a moment after the one before); the first
    // real image wins. At most two cover jobs at a time (NetScheduler).
    private suspend fun raceImage(urls: List<String>): ByteArray? = com.avikobeat.app.net.Net.scheduler.run(com.avikobeat.app.net.NetPriority.COVER) {
        val r = Mirrors.raceBest<ByteArray, ByteArray>(
            urls, 12_000, 0L,
            { Http.bytes(it, 4 * 1024 * 1024, 2500, 5000) },
            { b, _ -> if (isImage(b)) b else throw IOException("not an image") },
        ) { _, _ -> false } ?: return@run null
        goodHost = r.second.split("/").take(3).joinToString("/") + "/"
        r.first
    }

    private fun isImage(b: ByteArray): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, bounds)
        return bounds.outWidth >= 64 && bounds.outHeight >= 64
    }

    // Reads covers of what is about to show into memory (from disk, or the
    // mirrors when not saved yet): the Home sections right after the catalog
    // loads, and the next rows of a list.
    // A newer request with the same tag replaces the one still running.
    private val prefetchJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()

    fun prefetchCatalog(items: List<com.avikobeat.app.catalog.CatalogItem>, sizePx: Int, tag: String = "list") {
        if (!::appContext.isInitialized || items.isEmpty()) return
        prefetchJobs.put(tag, scope.launch {
            for (it in items) {
                if (it.coverUrl.isBlank() || peekCatalog(it.id, it.coverUrl, sizePx) != null) continue
                try {
                    catalog(it.id, it.coverUrl, sizePx)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        })?.cancel()
    }

    suspend fun byName(artist: String, title: String, sizePx: Int, allowNetwork: Boolean = true): Bitmap? {
        val f = onlineCover(artist, title, allowNetwork) ?: return null
        val key = "n:${f.name}:${bucket(sizePx)}"
        memory.get(key)?.let { return it }
        return withContext(io) { decodeFile(f, bucket(sizePx)) }?.also { memory.put(key, it) }
    }

    // The saved online cover file of a song, for the notification.
    fun cachedCoverFile(artist: String, title: String, songId: Long = -1): File? =
        if (!::appContext.isInitialized) null
        else (if (songId >= 0) manualFile(songId).takeIf { it.exists() } else null)
            ?: store.cached(trackKey(songId, artist, title))
            ?: File(coverDir, cacheName(artist, title) + ".jpg").takeIf { it.exists() }

    // Where the cover shown for a phone song comes from, read from disk (call
    // off the main thread). Embedded art wins over a saved online cover, so a
    // song whose file has its own picture (or has not been looked at yet)
    // never counts as ONLINE.
    suspend fun songCoverOrigin(song: Song): CoverReport.Origin = withContext(io) {
        if (!::appContext.isInitialized) return@withContext CoverReport.Origin.NONE
        if (hasManual(song.id)) return@withContext CoverReport.Origin.MANUAL
        val noOwnArt = knownWithoutArt(song) || embeddedBlocked(song)
        val online = store.cached(trackKey(song.id, song.artist, song.title)) != null ||
            File(coverDir, cacheName(song.artist, song.title) + ".jpg").exists()
        when {
            !noOwnArt -> CoverReport.Origin.EMBEDDED
            online -> CoverReport.Origin.ONLINE
            else -> CoverReport.Origin.NONE
        }
    }

    // ---- wrong covers ----

    // Bumped when a cover is reported or the saved covers are cleared, so
    // covers on screen drop what they show and load again.
    private val gen = MutableStateFlow(0)
    val generation: StateFlow<Int> = gen.asStateFlow()

    private val embeddedBlockFile by lazy { File(coverDir, "embedded-blocked.txt") }
    private val urlBlockFile by lazy { File(coverDir, "url-blocked.txt") }
    @Volatile private var embeddedBlocks: Set<String>? = null
    @Volatile private var urlBlocks: Set<String>? = null

    private fun readSet(f: File): Set<String> =
        runCatching { if (f.exists()) f.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet() else emptySet() }.getOrDefault(emptySet())

    private fun embeddedBlocked(song: Song): Boolean {
        val set = embeddedBlocks ?: readSet(embeddedBlockFile).also { embeddedBlocks = it }
        return artKey(song) in set
    }

    private fun blockedUrls(): Set<String> {
        if (!::appContext.isInitialized) return emptySet()
        return urlBlocks ?: readSet(urlBlockFile).also { urlBlocks = it }
    }

    // A reported picture, by its path in the repo (any mirror) or its url.
    private fun isBlocked(url: String): Boolean {
        val set = blockedUrls()
        return set.isNotEmpty() && (url in set || com.avikobeat.app.catalog.Mirrors.cacheKey(url) in set)
    }

    private fun logReport(what: String, source: String) {
        runCatching { File(coverDir, "reports.txt").appendText("${System.currentTimeMillis()}\t$what\t$source\n") }
    }

    // The user says this song's cover is wrong. Whatever it came from (the
    // online source, the picture inside the file, a cover saved by an older
    // version) is kept on record and never shown for this song again; the
    // song shows the placeholder until a different cover is found. A cover
    // the user picked is simply removed. Nothing is sent anywhere.
    suspend fun reportWrongCover(song: Song) = withContext(io) {
        if (hasManual(song.id)) {
            manualFile(song.id).delete()
            logReport("id:${song.id}", "manual")
        } else {
            val track = trackKey(song.id, song.artist, song.title)
            val online = store.report(track, System.currentTimeMillis())
            val legacy = File(coverDir, cacheName(song.artist, song.title) + ".jpg")
            when {
                online != null -> {
                    if (legacy.exists()) legacy.delete()
                }
                legacy.exists() -> {
                    legacy.delete()
                    logReport(track, "legacy")
                }
                else -> {
                    val k = artKey(song)
                    runCatching { synchronized(this@Artwork) { embeddedBlockFile.appendText(k + "\n") } }
                    embeddedBlocks = (embeddedBlocks ?: readSet(embeddedBlockFile)) + k
                    logReport(track, "embedded")
                }
            }
        }
        forget(song.id)
        gen.value += 1
    }

    // The same for a catalog song: its cover (on every mirror) is not shown
    // again, and the song's saved copy goes.
    suspend fun reportWrongCover(item: com.avikobeat.app.catalog.CatalogItem) = withContext(io) {
        CatalogCovers.songKey(item.id, item.coverUrl)?.let { k ->
            covers.remove(k)
            dropAll(k.id)
        }
        reportWrongCover(item.coverUrl)
    }

    suspend fun reportWrongCover(url: String) = withContext(io) {
        if (url.isBlank()) return@withContext
        val path = com.avikobeat.app.catalog.Mirrors.cacheKey(url)
        runCatching { synchronized(this@Artwork) { urlBlockFile.appendText(path + "\n") } }
        urlBlocks = blockedUrls() + path
        logReport("url", url)
        CatalogCovers.urlKey(url)?.let { covers.remove(it); dropAll(it.id) }
        gen.value += 1
    }

    // ---- disk space ----

    private val logoDir get() = File(appContext.cacheDir, "logos")

    private fun legacyCovers(): List<File> = coverDir.listFiles()?.filter { it.isFile && it.name.endsWith(".jpg") }.orEmpty()

    // Bytes used by covers found online (not the ones the user picked).
    suspend fun savedCoverBytes(): Long = withContext(io) {
        if (!::appContext.isInitialized) return@withContext 0L
        store.usedBytes() + covers.usedBytes() + legacyCovers().sumOf { it.length() } + (logoDir.listFiles()?.sumOf { it.length() } ?: 0L)
    }

    // Deletes every cover found online; they are looked up again when shown.
    suspend fun clearSavedCovers() = withContext(io) {
        store.clear()
        covers.clear()
        legacyCovers().forEach { it.delete() }
        logoDir.listFiles()?.forEach { it.delete() }
        memory.evictAll()
        colors.evictAll()
        gen.value += 1
        tick.value += 1
    }

    @Volatile private var lastTrim = 0L

    // Keeps the saved covers under the size set in Settings, checked at
    // most every half minute while covers are being saved.
    private fun trimSoon() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTrim < 30_000) return
        lastTrim = now
        val cap = Settings.value.coverCacheMb.coerceAtLeast(10) * 1024L * 1024L
        // Songs found online and catalog covers share the space. Covers of
        // liked and recently played songs are never removed.
        scope.launch(io) {
            val keep = runCatching { protectedCovers() }.getOrNull() ?: return@launch
            runCatching {
                store.trimTo((cap - covers.usedBytes()).coerceAtLeast(cap / 4), keep.tracks)
                covers.trimTo((cap - store.usedBytes()).coerceAtLeast(cap / 4), keep.catalogOwners)
            }
        }
    }

    class Protected(val tracks: Set<String>, val catalogOwners: Set<String>)

    // Liked songs of both kinds and the songs played last (the 100 phone
    // songs and 100 catalog songs played most recently).
    private fun protectedCovers(): Protected {
        val dao = com.avikobeat.app.Nava.db.dao()
        val songs = (dao.favoriteIdsNow() + dao.recentSongIds(RECENT_KEEP)).toSet()
        val recentCatalog = runCatching {
            com.avikobeat.app.Nava.catalogPlays.flow.value.entries.sortedByDescending { it.value.lastMs }.take(RECENT_KEEP).map { it.key }
        }.getOrDefault(emptyList())
        val cat = (dao.catalogLikeIdsBlocking() + recentCatalog).toSet()
        return Protected(songs.mapTo(HashSet()) { "id:$it" }, cat.mapTo(HashSet()) { CatalogCovers.songOwner(it) })
    }

    private const val RECENT_KEEP = 100

    suspend fun applyCoverLimit() = withContext(io) {
        lastTrim = 0L
        trimSoon()
    }

    // ---- background fill (CoverFillJob) ----

    // Songs whose file is known to have its own picture, kept across starts
    // so the background fill does not open them again.
    private val withArtFile by lazy { File(coverDir, "hasart.txt") }
    @Volatile private var withArt: MutableSet<String>? = null

    private fun knownWithArt(song: Song): Boolean {
        val set = withArt ?: java.util.concurrent.ConcurrentHashMap.newKeySet<String>().also { set ->
            set += readSet(withArtFile)
            withArt = set
        }
        return artKey(song) in set
    }

    private fun markWithArt(song: Song) {
        knownWithArt(song)
        val k = artKey(song)
        if (withArt?.add(k) == true) runCatching { synchronized(this) { withArtFile.appendText(k + "\n") } }
    }

    // Looks up and saves the cover of one song that has none yet. Returns
    // whether the network was asked (the caller paces itself on that).
    suspend fun fillMissing(song: Song): Boolean {
        if (hasManual(song.id) || knownWithArt(song)) return false
        val album = song.album.takeIf { !LibraryGrouping.isUnknown(it) }.orEmpty()
        val seconds = (song.durationMs / 1000).toInt()
        if (withContext(io) { onlineCover(song.artist, song.title, false, seconds, album, songId = song.id, path = song.path) } != null) return false
        val hasOwn = withContext(io) {
            if (knownWithoutArt(song) || embeddedBlocked(song)) false
            else localArt(song, 200) != null
        }
        if (hasOwn) { markWithArt(song); return false }
        onlineCover(song.artist, song.title, true, seconds, album, songId = song.id, path = song.path)
        return true
    }

    // ---- decoding ----

    private fun sample(w: Int, h: Int, target: Int): Int {
        var s = 1
        while (w / (s * 2) >= target && h / (s * 2) >= target) s *= 2
        return s
    }

    // Decoded no bigger than drawn: power-of-two sampling first, then an exact
    // scale when that still leaves it well over the size. List and tile sizes use
    // 16-bit pixels (covers have no transparency), half the memory.
    private fun options(w: Int, h: Int, size: Int) = BitmapFactory.Options().apply {
        inSampleSize = sample(w, h, size)
        if (size <= 384) inPreferredConfig = Bitmap.Config.RGB_565
    }

    private fun fit(b: Bitmap?, size: Int): Bitmap? {
        b ?: return null
        val side = minOf(b.width, b.height)
        if (side <= size * 5 / 4) return b
        val k = size.toFloat() / side
        return Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
            .also { if (it !== b) b.recycle() }
    }

    private fun decodeBytes(b: ByteArray, size: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        if (o.outWidth <= 0) null
        else fit(BitmapFactory.decodeByteArray(b, 0, b.size, options(o.outWidth, o.outHeight, size)), size)
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun decodeFile(f: File, size: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) null
        else fit(BitmapFactory.decodeFile(f.path, options(o.outWidth, o.outHeight, size)), size)
    } catch (_: OutOfMemoryError) {
        null
    }

    private const val SAVED_MAX = 800

    // ---- colors ----

    suspend fun colors(key: String, bitmap: Bitmap): ArtColors {
        colors.get(key)?.let { return it }
        val c = withContext(Dispatchers.Default) {
            val safe = if (Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
            val p = Palette.from(safe ?: bitmap).maximumColorCount(12).resizeBitmapArea(96 * 96).generate()
            if (safe != null && safe !== bitmap) safe.recycle()
            val dom = p.getDominantColor(0xFF3A2D6B.toInt())
            ArtColors(
                dominant = dom,
                vibrant = p.getVibrantColor(p.getLightVibrantColor(dom)),
                dark = p.getDarkMutedColor(p.getDarkVibrantColor(dom)),
                light = p.getLightMutedColor(p.getLightVibrantColor(dom)),
            )
        }
        colors.put(key, c)
        return c
    }
}
