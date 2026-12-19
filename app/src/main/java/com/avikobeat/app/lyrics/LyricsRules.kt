package com.avikobeat.app.lyrics

// Who may add lyrics, and where a song's lyrics come from (1.5.3).
// Phone songs: the user's own lyrics, an .lrc next to the file, or the
// file's tags; the user can add, change and remove them.
// Aviko Beat (catalog) songs: only the lyrics the owner publishes with the
// song (lyricsUrl). Nothing can be added, and lyrics a user saved for a
// catalog song in 1.5.2 are kept in the database but never shown.
object LyricsRules {
    enum class Kind { PHONE, CATALOG, NONE }

    fun kind(songId: Long?, catalogId: String?): Kind = when {
        songId != null -> Kind.PHONE
        catalogId != null -> Kind.CATALOG
        else -> Kind.NONE
    }

    fun canEdit(kind: Kind): Boolean = kind == Kind.PHONE

    // The user's lyrics go here; null for catalog songs and nothing playing.
    fun target(songId: Long?, catalogId: String?): LyricsTarget? =
        if (canEdit(kind(songId, catalogId))) LyricsTarget(songId = songId) else null

    // The owner's lyrics file to read for a catalog song, or null (none
    // published, or the remote "lyrics" flag is off).
    fun catalogUrl(lyricsUrl: String?, flagOn: Boolean): String? =
        lyricsUrl?.takeIf { flagOn && it.isNotBlank() }

    // The empty lyrics view: phone songs keep the hint and «افزودن متن»;
    // catalog songs get only a plain title, no hint and no button.
    fun showsAddInEmpty(kind: Kind): Boolean = kind == Kind.PHONE
    fun showsHintInEmpty(kind: Kind): Boolean = kind == Kind.PHONE
}

// 2.5.1, the owner's rule: timed lyrics are shown (and follow the song)
// whenever any source has them; plain lyrics only when none has.
object LyricsChoice {
    fun pick(phone: List<Lyrics>, webSynced: Lyrics?, webPlain: Lyrics?): Lyrics? =
        phone.firstOrNull { it is Lyrics.Synced }
            ?: webSynced?.takeIf { it is Lyrics.Synced }
            ?: phone.firstOrNull()
            ?: webSynced
            ?: webPlain
}

// 2.5.2, the owner's rule: lyrics are looked up online only for a song with
// none of its own (nothing the user wrote, nothing inside the file, no .lrc
// next to it) and only while "Find lyrics online" is on. An online answer
// never replaces the user's or the file's lyrics.
object OnlineRule {
    fun asks(hasUserLyrics: Boolean, phone: List<Lyrics>, toggleOn: Boolean): Boolean =
        toggleOn && !hasUserLyrics && phone.isEmpty()
}
