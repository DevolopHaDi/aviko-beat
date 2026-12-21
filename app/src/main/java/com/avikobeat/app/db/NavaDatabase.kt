package com.avikobeat.app.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "position"],
    indices = [Index("playlistId")],
)
data class PlaylistSongEntity(
    val playlistId: Long,
    val position: Int,
    val songId: Long,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val songId: Long,
    val addedAt: Long,
)

@Entity(tableName = "play_stats", indices = [Index("lastPlayed")])
data class PlayStatEntity(
    @PrimaryKey val songId: Long,
    val playCount: Int,
    val lastPlayed: Long,
)

// Lyrics the user picked from a file for a song.
@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val songId: Long,
    val text: String,
)

// A liked Aviko Beat catalog song (1.5.2). Phone songs stay in "favorites"
// by their MediaStore id; catalog songs have a text id, so they get their
// own table. The song's details are kept too, so a liked song that later
// leaves the catalog still shows in the liked list and still plays.
@Entity(tableName = "catalog_likes")
data class CatalogLikeEntity(
    @PrimaryKey val catalogId: String,
    val addedAt: Long,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val audioUrl: String,
    val durationSec: Int,
)

// Lyrics the user added to an Aviko Beat catalog song (pasted or from a
// file), 1.5.2. Kept since 1.5.3 but no longer shown: catalog songs show
// only the owner's lyrics (LyricsRules).
@Entity(tableName = "catalog_lyrics")
data class CatalogLyricsEntity(
    @PrimaryKey val catalogId: String,
    val text: String,
    val updatedAt: Long,
)

// What the online cover lookup of one phone song found (1.5.3; files before):
// "url:<source>" for a cover saved on disk, or "miss:<attempts>,<1 when every
// source answered and none had it>,<time>" for no exact match, asked again
// only after its wait (CoverRetryPolicy: hours to a week), so a restart does
// not repeat lookups. track is "id:<MediaStore id>" or "name:<checksum>".
@Entity(tableName = "cover_lookups")
data class CoverLookupEntity(
    @PrimaryKey val track: String,
    val record: String,
    val updatedAt: Long,
)

// The measured sound of one phone song (1.5.8, Myket mixes; sound/). key is
// the file's fingerprint (id, path, size, change time, analysis version), so
// only new or changed files are measured again. ok = 0: the file could not
// be decoded; its mixes use the tags instead.
@Entity(tableName = "sound_features", indices = [Index("songId")])
data class SoundFeaturesEntity(
    @PrimaryKey val key: String,
    val songId: Long,
    val ok: Boolean,
    val bpm: Float,
    val beatClarity: Float,
    val loudnessDb: Float,
    val dynamicDb: Float,
    val centroidHz: Float,
    val brightness: Float,
    val onsetRate: Float,
    val majorness: Float,
    val musicKey: Int,
    val analyzedAt: Long,
)

// What the online lyrics lookup found for one phone song (2.5.2): the
// lyrics as LRC text (word times as <mm:ss.xxx>) or plain text, or a miss
// (found = false, asked again after 14 days). track is OnlineLyrics.key:
// a checksum of the song's artist, title, path and length.
@Entity(tableName = "lyrics_lookups")
data class LyricsLookupEntity(
    @PrimaryKey val track: String,
    val text: String?,
    val found: Boolean,
    val updatedAt: Long,
)

data class PlaylistSummary(
    val id: Long,
    val name: String,
    val count: Int,
    val firstSongId: Long?,
    val updatedAt: Long,
)

@Dao
interface MusicDao {
    // ---- playlists ----
    @Query(
        """SELECT p.id, p.name, p.updatedAt,
           (SELECT COUNT(*) FROM playlist_songs s WHERE s.playlistId = p.id) AS count,
           (SELECT s.songId FROM playlist_songs s WHERE s.playlistId = p.id ORDER BY s.position LIMIT 1) AS firstSongId
           FROM playlists p ORDER BY p.updatedAt DESC""",
    )
    fun playlists(): Flow<List<PlaylistSummary>>

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :id ORDER BY position")
    fun playlistSongIds(id: Long): Flow<List<Long>>

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :id ORDER BY position")
    suspend fun playlistSongIdsNow(id: Long): List<Long>

