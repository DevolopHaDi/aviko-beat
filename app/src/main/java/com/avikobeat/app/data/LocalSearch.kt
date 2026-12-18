package com.avikobeat.app.data

// Search of the songs on the phone (the Myket build, which has no catalog to
// search). Every word typed must be in the title, artist or album, after
// folding Arabic/Persian letter forms and case; a Finglish or Persian
// spelling of a name matches through SoundSearch. Title hits first.
object LocalSearch {
    const val MAX = 200

    fun find(query: String, songs: List<Song>): List<Song> {
        val words = TextNorm.fold(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val hits = ArrayList<Pair<Int, Song>>()
        for (s in songs) {
            val title = TextNorm.fold(s.title)
            val artist = TextNorm.fold(s.artist)
            val album = TextNorm.fold(s.album)
            val all = "$title $artist $album"
            val rank = when {
                words.all { it in all } -> when {
                    title.startsWith(words.first()) -> 0
                    words.all { it in title } -> 1
                    words.all { it in artist } -> 2
                    else -> 3
                }
                SoundSearch.matches(query, s.title, s.artist, s.album) -> 4
                else -> continue
            }
            hits += rank to s
        }
        return hits.sortedWith(compareBy<Pair<Int, Song>> { it.first }.thenBy { TextNorm.fold(it.second.title) }).take(MAX).map { it.second }
    }
}
