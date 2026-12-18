package com.avikobeat.app.art

import com.avikobeat.app.catalog.Mirrors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

// Covers of catalog songs (and other pictures at a url: playlists, artist
// photos) on disk for good (filesDir), one file per song. A file is named by
// the song's catalog id and a checksum of its cover url without the mirror
// (path in the repo plus the pinned commit, Mirrors.versionKey), so a cover
// downloaded once is found again after a restart, whichever mirror the
// catalog was read from and whichever screen asks, and is never downloaded
// again. Only a new cover url (the owner changed the cover) makes a new
// file; the song's older file is deleted once the new one is saved.
class CatalogCovers(
    private val dir: File,
    // The picture's bytes, from whichever of the urls answers first; null
    // when none does. Already checked to be an image.
    private val download: suspend (List<String>) -> ByteArray?,
    // Shrinks a downloaded picture before it is saved.
    private val encode: (ByteArray) -> ByteArray = { it },
) {
    // path: Mirrors.versionKey of the url. legacyPath: the name 1.5.2 and
    // older used (Mirrors.cacheKey, no commit), adopted once on upgrade.
    data class Key(val owner: String, val path: String, val legacyPath: String = path) {
        // The file name: the owner's checksum, then the url's.
        val name: String get() = ownerPrefix(owner) + sha1(path).take(20)
        // The name up to 1.5.2: a checksum of both parts.
        val legacyName: String get() = sha1("$owner|$legacyPath")
        // For memory caches and Compose keys.
        val id: String get() = "c:$owner|$path"
        // One cover per song: an older url of the same song is replaced.
        val replacesOlder: Boolean get() = owner.startsWith("song:")
    }

    private val inFlight = ConcurrentHashMap<String, Deferred<File?>>()

    fun file(k: Key): File = File(dir, k.name + ".img")

    // The saved picture, or null. Reading it marks it as recently used (at
    // most once an hour), for trimming.
    fun cached(k: Key, nowMs: Long = System.currentTimeMillis()): File? {
        val f = file(k).takeIf { it.exists() && it.length() > 0L } ?: adoptLegacy(k) ?: return null
        if (nowMs - f.lastModified() > 3_600_000L) runCatching { f.setLastModified(nowMs) }
        return f
    }

    // A picture saved by 1.5.2 or older under the checksum of song and path
    // is renamed to its new name instead of being downloaded again.
    private fun adoptLegacy(k: Key): File? {
        val old = File(dir, k.legacyName + ".img")
        if (!old.exists() || old.length() <= 0L) return null
        val f = file(k)
        return runCatching {
            if (!old.renameTo(f)) { old.copyTo(f, overwrite = true); old.delete() }
            f.takeIf { it.exists() }
        }.getOrNull()
    }

    // Moves a picture saved under an older name (the url's checksum) to the
    // song's own file, so an update does not download it again.
    fun adopt(k: Key, old: File): File? {
        if (!old.exists() || old.length() <= 0L) return null
        val f = file(k)
        dir.mkdirs()
        return runCatching { old.copyTo(f, overwrite = true); f }.getOrNull()
    }

    // The saved picture, or one downloaded now. However many screens ask for
    // the same song at once, it is downloaded once and they all get it.
    suspend fun get(k: Key, urls: List<String>, scope: CoroutineScope): File? {
        cached(k)?.let { return it }
        if (urls.isEmpty()) return null
        val fresh = scope.async(start = CoroutineStart.LAZY) {
            try {
                cached(k) ?: download(urls)?.let { save(k, encode(it)) }
            } finally {
                val me = coroutineContext[kotlinx.coroutines.Job]
                if (inFlight[k.name] === me) inFlight.remove(k.name)
            }
        }
        val running = inFlight.putIfAbsent(k.name, fresh)
        val job = if (running != null) { fresh.cancel(); running } else { fresh.start(); fresh }
        // Everyone waiting for this picture is counted; when the last one
        // goes away (its row scrolled off screen) the download is cancelled,
        // also while it still waits for a slot (NetScheduler).
        waiters.merge(k.name, 1, Int::plus)
        try {
            return job.await()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // The download was dropped by someone else while this caller still
            // wants it: nothing now, it is asked for again on the next draw.
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == true) return null
            if (waiters[k.name] == 1 && job.isActive) {
                job.cancel()
                inFlight.remove(k.name, job)
            }
            throw e
        } finally {
            waiters.compute(k.name) { _, n -> if (n == null || n <= 1) null else n - 1 }
        }
    }

    private val waiters = ConcurrentHashMap<String, Int>()

    fun inFlightCount(): Int = inFlight.size

    private fun save(k: Key, bytes: ByteArray): File? {
        dir.mkdirs()
        val f = file(k)
        val tmp = File(dir, k.name + ".tmp")
        return runCatching {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
            if (k.replacesOlder) dropOlder(k)
            f
        }.getOrNull()
    }

    // The song's covers from older urls (the owner changed the cover).
    private fun dropOlder(k: Key) {
        val prefix = ownerPrefix(k.owner)
        val keep = k.name + ".img"
        dir.listFiles()?.forEach { f -> if (f.name.startsWith(prefix) && f.name.endsWith(".img") && f.name != keep) f.delete() }
    }

    fun remove(k: Key) {
        file(k).delete()
    }

    // Every saved picture whose repo path is this one (a reported cover).
    fun removePath(path: String, keys: Collection<Key>) {
        keys.filter { it.path == path }.forEach(::remove)
    }

    fun usedBytes(): Long = dir.listFiles()?.filter { it.name.endsWith(".img") }?.sumOf { it.length() } ?: 0L

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    // Least recently used first, down to nine tenths of maxBytes. Covers of
    // the songs in keepOwners (liked and recently played) are never removed.
    fun trimTo(maxBytes: Long, keepOwners: Collection<String> = emptyList()): Int {
        val keep = keepOwners.mapTo(HashSet()) { ownerPrefix(it) }
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".img") } ?: return 0
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return 0
        val target = maxBytes / 10 * 9
        var removed = 0
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= target) break
            if (f.name.length > 41 && f.name.substring(0, 41) in keep) continue
            val len = f.length()
            if (f.delete()) { total -= len; removed++ }
        }
        return removed
    }

    companion object {
        // A catalog song's cover: its id and the cover's path in the repo
        // (the same on every mirror). Null when it has no cover.
        fun songKey(id: String, coverUrl: String): Key? =
            if (coverUrl.isBlank()) null else Key("song:$id", Mirrors.versionKey(coverUrl.trim()), Mirrors.cacheKey(coverUrl.trim()))

        // Any other picture at a url (playlist covers, artist photos).
        fun urlKey(url: String): Key? =
            if (url.isBlank()) null else Key("url", Mirrors.versionKey(url.trim()), Mirrors.cacheKey(url.trim()))

        // The owner of a catalog song's cover, for trimTo.
        fun songOwner(id: String) = "song:$id"

        // 40 hex characters and a dash.
        fun ownerPrefix(owner: String) = sha1(owner) + "-"

        fun sha1(s: String): String =
            MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