    @Insert
    suspend fun insertPlaylist(p: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun renamePlaylist(id: Long, name: String, now: Long)

    @Query("UPDATE playlists SET updatedAt = :now WHERE id = :id")
    suspend fun touchPlaylist(id: Long, now: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistRow(id: Long)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :id")
    suspend fun clearPlaylist(id: Long)

    @Insert
    suspend fun insertPlaylistSongs(rows: List<PlaylistSongEntity>)

    @Transaction
    suspend fun deletePlaylist(id: Long) {
        clearPlaylist(id)
        deletePlaylistRow(id)
    }

    // Writes the whole order again; playlists are small.
    @Transaction
    suspend fun setPlaylistSongs(id: Long, songIds: List<Long>, now: Long) {
        clearPlaylist(id)
        insertPlaylistSongs(songIds.mapIndexed { i, s -> PlaylistSongEntity(id, i, s) })
        touchPlaylist(id, now)
    }

    @Transaction
    suspend fun addToPlaylist(id: Long, songIds: List<Long>, now: Long) {
        val current = playlistSongIdsNow(id)
        setPlaylistSongs(id, current + songIds.filter { it !in current }, now)
    }

    // ---- favorites ----
    @Query("SELECT songId FROM favorites ORDER BY addedAt DESC")
    fun favoriteIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(f: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE songId = :songId")
    suspend fun removeFavorite(songId: Long)

    // ---- liked catalog songs ----
    @Query("SELECT * FROM catalog_likes ORDER BY addedAt DESC")
    fun catalogLikes(): Flow<List<CatalogLikeEntity>>

    @Query("SELECT catalogId FROM catalog_likes")
    suspend fun catalogLikeIdsNow(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addCatalogLike(l: CatalogLikeEntity)

    @Query("DELETE FROM catalog_likes WHERE catalogId = :catalogId")
    suspend fun removeCatalogLike(catalogId: String)

    // ---- play stats ----
    @Query("SELECT * FROM play_stats")
    fun stats(): Flow<List<PlayStatEntity>>

    @Query("SELECT * FROM play_stats WHERE songId = :songId")
    suspend fun stat(songId: Long): PlayStatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putStat(s: PlayStatEntity)

    @Transaction
    suspend fun countPlay(songId: Long, now: Long) {
        val s = stat(songId)
        putStat(PlayStatEntity(songId, (s?.playCount ?: 0) + 1, now))
    }

    @Query("DELETE FROM play_stats")
    suspend fun clearStats()

    // ---- lyrics ----
    @Query("SELECT text FROM lyrics WHERE songId = :songId")
    suspend fun lyrics(songId: Long): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLyrics(l: LyricsEntity)

    @Query("DELETE FROM lyrics WHERE songId = :songId")
    suspend fun removeLyrics(songId: Long)

    @Query("SELECT text FROM catalog_lyrics WHERE catalogId = :catalogId")
    suspend fun catalogLyrics(catalogId: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putCatalogLyrics(l: CatalogLyricsEntity)

    @Query("DELETE FROM catalog_lyrics WHERE catalogId = :catalogId")
    suspend fun removeCatalogLyrics(catalogId: String)

    // ---- cover lookups (blocking: called from the cover threads) ----
    @Query("SELECT record FROM cover_lookups WHERE track = :track")
    fun coverLookup(track: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putCoverLookup(e: CoverLookupEntity)

    @Query("DELETE FROM cover_lookups WHERE track = :track")
    fun removeCoverLookup(track: String)

    @Query("DELETE FROM cover_lookups")
    fun clearCoverLookups()

    @Query("SELECT track, record, updatedAt FROM cover_lookups WHERE track IN (:tracks)")
    fun coverLookups(tracks: List<String>): List<CoverLookupEntity>

    @Query("SELECT songId FROM favorites")
    fun favoriteIdsNow(): List<Long>

    @Query("SELECT catalogId FROM catalog_likes")
    fun catalogLikeIdsBlocking(): List<String>

    @Query("SELECT songId FROM play_stats ORDER BY lastPlayed DESC LIMIT :n")
    fun recentSongIds(n: Int): List<Long>

    // ---- measured sound (Myket mixes) ----
    @Query("SELECT * FROM sound_features")
    fun soundFeatures(): Flow<List<SoundFeaturesEntity>>

    @Query("SELECT `key` FROM sound_features")
    suspend fun soundKeys(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSound(rows: List<SoundFeaturesEntity>)

    @Query("DELETE FROM sound_features WHERE `key` IN (:keys)")
    suspend fun removeSound(keys: List<String>)

    @Query("DELETE FROM sound_features")
    suspend fun clearSound()

    // ---- online lyrics lookups (2.5.2) ----
    @Query("SELECT * FROM lyrics_lookups WHERE track = :track")
    suspend fun lyricsLookup(track: String): LyricsLookupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLyricsLookup(row: LyricsLookupEntity)
}

@Database(
    entities = [
        PlaylistEntity::class, PlaylistSongEntity::class, FavoriteEntity::class, PlayStatEntity::class, LyricsEntity::class,
        CatalogLikeEntity::class, CatalogLyricsEntity::class, CoverLookupEntity::class, SoundFeaturesEntity::class,
        LyricsLookupEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
abstract class NavaDatabase : RoomDatabase() {
    abstract fun dao(): MusicDao

    companion object {
        fun create(context: Context): NavaDatabase =
            Room.databaseBuilder(context, NavaDatabase::class.java, "nava.db").addMigrations(*MIGRATIONS).build()

        // 1.5.2: likes and lyrics for Aviko Beat catalog songs. Nothing that
        // was saved before is touched.
        val CatalogLikesAndLyrics = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `catalog_likes` (`catalogId` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, " +
                        "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `coverUrl` TEXT NOT NULL, " +
                        "`audioUrl` TEXT NOT NULL, `durationSec` INTEGER NOT NULL, PRIMARY KEY(`catalogId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `catalog_lyrics` (`catalogId` TEXT NOT NULL, `text` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`catalogId`))",
                )
            }
        }

        // 1.5.3: cover lookup results move from small files into the database.
        val CoverLookups = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cover_lookups` (`track` TEXT NOT NULL, `record` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`track`))",
                )
            }
        }

        // 1.5.8: the measured sound of phone songs (Myket mixes). Nothing saved before is touched.
        val SoundFeatures = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sound_features` (`key` TEXT NOT NULL, `songId` INTEGER NOT NULL, `ok` INTEGER NOT NULL, " +
                        "`bpm` REAL NOT NULL, `beatClarity` REAL NOT NULL, `loudnessDb` REAL NOT NULL, `dynamicDb` REAL NOT NULL, " +
                        "`centroidHz` REAL NOT NULL, `brightness` REAL NOT NULL, `onsetRate` REAL NOT NULL, `majorness` REAL NOT NULL, " +
                        "`musicKey` INTEGER NOT NULL, `analyzedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_features_songId` ON `sound_features` (`songId`)")
            }
        }

        // 2.5.2: what the online lyrics lookup found. Nothing saved before is touched.
        val LyricsLookups = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `lyrics_lookups` (`track` TEXT NOT NULL, `text` TEXT, `found` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`track`))",
                )
            }
        }

        // 2.5.3: the cover and lyrics lookups match real download-site tags
        // now (artist in the title, uploader as artist, duplicated artists),
        // so the "nothing found" answers kept by earlier versions are dropped
        // once and those songs are asked again. Found covers and lyrics, and
        // everything the user saved, stay.
        val RetryMisses = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM `lyrics_lookups` WHERE `found` = 0")
                db.execSQL("DELETE FROM `cover_lookups` WHERE `record` LIKE 'miss:%'")
            }
        }

        // 2.5.4: online lyrics kept by 2.5.3 and earlier may be another
        // song's (2.5.3 took English lyrics named "Benji" for "Benji Ft Koorosh
        // - Bade To"), and covers not found then may be found now (channels
        // as artists, "|" titles, versions). Every kept online lyrics answer
        // (found or not) and every kept cover miss is dropped once; the
        // lyrics the user wrote (table lyrics), lyrics inside files and .lrc
        // files are not in lyrics_lookups and stay, as do found covers.
        val ForgetOnlineLyrics = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM `lyrics_lookups`")
                db.execSQL("DELETE FROM `cover_lookups` WHERE `record` LIKE 'miss:%'")
            }
        }

        val MIGRATIONS: Array<androidx.room.migration.Migration> get() = arrayOf(DropStations, CatalogLikesAndLyrics, CoverLookups, SoundFeatures, LyricsLookups, RetryMisses, ForgetOnlineLyrics)

        // 1.2.0 removed the radio and its saved stations.
        val DropStations = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS favorite_stations")
            }
        }
    }
}
