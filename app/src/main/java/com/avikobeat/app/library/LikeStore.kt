package com.avikobeat.app.library

import androidx.media3.common.MediaItem
import com.avikobeat.app.db.FavoriteEntity
import com.avikobeat.app.db.MusicDao
import com.avikobeat.app.playback.MediaItems
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

// Likes outside the app's screens (the heart in the notification and on the
// lock screen controls), straight from the database. The app's own heart goes
// through MainViewModel, which also sees these changes from the database.
object LikeStore {
    fun keys(dao: MusicDao): Flow<Set<String>> =
        combine(dao.favoriteIds(), dao.catalogLikes()) { s, c -> Likes.keys(s, c.map { it.catalogId }) }

    // The like key of a queued item (Likes.songKey / Likes.catalogKey).
    fun keyOf(item: MediaItem?): String? =
        MediaItems.songId(item)?.let { Likes.songKey(it) } ?: MediaItems.catalogId(item)?.let { Likes.catalogKey(it) }

    // Likes or unlikes the item. Returns the new state, or null when the
    // item can not be liked.
    suspend fun toggle(dao: MusicDao, item: MediaItem?, likedNow: Boolean, nowMs: Long = System.currentTimeMillis()): Boolean? {
        MediaItems.songId(item)?.let { id ->
            if (likedNow) dao.removeFavorite(id) else dao.addFavorite(FavoriteEntity(id, nowMs))
            return !likedNow
        }
        val cat = MediaItems.catalogItem(item) ?: return null
        if (likedNow) dao.removeCatalogLike(cat.id) else dao.addCatalogLike(Likes.entity(cat, nowMs))
        return !likedNow
    }
}
