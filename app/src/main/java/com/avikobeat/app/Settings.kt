package com.avikobeat.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { DARK, LIGHT, SYSTEM }
enum class Language { FA, EN, SYSTEM }

@Immutable
data class AppSettings(
    val theme: ThemeMode = ThemeMode.DARK,
    val language: Language = Language.FA,
    // Tint the player with colors taken from the cover.
    val artColors: Boolean = true,
    val haptics: Boolean = true,
    val onboarded: Boolean = false,
    // Shorter files (ringtones, voice notes) stay out of the library.
    val minDurationSec: Int = 30,
    // Fade between songs, in seconds; 0 = gapless, no fade.
    val crossfadeSec: Int = 0,
    val eqEnabled: Boolean = false,
    val eqPreset: Int = -1,
    // Band levels in millibels, comma separated; "" = flat.
    val eqBands: String = "",
    val bassBoost: Int = 0,
    // Look up missing covers online (only artist and title are sent).
    val onlineCovers: Boolean = true,
    // 2.5.2: look up lyrics online for phone songs that have none (only
    // artist, title, album and length are sent).
    val lyricsOnline: Boolean = true,
    // Calmer motion; also on when the phone's animations are off.
    val reduceMotion: Boolean = false,
    // Covers found online are kept on disk up to this size; the least
    // recently shown go first.
    // 1.5.3: 150 MB (was 200); liked and recent songs' covers always stay.
    val coverCacheMb: Int = COVER_CACHE_DEFAULT_MB,
    // The big player over the lock screen while a song plays (1.5.3).
    val lockScreenPlayer: Boolean = true,
)

const val COVER_CACHE_DEFAULT_MB = 150

// The saved cover space: 200 MB, the default up to 1.5.2 that every install
// wrote, becomes the new 150 MB default unless the user picked it.
fun coverCacheMb(saved: Int, userPicked: Boolean): Int =
    if (saved == 200 && !userPicked) COVER_CACHE_DEFAULT_MB else saved

// Small settings, kept in SharedPreferences and offered as a StateFlow.
object Settings {
    private lateinit var prefs: SharedPreferences
    private val state = MutableStateFlow(AppSettings())
    val flow: StateFlow<AppSettings> = state.asStateFlow()
    val value: AppSettings get() = state.value

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("nava", Context.MODE_PRIVATE)
        state.value = read()
    }

    private fun read() = AppSettings(
        theme = enumOr(prefs.getString("theme", null), ThemeMode.DARK),
        language = enumOr(prefs.getString("language", null), Language.FA),
        artColors = prefs.getBoolean("artColors", true),
        haptics = prefs.getBoolean("haptics", true),
        onboarded = prefs.getBoolean("onboarded", false),
        minDurationSec = prefs.getInt("minDurationSec", 30),
        crossfadeSec = prefs.getInt("crossfadeSec", 0),
        eqEnabled = prefs.getBoolean("eqEnabled", false),
        eqPreset = prefs.getInt("eqPreset", -1),
        eqBands = prefs.getString("eqBands", "") ?: "",
        bassBoost = prefs.getInt("bassBoost", 0),
        onlineCovers = prefs.getBoolean("onlineCovers", true),
        lyricsOnline = prefs.getBoolean("lyricsOnline", true),
        reduceMotion = prefs.getBoolean("reduceMotion", false),
        coverCacheMb = coverCacheMb(prefs.getInt("coverCacheMb", COVER_CACHE_DEFAULT_MB), "coverCacheMb" in prefs.getStringSet("userSet", emptySet()).orEmpty()),
        lockScreenPlayer = prefs.getBoolean("lockScreenPlayer", true),
    )

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default

    fun update(change: (AppSettings) -> AppSettings) {
        val prev = state.value
        val next = change(prev)
        // Settings the person chose keep their value over remote defaults.
        val chosen = changedKeys(prev, next)
        if (chosen.isNotEmpty()) prefs.edit().putStringSet("userSet", prefs.getStringSet("userSet", emptySet()).orEmpty() + chosen).apply()
        write(next)
    }

    // Defaults from the remote config, for the settings this person never
    // changed. Values were checked by RemoteConfigJson.
    fun applyRemoteDefaults(d: Map<String, Any>) {
        if (!::prefs.isInitialized || d.isEmpty()) return
        val mine = prefs.getStringSet("userSet", emptySet()).orEmpty()
        var s = state.value
        for ((k, v) in d) {
            if (k in mine) continue
            s = when (k) {
                "theme" -> s.copy(theme = enumOr(v as? String, s.theme))
                "language" -> s.copy(language = enumOr(v as? String, s.language))
                "artColors" -> (v as? Boolean)?.let { s.copy(artColors = it) } ?: s
                "haptics" -> (v as? Boolean)?.let { s.copy(haptics = it) } ?: s
                "onlineCovers" -> (v as? Boolean)?.let { s.copy(onlineCovers = it) } ?: s
                "lyricsOnline" -> (v as? Boolean)?.let { s.copy(lyricsOnline = it) } ?: s
                "reduceMotion" -> (v as? Boolean)?.let { s.copy(reduceMotion = it) } ?: s
                "lockScreenPlayer" -> (v as? Boolean)?.let { s.copy(lockScreenPlayer = it) } ?: s
                "crossfadeSec" -> (v as? Int)?.let { s.copy(crossfadeSec = it) } ?: s
                "minDurationSec" -> (v as? Int)?.let { s.copy(minDurationSec = it) } ?: s
                else -> s
            }
        }
        if (s != state.value) write(s)
    }

    fun changedKeys(a: AppSettings, b: AppSettings): Set<String> = buildSet {
        if (a.theme != b.theme) add("theme")
        if (a.language != b.language) add("language")
        if (a.artColors != b.artColors) add("artColors")
        if (a.haptics != b.haptics) add("haptics")
        if (a.onlineCovers != b.onlineCovers) add("onlineCovers")
        if (a.lyricsOnline != b.lyricsOnline) add("lyricsOnline")
        if (a.reduceMotion != b.reduceMotion) add("reduceMotion")
        if (a.lockScreenPlayer != b.lockScreenPlayer) add("lockScreenPlayer")
        if (a.coverCacheMb != b.coverCacheMb) add("coverCacheMb")
        if (a.crossfadeSec != b.crossfadeSec) add("crossfadeSec")
        if (a.minDurationSec != b.minDurationSec) add("minDurationSec")
    }

    private fun write(next: AppSettings) {
        state.value = next
        prefs.edit()
            .putString("theme", next.theme.name)
            .putString("language", next.language.name)
            .putBoolean("artColors", next.artColors)
            .putBoolean("haptics", next.haptics)
            .putBoolean("onboarded", next.onboarded)
            .putInt("minDurationSec", next.minDurationSec)
            .putInt("crossfadeSec", next.crossfadeSec)
            .putBoolean("eqEnabled", next.eqEnabled)
            .putInt("eqPreset", next.eqPreset)
            .putString("eqBands", next.eqBands)
            .putInt("bassBoost", next.bassBoost)
            .putBoolean("onlineCovers", next.onlineCovers)
            .putBoolean("lyricsOnline", next.lyricsOnline)
            .putBoolean("reduceMotion", next.reduceMotion)
            .putInt("coverCacheMb", next.coverCacheMb)
            .putBoolean("lockScreenPlayer", next.lockScreenPlayer)
            .apply()
    }

    // The saved queue is written often; it lives outside AppSettings.
    var savedQueue: String?
        get() = prefs.getString("queue", null)
        set(v) { prefs.edit().putString("queue", v).apply() }

}
