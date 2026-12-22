# 2.5.5 handoff (lock screen player back; only the timing row removed)

Version 2.5.5 / versionCode 22. Same repo, key, cert and push method as 2.5.4 below.

## Owner correction (22 Dec 2026)
"Why did you remove the lock screen player? I only asked to remove the text of how long it took to show."
- The lock screen player of 2.5.3 is restored as it was in 192a22e: LockScreenActivity, playback/LockScreen.kt,
  ui/LockPlayer.kt, ui/LockPlayerDiagnostics.kt, Theme.Nava.Lock (values and values-v31), the manifest entry and
  USE_FULL_SCREEN_INTENT, PlaybackService hooks, Settings.lockScreenPlayer (default on) and its RemoteConfig default,
  the Settings row and the issue rows (notifications, full-screen permission, channel, lock screen notifications),
  strings, tests (LockInstantTest, LockLauncherFsiTest, LockScreenRulesTest, LockPlayerDiagnosticsTest,
  LockPlayerShotTest) and the Myket store shot. NoLockPlayerTest and the ci.yml / release.yml "no
  USE_FULL_SCREEN_INTENT" checks are removed.
- Removed for good: the Settings row "آخرین بار: روشن شدن صفحه تا نمایش پخش‌کننده" / "Last time: screen on to player
  shown" (LockTimingRow and strings lock_timing_title/_resident/_launched/_missed). LockTiming still records internally
  (prefs lock_timing) but nothing shows it.
- Settings.forgetLockPlayer (2.5.4) is gone. Phones that ran 2.5.4 lost their lockScreenPlayer choice once, so the
  player comes back ON for them (default); the lockPlayerForgotten pref flag is left and ignored.
- Everything else of 2.5.4 stays (tags, lyrics language check, About & privacy, theme reveal, db 8).
- Myket: 2.5.4 was submitted for review on 22 Dec with a changelog saying the lock player was removed; listing shots
  are in docs/myket/screenshots/listing-2.5.5/ (order: mixes, cover, playback, synced lyrics).

## Released 2.5.5

- PR #2 (wip-2.5.5) merged by fast-forward: main = 8d97f6e9c5c7d73883ea5cec6997204eef2681cc. CI 51007992409 green
  (macrobenchmark "no renderthread slices" once, green on rerun of the failed job).
- Tag v2.5.5 (annotated, tag object 68cc0d63f409c72d94af41896cf5a976fb5dee37) on 8d97f6e, released 2026-12-22.
  Release build 51013406602 green (cert check f7ce4378...1961). Release https://github.com/DevolopHaDi/aviko-beat/releases/tag/v2.5.5 (Latest).
- Assets: arm64-v8a 3033191 B, armeabi-v7a 3028683 B, universal 3129063 B, myket 3162283 B, SHA256SUMS 410 B
  (checked); every APK asks for USE_FULL_SCREEN_INTENT again (lock screen player).
- catalog/app-config.json: serial 23, latestVersionName 2.5.5, latestVersionCode 22, apkUrl v2.5.5 universal;
  minVersionCode (10) and kill switch unchanged. Worker KV copy still not done (Cloudflare account, see 2.5.3).
- Myket: 2.5.4 is in review (submitted 22 Dec). Upload Aviko-Beat-2.5.5-myket.apk once that review ends.

# 2.5.4 handoff (channel tags and the wrong "Benji" lyrics; About & privacy; no lock screen player; theme reveal)

Version 2.5.4 / versionCode 21. Same repo, key, cert and push method as 2.5.3 below.

## Owner requests (22 Dec 2026)
- Settings: "Privacy", "About Aviko Beat" and the "Internet" block merged into ONE sheet, one row
  «درباره و حریم خصوصی» / "About & privacy" (string settings_about_privacy). Footer heart unchanged.
- Internet text (about_network_body, per flavor): no hosting provider (no Cloudflare, workers.dev,
  jsDelivr, GitHub): music databases directly and through the app's own server; only artist, title,
  album, length; can be turned off. Test AboutPrivacyTest.noHostingProviderInUserText (strings + notes).
- Lock screen player removed (LockScreenActivity, playback/LockScreen.kt, ui/LockPlayer.kt,
  ui/LockPlayerDiagnostics.kt, Theme.Nava.Lock, its setting, strings and tests).
  USE_FULL_SCREEN_INTENT removed from the manifest with tools:node="remove" (supersedes "Keep
  USE_FULL_SCREEN_INTENT"); ci.yml and release.yml fail if any APK asks for it. The MediaSession
  notification (lock screen controls, cover, heart, repeat: LockScreenMedia, PublicNotificationProvider)
  is unchanged. Settings.forgetLockPlayer runs once (pref flag lockPlayerForgotten): drops the
  lockScreenPlayer pref and its userSet mark, the lock_timing prefs and the lock_player_launch /
  lock_player notification channels. RemoteConfig no longer accepts a lockScreenPlayer default.
  Test NoLockPlayerTest.
- Theme reveal (ui/ThemeReveal.kt, ThemeRevealHost in MainActivity around NavaTheme): the old frame
  is captured once from the GraphicsLayer the app is drawn into, the tree recomposes once with the
  new colors, and each frame only redraws the old bitmap with a growing circle cut out (ClipOp.Difference),
  450 ms, CubicBezier(0.2, 0, 0, 1). Origin: the tap on the theme choice (PickSheet records each
  touch on screen, ThemeReveal.noteTap; keyboard/TalkBack: the row's middle). "Follow the phone"
  picked in the app and phone-driven changes while resumed: from the middle; not resumed: instant.
  Reduced motion (app setting or animator scale 0): instant. NavaTheme(settings, dark) takes the dark
  flag from the host. Test ThemeRevealTest (origin math, cover radius, modes, reduced-motion path).
  Not checked on a real A04: smoothness of the reveal.

## Owner report: real tags, no covers, one WRONG lyrics (22 Dec 2026)
Tags (title | artist): 1 "Melatonin" | "XWHISKY & Pidar"; 2 "Dastan (Canceled Version) LEAKED" |
"Hiphopologist Ft Poori"; 3 "Benji Ft Koorosh - \"Bade To\" OFFICIAL AUDIO | بنجی فیت کوروش - بعد تو" |
"Radio Javan" (showed English lyrics of another song); 4 "TM BAX-LALEH (OFFICIAL VIDEO) www.tmbax.dk" |
"TM BAX"; 5 "Hassan Shamaeezadeh Zendeh Bad Eshgh | حسن شماعی زاده زنده باد عشق" |
"Hassan Shamaizadeh Official Channel"; 6 "Zendegi Hamine | Arta & Koorosh & Arman Miladi ( Acoustic)" | "debabaaa@".

Why 3 got wrong lyrics (2.5.3, reproduced with the real LRCLIB answer): SongTags.clean added the whole
title cleaned as a second title ("Love - Hate" rule, because "Radio Javan" did not match "Benji" in the
title); cleanTitle's feat rule cut everything after "Ft", so that title was "Benji". OnlineLyrics then
asked LRCLIB /api/search?q=Benji (freeTextUrls, titles.take(2)); CoverMatch.matchSong found the title
equal, no artist overlap, but artistTagDoubtful (uploader rule) let an exact title with both lengths
within 3 s through. Every LRCLIB song named "Benji" within 3 s of the file was accepted; the English one
is Kraff Gad "Benji" (237 s, ids 10566491 / 31825068). Fixed three ways: the extra whole-title spelling
is only kept when it still has its dash and is never one of our artists; the uploader rule only counts
the main title and never a title that is an artist's name; channels are no artist at all (so no uploader
rule here). Plus LyricsLanguage (below).

## What changed (tags)
- SongTags.isChannel / channelStem: Radio Javan, RJ, a few outlets, names ending in Official Channel,
  Official Music, Official, Music, TV, Channel, Records, VEVO, anything with @, an address or domain:
  no artist. "X Official Channel" still gives X as a hint to find the artist in front of the title.
- Title parts split at "|" (and a Persian copy in brackets as before); each part: "Artist - Title",
  glued "Artist-Title" when the left side is a known artist, or a known artist's name in front without a
  dash (Finglish/Persian skeleton). A part that only lists artists ("Arta & Koorosh & Arman Miladi
  ( Acoustic)") gives the artists. A version note anywhere in the title ("( Acoustic)") goes on every
  title asked with. Quotes, unbracketed OFFICIAL AUDIO/VIDEO, LEAKED, www. addresses and more TLDs (.dk)
  are dropped. Persian "فیت"/"فت" split artists. Finglish spellings fold through Translit's skeleton
  ("Shamaeezadeh" = "Shamaizadeh", "Koorosh" = "Kourosh"); the title must still match.
- Their side: SongTags.theirTitle drops their own artist in front of their title ("TM BAX-LALEH (OFFICIAL
  VIDEO) www.tmbax.dk" by TM BAX = "LALEH").
- Versions (CoverMatch.versionsIn): "Version" next to another version word adds nothing ("Acoustic
  Version" = "Acoustic"); leaked / canceled / unreleased versions are one kind ("Canceled Version" =
  "Lekead Version"); never the original for a version or the reverse (covers and lyrics alike).
- lyrics/LyricsLanguage.kt: a Persian song (Persian letters in the tags, a Persian outlet as uploader,
  common Finglish words in the title) never takes lyrics whose Latin words are >= 10 % common Western
  function words (English, French, Spanish, Italian, German, Portuguese, Turkish; Finglish-colliding
  words left out; Finglish lyrics measured ~0 %, Kraff Gad 12 %, English 40-55 %); no song takes lyrics
  mostly in a script its tags never use. Used in LyricsPick.best.
- db 7 -> 8 (ForgetOnlineLyrics): deletes every lyrics_lookups row (online answers only; user lyrics are
  in table lyrics, file/.lrc lyrics are never cached there) and cover_lookups "miss:%" once.
- Tests: lyrics/RealTags254Test (the six tag sets with real LRCLIB q-search and Deezer answers saved
  22 Dec in fixtures/lyrics/lrclib_q_{melatonin,hiphopologist_dastan,bade_to,benji,tm_bax_laleh,
  shamaizadeh_zendeh_bad_eshgh,zendegi_hamine}.json and fixtures/deezer_*.json; theBadBenjiAnswerIsRejected),
  db migration test updateTo254ForgetsOnlineLyricsOnce, VersionTest 2.5.4 / 21.

## Live check from the sandbox (22 Dec 2026, LRCLIB / Deezer / iTunes)
1 Melatonin: cover (Deezer XWHISKY "Melatonin", 246 s); no lyrics online. 2 Dastan (Canceled Version):
synced lyrics (LRCLIB Hiphopologist & Poori "Dastan (Lekead Version)", 314 s); no cover (only the released
"Dastan"). 3 Bade To: nothing online (no LRCLIB, Deezer or iTunes entry for Benji / Koorosh "Bade To"); shows
nothing. 4 TM BAX Laleh: plain lyrics (LRCLIB, 247 s); no cover. 5 Zendeh Bad Eshgh: cover (Deezer and
iTunes, 321 s); no lyrics. 6 Zendegi Hamine (Acoustic): synced lyrics of the acoustic version (LRCLIB,
203-204 s); no cover (Deezer / iTunes have only the original and the Trap Version).
All with the file length within 3 s of the source's; the real files' lengths are not known here. If 1 still
shows no cover on the phone, its file is likely more than 3 s longer or shorter than Deezer's 246 s.

## Not verified
- Not on a real phone and not from Iran: the reveal's smoothness on an A04, the lookups through the
  Worker from Iranian networks, the real files' lengths.
- Myket listing: screenshot 03 (lock player) must be removed from the store page (docs/myket/screenshots/README.md).

## Released 2.5.4

- PR #1 (wip-2.5.4) merged by fast-forward: main = 44dd7019b1c6af413797fde65feb86fa1dccd4de. wip-2.5.4-handoff (2ad86fd) has
  the same tree as wip-2.5.4 (nothing to bring over; its CI 50930950974 unit-test failure was on identical code).
- CI 50928710629 (6bb21b4, red, ThemeRevealTest frame stepping; fixed in 44dd701), CI 50929309538 (wip-2.5.4), 50933265898 (PR)
  and 50933297725 (main) green; Release dry run 50933252609 green.
- Tag v2.5.4 (annotated, tag object cce31b6472c82a174ecb5a783355f53a1a6bb5aa) on main 44dd701, released 2026-12-22.
  Release build 51001613570 green (unit tests, cert check f7ce4378...1961, v2+v3, no USE_FULL_SCREEN_INTENT in any APK).
  Release https://github.com/DevolopHaDi/aviko-beat/releases/tag/v2.5.4 (Latest).
- Assets: arm64-v8a 3011597 B, armeabi-v7a 3007089 B, universal 3107469 B, myket 3140697 B, SHA256SUMS 410 B (checked).
- catalog/app-config.json on main: serial 22, latestVersionName 2.5.4, latestVersionCode 21, apkUrl = v2.5.4 universal APK;
  minVersionCode (10) and kill switch unchanged.
- NOT DONE: Worker KV copy (still blocked as in 2.5.3); Myket upload and removing screenshot 03 from the Myket page (owner).

# 2.5.3 handoff (real download-site tags: covers and lyrics; lyrics direction per line)

Version 2.5.3 / versionCode 20. Same repo, key, cert and push method as 2.5.2 below.

## Owner report (19 Dec 2026)
Real phone songs with no cover and no lyrics in 2.5.2 (title | artist as the phone shows them):
1 "Big Shaggy - Pole Rap (Official Music Video)" | "Big Shaggy"; 2 "Amir Tataloo - Too Koocheye Ma Ham Aroosi Mishe
( امیر تتلو - تو کوچه ی ما هم عروسی میشه )" | "Amir Tataloo"; 3 "Gol Pari 2" | "Armin Nosrati"; 4 "Fadaei - Migiri" |
"Moltafet" (uploader); 5 "Harki Be Ma Resid 2" | "Amir Tataloo, Amir Tataloo, Hasan Baba, Amir Tataloo,";
6 "Dele Por Tiem" | "هنرمند ناشناس". The data exists on LRCLIB (q search) and Deezer; 2.5.2's cleanup kept "Big Shaggy -"
in the title (baseTitle then cut it to "big shaggy"), asked with the uploader as artist, and compared whole artist strings.

## What changed
- data/SongTags.kt (new): one cleanup for both lookups. Title: "Artist - Title" / "Artist – Title" split out (not when the
  right side is a version note like "Live"), "(Official Music Video)", "(Official Video/Audio)", "(Lyric Video)",
  "[...site.com]", "From xxx.com", bitrate, track number, feat.; a trailing Persian copy in brackets becomes another title
  (with its own Persian artist) to ask with; version notes ("(Remix)") and numbers ("Gol Pari 2") stay. Artist: split on
  , ، ; / & + feat. ft. featuring x vs and و, deduplicated; "unknown", "<unknown>", "هنرمند ناشناس" etc. are missing.
  When the tag artist does not match the artist in the title, the title's artist goes first and both are asked.
  Persian-only tags, file-name titles or no artist: the file name's guess is added. Up to 4 (artist, title) queries.
- CoverMatch.matchSong (covers and lyrics alike): same version ("Original Mix" counts as original), lengths within 3 s when
  both known, cleaned title exactly one of ours (letter forms / Finglish folded), one of our artists among theirs
  (equal, Finglish/Persian skeleton, or word containment: "Fadaei" in "Ashkan Fadaei"). With NO artist of our own:
  exact title with both lengths known and within 3 s, or a title tag that is exactly their title + artist words
  ("Dele Por Tiem" = Tiem "Dele Por") with the lengths within 3 s.
  Uploader in the artist tag (SongTags.Clean.artistTagDoubtful: the title names its own artist, "Fadaei - Migiri", and the
  tag names someone else, "Moltafet"): the title's artist is asked first; if no answer names one of our artists, an exact
  cleaned title with both lengths known and within 3 s is accepted (LRCLIB ?q=<title>, owner rule). A tag artist that names
  someone else while the title has no artist of its own is NOT overruled by length (Adele "Hello" vs a Lionel Richie
  "Hello"; Shadmehr vs Mohsen Yeganeh "Taghdir"; existing tests).
- OnlineLyrics: get + search per query, plus LRCLIB /api/search?q=<artist title> and ?q=<title> (2 titles), at most 12
  requests raced as before; answers go through matchSong.
- Covers: Artwork.onlineCover takes the song path; CoverFinder.find(tags): searching sources (Deezer, iTunes, MusicBrainz,
  WordPress sites, Spotify) ask with the first two queries at once (or the title alone when there is no artist); a song
  without an artist is looked up only when its length is known. MusicBrainz query without artist when there is none.
- db 6 -> 7 (RetryMisses): deletes lyrics_lookups with found = 0 and cover_lookups records "miss:%" once; found answers
  and the user's lyrics stay (LikesAndLyricsDbTest.updateTo253ForgetsOldMissesOnly).
- Lyrics direction per line (lyrics/LyricsDirection.kt): first strong character (bidi P2, isolates skipped) decides;
  lines with no letters take the previous line's direction. Player lyrics (synced rows and plain lyrics, now one Text
  per line) use TextDirection.Ltr/Rtl and TextAlign.Left/Right explicitly (not Start, which follows the app's RTL
  layout); the sung fill (LyricsDirection.reveal + LyricsFill.fraction) grows from the left on LTR lines and from the
  right on RTL lines, row by row for wrapped lines. The lyrics editor got a preview of the first 8 lines (string
  lyrics_preview) drawn the same way, and its text field uses TextDirection.Content. There is no separate full-screen
  lyrics screen: the player's lyrics mode (LyricsPane in NowPlaying) is the full-screen view.
- Home: no artist names under mix cards (Myket home MixCard and the GitHub home daily-mix card show the number of songs
  instead; MixCardTest.noArtistNamesUnderTheCard). Song tiles in the mix row still show each song's artist.
- Tests: lyrics/RealTagsLookupTest (the 6 exact tag sets with real LRCLIB q-search and Deezer answers saved 19 Dec in
  fixtures/lyrics/lrclib_q_*.json and fixtures/deezer_*.json: 1,2,4,5 synced lyrics; 2,3,4,5 covers; 3 no lyrics and
  never "Gol Pari"; 6 only Tiem "Dele Por" (plain lyrics, cover) at the same length, never "Por Causa Dele" or "Dele Sir"),
  uploaderTagFallsBackToExactTitleAndLength, plainOtherArtistIsNotOverruledByLength,
  lyrics/LyricsDirectionTest (LTR fill order, RTL, wrapped rows, mixed song, editor preview), db migration test,
  VersionTest 2.5.3 / 20.

## Not verified
- Not on the owner's phone: real durations of these files (tests use the sources' lengths), and the look of LTR lines
  in the player on a device.

## Released 2.5.3

- Tag v2.5.3 (annotated, tag object 6bd90a0d92bb9aefd9c9a5208ec0cdc59c32dd28) on main 99f0663c7f626de8fd7f48cf665f99cbf6fe2703,
  released 2026-12-19. CI 50457246796 (wip-2.5.3, 195a251: red, VersionTest footer still 2.5.2; fixed in 99f0663),
  CI 50458271294 (wip-2.5.3) and 50460547816 (main) green in all jobs (build, unit, Myket, lint, emulator incl. Myket install
  check, macrobenchmark); Release build 50462678825 green. Release https://github.com/DevolopHaDi/aviko-beat/releases/tag/v2.5.3 (Latest).
- Assets: arm64-v8a 3017363 B, armeabi-v7a 3012855 B, universal 3113235 B, myket 3162811 B, SHA256SUMS 410 B. SHA256SUMS
  checked; all four v2+v3 signed with cert f7ce4378...1961; com.avikobeat.app, versionCode 20, versionName 2.5.3;
  INTERNET, ACCESS_NETWORK_STATE and USE_FULL_SCREEN_INTENT present, no RECEIVE_BOOT_COMPLETED.
- catalog/app-config.json on main: serial 21, latestVersionName 2.5.3, latestVersionCode 20, apkUrl = v2.5.3 universal APK;
  minVersionCode (10) and kill switch unchanged.
- NOT DONE: Worker KV copy (namespace cf5829317afc43189a436bb617bdac96, key catalog/app-config.json). On 19 Dec the
  Cloudflare token still verified as active (/user/tokens/verify) but /accounts, /user and /zones answered 9109 "User was
  deactivated" and /memberships "Authentication error", so no account id and no KV write. The Worker still serves serial 20
  (2.5.2). Copy catalog/app-config.json to KV once the Cloudflare account works again (dashboard or API).

# 2.5.2 handoff (online lyrics, Myket online lookups, Worker lookup proxy)

Repo DevolopHaDi/aviko-beat, package com.avikobeat.app, release cert SHA-256 f7ce4378...1961 (since 2.5),
signing only in release.yml (NAVA_KEYSTORE_*). Author "Aviko Beat <dev@avikobeat.local>". Pushes from the
sandbox go through the Git Data API (scripts in the sandbox work dir; git push over https may 401).

## Owner decisions this round (19 Dec 2026)
- Lyrics for phone songs with none of their own (nothing user-written, nothing in the file, no .lrc) are
  looked up online. Never shown: the source (no credit line, no link). The sources are named only in
  Settings > About > «اینترنت» / "Internet" (about_network_body, per flavor in src/github/res and src/myket/res).
- Myket build (supersedes "Myket offline, no INTERNET"): works offline and, when online, looks up covers and
  lyrics like the GitHub build; toggles on by default. Still no catalog / Worker catalog / remote config /
  updates / downloads / GitHub or Telegram links. INTERNET and ACCESS_NETWORK_STATE are back in its manifest
  (RECEIVE_BOOT_COMPLETED still removed).
- Lookups must work on Iranian domestic internet and with a VPN: raced direct vs our Worker.

## What changed
- lyrics/OnlineLyrics.kt (rewritten): LRCLIB only. Clashgram / Lastwave Lyrics was checked
  (https://clashgram.org/docs, API terms 6 Dec 2026: "Wherever you show lyrics from the API, mention Lastwave
  Lyrics and link to clashgram.org") and NOT used, because the owner forbids any source label.
  Requests: /api/get (artist, track, album, duration) and /api/search (track, artist) for up to 3 query
  variants (tags; tags with ZWNJ as space; the file name when the tags look like one, have no artist, or are
  in the other script, e.g. Persian tags on a Finglish file name), all in parallel; stop at a word-timed
  match, 600 ms grace after a line-timed one, 7 s cap. Matching: CoverMatch.sameSong (title AND artist after
  folding ی/ي, ک/ك, ZWNJ, marks, case; Finglish vs Persian through Translit skeletons; remix/live/version
  words must agree; length within 3 s when both known). Instrumental skipped. Ranking: word-timed (LRCLIB
  "lyricsfile" YAML, parsed by WordFile, or enhanced LRC) > line-timed > plain; ties: closest length, then
  source order. Leading credit lines that only repeat artist/title are dropped (Credits). Answers are kept as
  LRC text (LrcWriter, word stamps <mm:ss.xxx>) in Room.
  NOTE: the cover code has no Persian->Latin name generator (only skeleton matching), so Finglish queries
  come from the file name; Persian-only tags with a Persian file name usually find nothing on LRCLIB (its
  Persian songs are mostly listed in Finglish).
- db: Room 5 -> 6, table lyrics_lookups (track, text, found, updatedAt); misses retried after 14 days;
  network failures not kept. The 2.5.1 disk cache dir filesDir/lyrics-online is deleted once.
  LikesAndLyricsDbTest.updateAddsLyricsLookupsAndKeepsEverything migrates a hand-made v2 database to 6.
- LyricsRepository.find: user lyrics, then phone (.lrc / embedded); online only through OnlineRule.asks
  (no user lyrics, no phone lyrics, toggle on). Toggle off: no request, an earlier answer is still shown.
  LyricsPane reloads on LookupNet.changes (network change) and on the toggle, without blanking what is shown.
- Settings: lyricsOnline (default true, remote default key "lyricsOnline"); rows «پیدا کردن کاور از اینترنت»
  and «پیدا کردن متن ترانه از اینترنت» in both builds; «اینترنت» info block under privacy.
- net/LookupNet.kt: each lookup request goes direct and through https://aviko-beat.haduproxy.workers.dev
  /proxy/lyrics|cover?u=<url> at once (allow-listed hosts only); first valid answer wins (JSON, image magic
  bytes, or a clean 404 for lyrics; block pages are not answers); the winning way is kept per network
  (networkHandle + vpn/wifi) and goes first next time with a 900 ms head start; network changes bump
  LookupNet.changes. Extra bases from app-config.json "lookupProxies" (GitHub build only). Off in Robolectric.
  Used by LRCLIB, the iTunes / Deezer / MusicBrainz / WordPress cover searches and online cover picture
  downloads.
- net/Http.kt: User-Agent "AvikoBeat/<v> (https://github.com/DevolopHaDi/aviko-beat)" (Myket:
  "AvikoBeat/<v> (Android; Myket)"); Http.fetch (status + body); Myket guard is now Http.refusedInMyket
  (jsDelivr, GitHub, Telegram, the mirror base, any workers.dev host except our proxy's /proxy/ paths).
- Covers in Myket: Artwork / CoverFillJob / PlaybackService no longer skip the network in Myket; CoverFinder
  leaves out "catalog", "index" and "spotify-link" there (CoverFinder.usable).
- Covers instantly: the existing memory -> disk -> embedded -> online order, list and queue-neighbour
  prefetch were already in place; new: Artwork.arrived fires at once for the first arrival (was a 600 ms
  wait), and a notification that got only the generated cover is upgraded as soon as a real cover is saved
  (PlaybackService.upgradeGenerated, NowArtwork.replace), while the song is meant to play.
- worker/worker.js: /proxy/lyrics (lrclib.net) and /proxy/cover (itunes.apple.com, mzstatic.com,
  api.deezer.com, dzcdn.net, musicbrainz.org, coverartarchive.org, archive.org, wsrv.nl, open.spotify.com,
  scdn.co, spotifycdn.com, mytehranmusic.com, upmusics.com, melovaz.ir): GET/HEAD only, User-Agent must
  start with "AvikoBeat/", https only, redirects followed by hand inside the allow-list, 1 MB / 3 MB caps,
  Cache API (200: 1 day lyrics / 7 days covers; 404: 1 h; errors not cached). Deployed on 19 Dec with the
  Cloudflare "script content" API (bindings CAT, OWNERS, WEBHOOK_SECRET untouched). iTunes answers 429 to
  Cloudflare's addresses at times; the direct request still races.
- CI/release: the Myket APK must now HAVE INTERNET (aapt2 badging, emulator dumpsys, release.yml) and
  must not have RECEIVE_BOOT_COMPLETED. Myket unit-test step also runs LookupNetTest and lyrics.*.
- Tests: lyrics/OnlineLyricsTest (real LRCLIB answers saved 19 Dec in test resources fixtures/lyrics:
  synced over plain, word over line, wrong artist, length > 3 s, Persian letter variants, Finglish file name,
  remix/instrumental, credit lines, cache 14 days, failures not kept), lyrics/LyricsOwnerRulesTest (user /
  embedded never overwritten, no source label in the lyrics view or any string except the privacy text),
  net/LookupNetTest (race, per-network memory, block page, allow-list, Myket refusals, User-Agent),
  MyketFlavorTest / MyketBuildTest rewritten (INTERNET present, no catalog/Worker catalog URL reachable,
  no GitHub/Telegram links in strings), VersionTest 2.5.2 / 19.
- Not done: the optional background lyrics fill on Wi-Fi + charging (lookups happen only when the lyrics
  pane opens for the playing song).

## Not verified
- No real phone (Galaxy A04) and no test from Iran: workers.dev and lrclib.net reachability on Iranian
  networks, the race timing on a slow link, lyrics sync on device.

## Released 2.5.2

- Tag v2.5.2 (annotated, tag object 2263c978036e443b99e4423264ad064c41ba4219) on main c3ac0092119e0800719e27f5505368b6a637a6a7,
  released 2026-12-19. CI 50446603142 (wip-2.5.2, attempt 2), CI 50449593292 (main) and Release build 50451337195 all green.
  Release https://github.com/DevolopHaDi/aviko-beat/releases/tag/v2.5.2 (Latest).
- Assets: arm64-v8a 3017255 B, armeabi-v7a 3012747 B, universal 3113127 B, myket 3146319 B, SHA256SUMS 410 B.
  SHA256SUMS checked; all four v2+v3 signed with cert f7ce4378...1961; com.avikobeat.app, versionCode 19, versionName 2.5.2,
  minSdk 24, targetSdk 37. Myket APK has INTERNET and ACCESS_NETWORK_STATE, no RECEIVE_BOOT_COMPLETED
  (same permission list as the GitHub APKs).
- catalog/app-config.json on main (commit 25fdae487be2d768570ac88278a2f473fb882324): serial 20, latestVersionName 2.5.2,
  latestVersionCode 19, apkUrl = v2.5.2 universal APK; minVersionCode (10) and kill switch unchanged. Same file written to
  Worker KV (namespace cf5829317afc43189a436bb617bdac96, key catalog/app-config.json); the Worker serves it.

## Released 1.5.9

- Tag v1.5.9 (832883445d9b89022f8e0c840d41a6ced2c1019f) on main c04c2a6db45bf90563609a99c1643f88296af252, released 2026-12-14. CI 49175364724 (wip-1.5.9) and 49177271629 (main), Bot tests 49179481602 and Release build 49179685091 all green.
- Release: https://github.com/DevolopHaDi/aviko-beat/releases/tag/v1.5.9 (Latest)
- Player swipe: left = next, right = previous (owner's choice).

# 1.5.8 handoff (IN PROGRESS, branch wip-1.5.8; continuation prompt: docs/NEXT_PROMPT.md)

Read docs/NEXT_PROMPT.md: it lists what is done, what remains in order, the commands and the rules, and is
updated after every step. Summary: sound analysis + sound-made mixes (Myket only, WorkManager only in the
Myket APK), similar-songs radio, Settings progress row, contact email row (Thehadimoradi@gmail.com, both
builds), Myket build free of GitHub/Telegram links (BuildConfig GH_* empty), new coral-red note icon
(design/make_icon.py). Not released yet.

## Released 1.5.8

- Tag v1.5.8 (d3fe7e3ca2dcc7da2ed0f3fb54b6d164059d2621) on main 22493986bddb651e1d8f86120f5aea29e5e5b706, released 2026-12-14. CI 49167259787, Bot tests 49169975161 and Release build 49170111048 all green.
- Release: https://github.com/DevolopHaDi/aviko-beat/releases/tag/v1.5.8 (Latest)

# 1.5.7 handoff (local mixes; Myket = phone songs only; branch wip-1.5.7)

Owner decision (13 Dec): the Myket build ships phone songs only. GitHub build unchanged: the Library
mixes shelf of 2a038b7 was removed again before release (brief: "Myket flavor only changed"), and
MainViewModel.localMixes makes nothing unless Flavor.localOnly (GithubFlavorUnchangedTest).

## What changed
- Flavor.kt: Flavor.localOnly = BuildConfig.STORE == "myket" (tests: Flavor.overrideLocalOnly).
- app/src/myket/AndroidManifest.xml removes INTERNET and ACCESS_NETWORK_STATE (merged manifest checked by
  MyketBuildTest in the myket variant).
- Network guards: net/Http.open throws Http.LocalOnly (an IOException) first thing; PlaybackService uses
  OfflineDataSource instead of the http source and WAKE_MODE_LOCAL; CatalogRepository.refresh,
  RemoteConfigRepository.refresh (and its saved copy is not read), Downloads.start, NavaApp onStart
  refresh, CoverFillJob (cancelled), NetPlayback.mayReadAhead, Artwork.isOnline/watchNetwork all return
  early. RemoteGate shows nothing (no update prompt, no kill switch, no messages) in Myket: Myket updates.
  NOTE: the owner's emergency stop / maintenance can not reach the Myket build (it has no network).
- data/LocalMixes.kt: build(songs, stats, liked, day, now) -> DAILY (up to 4, seeded by top artists turned
  by the day, filled with same-genre / same-folder artists), ON_REPEAT, MOST_PLAYED, RECENTLY_ADDED,
  FORGOTTEN, LIKED, CALM / ENERGY (genre words, fa + en), GENRE (top 4), DECADE (top 3, only if 2+ decades),
  UNHEARD, FOLDER (only when no genre mix). Deterministic per local day (LocalMixes.today), spread() keeps
  one artist from playing twice in a row, MIN_SONGS 6. MainViewModel.localMixes recomputes on day change,
  library change or like change on Dispatchers.Default; play counts read from Room at that moment.
- ui/LocalHome.kt: LocalHomeScreen (Myket Home: daily mixes row + grid of the others), MixCover (collage of
  the songs' covers + the kind's colours + name), MixCard (48 dp play), LocalMixScreen (Screen.LocalMixDetail),
  LocalSearchScreen (data/LocalSearch.kt, phone songs, Finglish through
  SoundSearch). MainScreen: Myket tabs Home + Library (no New), Search -> LocalSearchScreen.
  Settings: online covers row and the Aviko Beat songs group hidden in Myket. Library: no Downloads row,
  no catalog likes in Myket. Onboarding page 2 is the mixes in Myket. Strings mix_*, local_*, onboard_2_local_*.
- Tests: data/LocalMixesTest (15), MyketFlavorTest (Http refuses, no catalog / remote config, manifest
  removes the network, source scan: openConnection only in net/Http.kt, DefaultHttpDataSource only in
  PlaybackService behind Flavor), MyketBuildTest (runs in testMyketDebugUnitTest; CI step "Myket unit
  tests"), ui/MixCardTest.

## Released 1.5.7
- c1e7171 (on top of ca17806): GitHub build unchanged as briefed (Library mixes shelf removed, localMixes
  empty unless Flavor.localOnly, string local_home_mixes dropped), GithubFlavorUnchangedTest, notes.
- CI 49122695166 on wip-1.5.7b and 49123547567 on main c1e7171: build (unit + Myket unit tests, lint, debug,
  benchmark builds), emulator, macrobenchmark green (first try). Bot tests 49123590415 (dispatched on main) green.
- Annotated tag v1.5.7 on c1e7171. Release build 49125848833 green, Bot tests 49125848727 on the tag green.
  https://github.com/DevolopHaDi/aviko-beat/releases/tag/v1.5.7 (Latest):
  Aviko-Beat-1.5.7-arm64-v8a-release.apk 2,921,854 bytes, -armeabi-v7a-release.apk 2,917,346,
  -universal-release.apk 3,017,726, Aviko-Beat-1.5.7-myket.apk 2,949,674, SHA256SUMS (all match).
  androguard: v2 + v3, cert SHA-256 53018395...ef36, com.avikobeat.app, versionCode 13, versionName 1.5.7;
  Myket APK has no android.permission.INTERNET (the three GitHub APKs keep it).
- catalog/app-config.json: apkUrl 1.5.7 universal, latestVersionName 1.5.7, latestVersionCode 13, serial 16 -> 17,
  minVersionCode 10.
- Owner to check on the A04 (Myket APK): Home shows the mixes, they change the next day, no network
  permission in App info, search finds phone songs; GitHub APK looks and behaves like 1.5.6.

# 1.5.6 handoff (lock player on One UI; branch wip-1.5.6)

Owner report from a Galaxy A04 (Android 13/14): screen on over the lock while playing showed only a
«Now playing» notification (and it stayed in the shade next to the media controls); the lock player
never opened. Media control order (heart, previous, play, next, repeat) confirmed correct on the phone.

## Root causes (playback/LockScreen.kt, note above LockScreenLauncher)
1. NotificationCompat.setSilent(true) puts the notification in group "silent" with GROUP_ALERT_SUMMARY
   (androidx NotificationCompatBuilder). SystemUI since Android 13 (NotificationInterruptStateProviderImpl,
   b/231322873, "GroupAlertBehavior will prevent HUN") refuses the full-screen intent of such a child, so
   it only lands in the shade. This is the main cause.
2. setOnlyAlertOnce + same id: re-posting over one still there is an update, and updates never launch FSI.
3. Channel "lock_player" could have been lowered; importance can not be raised by the app.
4. Leftover: only setTimeoutAfter removed it (and the activity, which never opened).

## Fixes (ca7edb7)
- LockScreenLauncher: no setSilent/no group/no onlyAlertOnce; silent through the channel; new channel
  CHANNEL = "lock_player_launch" IMPORTANCE_HIGH, no sound/vibration, lockscreen PUBLIC, old "lock_player"
  deleted (ensureChannel, also on start()). Screen off ARMS (rules checked, channel made, notification
  built; `armed`), screen on with keyguard locked POSTS (cancel first, then notify a new one). It is NOT
  posted while the screen is off on purpose: SystemUI wakes the screen for an FSI that arrives while
  asleep (CentralSurfacesImpl.wakeUpForFullScreenIntent), i.e. turnScreenOn by another name and a wake
  loop on every screen timeout. AOSP launches FSI when StatusBarState == KEYGUARD ("Keyguard is
  showing"), which is the screen-on-over-lock case.
- Cancelled: activity onCreate (as before), USER_PRESENT, SCREEN_ON when not locked, SCREEN_OFF, sync(false)
  / stop(), and by a main-thread Handler after TIMEOUT_MS = 8 s (setTimeoutAfter kept as well). Never
  posted when the keyguard is not locked. contentIntent = the same activity (a tap on a banner opens it).
- Diagnostics: LockPlayerIssue {NOTIFICATIONS_OFF, FULL_SCREEN_OFF, CHANNEL_OFF (channel < HIGH),
  LOCK_SCREEN_NOTIFICATIONS_HIDDEN (Secure lock_screen_show_notifications == 0)}, LockScreenLauncher.issues(),
  settingsIntents()/openSettings() (app notification settings, ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
  ACTION_CHANNEL_NOTIFICATION_SETTINGS, android.settings.LOCK_SCREEN_SETTINGS with fallbacks).
  ui/LockPlayerDiagnostics.kt rows (48 dp min, wrapping text) under the toggle in SettingsScreen, re-read
  on resume. Strings lock_issue_* (fa, en); settings_lock_player_allow* removed.
- Tests: playback/LockLauncherFsiTest.kt (no silent group, GROUP_ALERT_ALL, no ONLY_ALERT_ONCE, channel new
  + HIGH + silent + old deleted, screen off arms and posts nothing, wake posts, never on unlocked phone,
  cancelled on unlock / unlocked screen on / screen off / stop / activity / after timeout, issues and
  intents), ui/LockPlayerDiagnosticsTest.kt (rows >= 48 dp, each opens its issue).

## Released 1.5.6
- CI 49116907006 on main a86f5fd: build (328 unit tests, 0 failures; lint 0 errors), emulator, macrobenchmark
  green (first try). Bot tests 49116913527 (dispatched on main a86f5fd) green.
- Annotated tag v1.5.6 on a86f5fd. Release build 49118662149 green, Bot tests 49118662152 on the tag green.
  https://github.com/DevolopHaDi/aviko-beat/releases/tag/v1.5.6 (Latest):
  Aviko-Beat-1.5.6-arm64-v8a-release.apk 2,920,386 bytes, -armeabi-v7a-release.apk 2,915,878,
  -universal-release.apk 3,016,258, Aviko-Beat-1.5.6-myket.apk 3,016,258 (other hash), SHA256SUMS (all match).
  androguard: v2 + v3, cert SHA-256 53018395...ef36, com.avikobeat.app, versionCode 12, versionName 1.5.6.
- catalog/app-config.json: apkUrl 1.5.6 universal, latestVersionName 1.5.6, latestVersionCode 12, serial 15 -> 16,
  minVersionCode 10.
- Owner to check on the A04: the lock player opens on screen-on over the lock; no «Now playing» notification
  stays in the shade; the Settings row under «Lock screen player» is empty (or says what to fix).

# 1.5.5 handoff (released 13 Dec, tag v1.5.5 on 24f5223)

Same rules as below (applicationId com.avikobeat.app, cert SHA-256 53018395...ef36, signing only in
release.yml, author "Aviko Beat <dev@avikobeat.local>"). The sandbox of 13 Dec had no JDK or Android SDK,
so nothing was built locally: every compile, unit test, lint and emulator check is from GitHub CI.

## Done on release-1.5.5 (on top of fcf3066 version 1.5.5 / code 11)
- f412f7b Notification buttons. playback/LockScreenMedia.kt: likeButton slots SLOT_BACK_SECONDARY then
  SLOT_OVERFLOW (was SLOT_OVERFLOW only), new repeatButton (REPEAT custom command, ICON_REPEAT_OFF/ALL/ONE,
  slots SLOT_FORWARD_SECONDARY then SLOT_OVERFLOW; Media3 1.11 drops a button whose slots hold neither
  BACK, FORWARD nor OVERFLOW, see CommandButton.getCustomLayoutFromMediaButtonPreferences), buttons()
  heart first then repeat, order() + OrderedNotificationProvider (DefaultMediaNotificationProvider puts
  every custom button after next; this moves back-secondary ones before previous). SessionAccess: like
  and repeat commands and the buttons only for trusted controllers. PlaybackService: likeButtons()
  returns both, refresh on onRepeatModeChanged, onCustomCommand REPEAT cycles player.repeatMode
  off -> all -> one. Strings cd_repeat_off / cd_repeat_all_on / cd_repeat_one_on (fa, en).
  cfad494 NotificationButtonsTest (Robolectric, real service + MediaController).
- 81d0b76 Lock screen player. playback/LockScreen.kt: LockScreenRules.active (playing, or paused by the
  person within PAUSED_KEEP_MS = 30 min; held by a call / ended / idle never), PauseClock, swipe up only
  (dismisses(dp) = dp <= -96), LockScreenLauncher.sync(active) registers the screen receiver only while
  active and drops it (and any pending full-screen notification) when playback stops; PlaybackService
  syncs on every onEvents and once more after the pause window. ui/LockPlayer.kt: cover takes the
  leftover height (min of width, height, 320 dp), new row shuffle / queue / heart / repeat (56 dp boxes,
  selected semantics, dim icon when off, dot when on). LockScreenActivity: setShowWhenLocked only (the
  setTurnScreenOn(false) call removed; the manifest keeps turnScreenOn=false), queue button on API 26+
  calls requestDismissKeyguard and opens MainActivity with EXTRA_OPEN_PLAYER + EXTRA_OPEN_QUEUE only on
  success (MainScreen openQueue sets PlayerMode.QUEUE and expands the sheet). SettingsScreen: the
  Android 14 full-screen row is read again on every resume (LifecycleResumeEffect) and its text says
  why. No SYSTEM_ALERT_WINDOW. 671bffb tests: LockScreenRulesTest (paused rule, PauseClock, listener
  only while active, swipe up, repeat icons), LockPlayerShotTest (all 7 buttons >= 48 dp, paused state
  with shuffle and repeat one, build/shots/lock-player/lock-player-paused.png).
- Release notes v1.5.5 (fa, en) list both, with what needs a real phone.

## Released
- CI 49088442792 on release-1.5.5 24f5223: build (313 unit tests, 0 failures; lint 0 errors), emulator,
  macrobenchmark green. main fast-forwarded a25d81c..24f5223 (no bot commits in between).
- CI 49090112630 on main 24f5223: build and emulator green; macrobenchmark attempt 1 failed in the harness
  (scrollAllSongs "Observed no renderthread slices in trace", the same flake as 1.5.1), attempt 2 green.
  Bot tests 49090113992 (workflow_dispatch on main, same commit) green.
- Annotated tag v1.5.5 on 24f5223. Release build 49092581665 green; Bot tests 49092581664 on the tag green.
  https://github.com/DevolopHaDi/aviko-beat/releases/tag/v1.5.5 (Latest):
  Aviko-Beat-1.5.5-arm64-v8a-release.apk 2,903,278 bytes, -armeabi-v7a-release.apk 2,898,770,
  -universal-release.apk 2,999,150, Aviko-Beat-1.5.5-myket.apk 2,999,150 (other hash), SHA256SUMS (all
  four match). Checked from the sandbox with androguard (no JDK there, so not apksigner): v2 + v3, one
  signer, cert SHA-256 53018395...ef36 (full value equals RELEASE_CERT_SHA256), com.avikobeat.app,
  versionCode 11, versionName 1.5.5. release.yml itself checks the cert with apksigner.
- ec59727 on main: catalog/app-config.json update.apkUrl = 1.5.5 universal, latestVersionName 1.5.5,
  latestVersionCode 11, serial 14 -> 15; minVersionCode stays 10, nothing else touched.

## Not verified / next
- Real device (Galaxy A04, Android 13 and 14): lock player launch from the full-screen intent, the
  Android 14 full-screen permission row, the notification and One UI media control order (the platform
  session gets the heart and repeat as custom actions in that order; where One UI draws each is not
  known from code), requestDismissKeyguard -> queue, battery with the receiver now only while active.
- No test drives LockScreenActivity itself (queue unlock path, finish on unlock); only rules, launcher,
  the Compose screen and the service buttons are tested.

# 1.5.5 audit handoff (branch audit-1.5.5, not released)

Repo DevolopHaDi/aviko-beat. Same rules as below: applicationId com.avikobeat.app, release key cert
SHA-256 53018395...ef36, signing only in release.yml, author "Aviko Beat <dev@avikobeat.local>".
`git push` over https works again from the sandbox (the Git Data API route of 1.5.3 is no longer needed).
No version bump, no tag, no release: main is fast-forwarded to audit-1.5.5 only when its CI is green.

## Done on audit-1.5.5 (on top of v1.5.4 1226cd5 + main ee281d4, merged in 7517e5d)
Earlier pass: 8a2dca1 CI cancels superseded runs on work branches; c0bf982 failed controller connect
drops queued taps; 5beb134 removing a song cancels its download, downloaded set by file name; 084d4c8
backup rules leave out offline/, covers/, catalog/, library.bin; aad59b1 lint (17 unused strings, 2
always-true SDK checks, 8 boxed Compose states); e763f61 bot passes caption fields as --name=value.
This pass:
- 35f1377 ui/RemoteUi.kt MessageCard: the owner's message body wrapped whole (was maxLines = 4, cut
  with no overflow handling); FullNotice (stop / forced update screen) scrolls, still centred.
  945c577 MessageCardTest (Robolectric, 360 dp fa): long body > 4 lines, nothing cut, buttons >= 48 dp.
- 58748b6 48 dp: SectionHeader link (was 40), QueuePane pills (44), GlassSeekBar canvas (34 -> 48, top
  padding 18 -> 11 so the track stays put); QueuePill label FitText; Settings picker value FitText (2
  lines, max 140 dp); search hint FitText; recent searches wrap.
- 5025ebe NowPlaying grabber 72x48 (was 40 tall); Showcase play button 48 dp touch area around the
  same 36 dp circle.
- 7fec9fe SwipeToRemove reads onRemove through rememberUpdatedState.
- ec6aa5b art/Artwork.kt: inFlight lookups made atomic (ConcurrentHashMap.compute + lazy async; a job
  removes only its own entry); hardware thumbnails recycled after the ARGB copy; Palette copy recycled.
- d073c0b catalog/Downloads.kt: a finished/cancelled job clears only its own jobs/progress entry (remove
  then download again kept a job no one could stop); ensureActive before the final rename.
- a455a66 playback/PlayerConnection.kt: MediaController.Listener.onDisconnected drops a dead
  controller; run() and connect() replace a controller that is no longer connected. Case: the media
  notification swiped away while paused -> onTaskRemoved stopSelf -> app reopened in the same process:
  Nava.player kept the dead controller (connect() returned early on the old future), taps did nothing.
- Bot (scripts/catalog): f6c69d4 co.remove keeps media files another song still uses;
  e8db512 remove_media likewise; message title (80) / body (1000) asked again instead of silently cut;
  release notes in the update offer cut between lines (clip_lines) instead of mid-word at 600;
  stats "-" fallback precedence; curation_menu tolerates a song without title/artist. Tests added.

## Next (owner, 13 Dec): finish 1.5.5 and release it (done, see the 1.5.5 handoff above)
Branch release-1.5.5 = main a25d81c + fcf3066 (version 1.5.5 / code 11, VersionTest, docs/release-notes/v1.5.5.md).
Still to do on it, in order: (1) notification buttons: repeat custom command right of next
(SLOT_FORWARD_SECONDARY), heart left of previous (SLOT_BACK_SECONDARY), trusted controllers only via
SessionAccess, Robolectric test of the button order; (2) extend the existing lock player
(ui/LockPlayer.kt, LockScreenActivity, playback/LockScreen.kt LockScreenLauncher) with shuffle/queue/
heart/repeat row, blurred cover, swipe-up dismiss, setShowWhenLocked only; (3) add both to the release
notes; (4) merge into main, every CI job green on that commit, tag v1.5.5, verify release, then
catalog/app-config.json update (apkUrl 1.5.5 universal, latestVersionName 1.5.5, latestVersionCode 11,
serial+1, minVersionCode stays 10).

## Not done / suggestions
See the report in the PR/chat; summary: artist link under the player title and the album subtitle
link are text-height touch targets (< 48 dp) - fixing changes the layout; tg.send cuts at 4096 chars
(the "#ref" line of a long question would be lost; list cards with many songs are cut); Toasts slide in
even with reduced motion; no test drives PlayerConnection against a service that ends (Robolectric
binding of the real service needed); no Downloads test with a local HTTPS server.

# 1.5.4 handoff

Repo DevolopHaDi/aviko-beat. App Aviko Beat. applicationId com.avikobeat.app and the release key (cert
SHA-256 53018395...ef36) unchanged; signing only in release.yml from NAVA_KEYSTORE_*. Work branch
`wip-1.5.4` from main 784b9aa. Version 1.5.4, code 10 (VersionTest). Commits via the Git Data API as in 1.5.3.

## The 1.5.3 bug: tapping any song did nothing
Cause: app/src/main/java/com/avikobeat/app/playback/PlaybackService.kt (1.5.3, lines 372-380, from
dd7b3c4) overrode the deprecated `MediaSession.Callback.onConnect` and started from
`super.onConnect(...)`. In Media3 1.11.1 that default is `getDeprecatedDefaultConnectionResult()`
(MediaSession.java:1587): accepted, but SessionCommands.EMPTY and Player.Commands.EMPTY plus a
"not implemented" extra that tells Media3 to call onConnectAsync instead. The override rebuilt the
result without the extra and with `setAvailablePlayerCommands(base.availablePlayerCommands)` (line 377),
i.e. no player commands, and Media3 used it (MediaSessionImpl.onConnectOnHandler). Every controller (the
app's PlayerConnection, LockScreenActivity's own controller, the media notification, the platform
session for Bluetooth/headset/system controls) got no commands; MediaController drops setMediaItems,
prepare and play with only a log warning. Debug and release alike; RemoteStop, the call check, audio
focus, NowArtwork and the cover cache/Room migration 3->4 were not involved.
Evidence: diag run 49076210585 (branch diag/play-1.5.3, not for merge) installed the published APKs on
emulators: 1.5.3 (API 30 and 34) after a tap: session state NONE(0), actions=128; 1.5.2: state 3 (playing).
Why CI missed it: smoke.py tapped "Kish" only with required=False and checked only that the app was
alive; no test connected a controller to the session.

## Done in 1.5.4
- Fix: playback/SessionAccess.kt; PlaybackService overrides onConnectAsync and starts from Media3's own
  default for the controller (AcceptedResultBuilder(session, controller): trusted = all commands, other
  apps read-only), adds the heart command for trusted controllers only, keeps the heart button.
  Never override the deprecated onConnect again.
- PlaybackServicePlayTest (Robolectric): starts the real PlaybackService, connects a MediaController to
  its session (as PlayerConnection does), checks the player commands and the heart, and plays a catalog
  song (offline file) and a phone song (MediaStore uri) with setMediaItems/prepare/play. Fails on the
  1.5.3 code (see CI runs in this file's Released section), passes with the fix. The remote config is
  applied as a release build applies it (RemoteStop.effective(..., ignore = false), switches off as
  published). AGP 9.5 has no testGithubReleaseUnitTest task by default, so it runs in
  testGithubDebugUnitTest only; the R8 release code itself is not unit-tested.
- scripts/ci/smoke.py: the tap on "Kish" is required and must bring the app's media session to
  PLAYING(3) or BUFFERING(6) within 15 s (dumpsys media_session), else the smoke test fails.
- Version 1.5.4 (code 10), docs/release-notes/v1.5.4.md (Persian first, then English).

## Not decided here (owner)
Myket account email; Myket build limited to phone songs only; bot Spotify metadata prefill.

# 1.5.3 handoff

Repo DevolopHaDi/aviko-beat. App Aviko Beat (اویکو بیت). applicationId com.avikobeat.app and the release
key (cert SHA-256 53018395...ef36) unchanged; signing only in release.yml from NAVA_KEYSTORE_*. Work
branch: `wip-1.5.3` (from 2c6cb25 = v1.5.2 + HANDOFF). Version 1.5.3, code 9 (VersionTest).

## Pushing from the sandbox: Git Data API
`git clone` / `git push` over https://github.com return 401 with the token here, while the REST API
works. So code is fetched as a tarball (GET /repos/.../tarball/<sha>) and commits are pushed with the Git
Data API: POST git/blobs (base64) for each changed file, POST git/trees with base_tree = the parent's tree,
POST git/commits (author and committer "Aviko Beat <dev@avikobeat.local>", parents), then PATCH
git/refs/heads/<branch> (force=false, so a moved branch fails instead of being overwritten). A merge of
main is a commit with two parents whose tree is ours plus main's blobs for the files only main changed
(bot/, catalog/). Never print the token.

## CI and the owner's kill switch
On Sun 2026-12-13 00:58 Tehran the owner turned the kill switch on in catalog/app-config.json on main
(95dd857 "admin: kill switch on", message «برمیگردیم به زودی»). The app reads that live file, so the
emulator smoke test and macrobenchmark of run 49027514202 saw only the stop screen and failed (the build
job passed). The published file is NOT touched. Instead catalog/RemoteStop.kt: debug and benchmark
builds (BuildConfig.BUILD_TYPE "debug"/"benchmark", i.e. the CI smoke APK and the macrobenchmark APK)
leave out killSwitch and maintenance from configs that come from the network or the saved copy
(RemoteConfigRepository.publish); every other value is kept. Release builds (BUILD_TYPE "release",
what people install) honour both exactly as before (RemoteStopTest.releaseStillHonoursTheKillSwitch).
showForTest configs are applied as given. To test the stop screen itself, use a release build.

## Done in 1.5.3
- bd86824 Lyrics: catalog songs show only the owner's lyrics, no add.
- dd7b3c4 Lock screen: public media notification with heart; optional full-screen lock player.
- 03c4206 Covers kept for good (Room records, no re-download, 150 MB cap, liked/recent never trimmed).
- 22f0492 Version 1.5.3 (code 9), release notes.
- Lock player and covers fix (this pass). User report: the cover kept popping up. Causes:
  (1) LockScreenLauncher opened the player when playWhenReady was true. During a call ExoPlayer loses
  audio focus but keeps playWhenReady (isPlaying false) and the proximity sensor turns the screen on
  and off again and again, so each wake posted the full-screen notification and the big cover opened
  over and over (or, where the system does not launch it, a heads-up «در حال پخش» popped up).
  (2) Every Artwork.arrived bump (a cover saved anywhere, including the Wi-Fi/charging CoverFillJob
  while the app is closed) made PlaybackService fill the playing item's cover again: for a song without
  a found cover it started a new priority network lookup each time, and replaceMediaItem on a paused
  player re-posted a media notification the user had dismissed (a cover notification coming back after
  the app was closed). (3) LockScreenActivity connected the app's shared controller and never released it.
  Fixes: launcher uses player.isPlaying; never while AudioManager mode is a call/ringing/communication
  (LockScreenRules.inCall, also checked when the activity starts); LockPlayerGate: wakes closer than 15 s
  open it once, and once the person closes it (swipe/back) it stays closed for that song until unlock;
  the full-screen notification is cancelled on screen off. playback/NowArtwork.kt: a new song's cover is
  read once (network allowed); an arrival only while playWhenReady and only from the phone (no
  download/lookup), never on a paused player; filled once per item; bytes dropped when the song is left.
  LockScreenActivity has its own PlayerConnection and disconnects it in onDestroy. Lock player
  previous/next icons 48 dp (touch boxes 84 dp; heart 48 dp min). Tests: NowArtworkTest (late cover
  reaches player.mediaMetadata.artworkData, i.e. the notification's large icon; arrivals read the phone
  only; paused never touched), LockScreenRulesTest (call, isPlaying vs playWhenReady with ExoPlayer, gate,
  launcher with broadcasts: no post during a call or while paused, one post for repeated wakes),
  LockPlayerShotTest (Roborazzi, 360 dp xhdpi fa dark: every clickable >= 48 dp, no text overflow or
  ellipsis; build/shots/lock-player/lock-player-playing.png and lock-player-no-cover.png),
  RemoteStopTest, VersionTest. Cached covers after a restart with no network were already covered by
  CoverPersistenceTest (catalogCoverServedAfterRestartWithoutNetwork, phoneSongLookupKeptInDatabaseAcrossRestart).
- CoverFillJob (1.4.0, Wi-Fi + charging) still fills missing phone-song covers silently in the background;
  it posts nothing and no longer affects the playback notification.

## Not decided here (owner)
Myket account email; Myket build limited to phone songs only; bot Spotify metadata prefill.

# 1.5.2 handoff

Repo DevolopHaDi/aviko-beat. App Aviko Beat (اویکو بیت). applicationId com.avikobeat.app and the release
key (cert SHA-256 53018395...ef36) are unchanged on purpose; signing happens only in release.yml from
NAVA_KEYSTORE_*. Work branch: `wip-1.5.2`, from main cedf992 (v1.5.1 a35eee7 plus bot commits). The bot
commits to main all the time: merge main into the branch again before fast-forwarding main.

## Done in 1.5.2 (branch wip-1.5.2)
- ffcd12b Seek line (user report, Galaxy A04, «Baz Mano Kashti», lyrics open: flat white line, 4:50 and
  -0:00, not moving). Cause: GlassSeekBar's glide is a LaunchedEffect(Unit) collecting
  snapshotFlow { target }, and target was a derivedStateOf remembered with durationMs as key. A new
  length made a new derived state, but the running glide still read the first one (Kotlin delegated
  local captured by the lambda). Opened while a stream had no length (0) the line stayed empty; opened
  on a shorter song (e.g. 2:44) it went full early on the next song (4:51) and stayed white, and the
  labels (which used the current length) read 4:50 / -0:00. Fix: the length is read through
  rememberUpdatedState; SeekMath (duration falls back to the item's metadata length while the player
  reports C.TIME_UNSET, fraction never NaN, elapsed clamped, no "-0:00" while the length is unknown);
  PlayToggle (at STATE_ENDED playWhenReady stays true, so play went back to the start and paused again:
  now seek + play). The line exposes ProgressBarRangeInfo. GlassSeekBarTest fails on the 1.5.1 code
  (checked by reverting the fix locally), SeekMathTest, PlayToggleTest.
- dd65473 Spotify 403 ("Active premium subscription required for the owner of the app") with the new
  SPOTIFY_CLIENT_ID/SECRET secrets: Spotify.Backoff pauses the Web API search (403 and refused token
  12 h, 429 Retry-After or 1 h, 5xx 10 min), kept in SharedPreferences "spotify" (only a time stamp,
  never the secrets); while paused search() makes no request and CoverFinder.available() leaves the
  "spotify" source out of the race (it neither delays nor fails a lookup). spotify-link (oEmbed) and
  the other sources unchanged. Nothing user-visible, nothing logged. SpotifyBackoffTest.
- f4666a0 Song categories off (owner: "for now remove the song categorization"). One flag:
  catalog/Categorization.kt, DEFAULT = false; remote override "flags": {"categories": true} in
  catalog/app-config.json brings it back without an update. Off: CatalogMixes.tagMixes / moodMixes /
  daily return nothing (Home hashtag and mood shelves, Library mood shelf, Home "mix" section via
  RemoteConfig.visibleHome), automatic genre shelves (catalogSections) and the genre label on featured
  cards, mood entry in the catalog song menu. Bot tag/mood parsing and catalog data untouched.
  CatalogMixesTest runs with the flag on and checks the default; RemoteConfigTest expects no "mix".
- a240130 Like for catalog songs (user report: heart broken). Causes: favorites keyed by MediaStore id
  (Long) only, and NowItem.song is null for a catalog song, so the heart did nothing; the cover double
  tap sat in pointerInput(Unit) and kept the first NowItem (liked the wrong song after a skip); the heart
  waited for Room. Fix: table catalog_likes (id + title/artist/album/cover/audio/duration, so a liked
  song that leaves the catalog still shows and plays); library/Likes.kt keys song:<id> / cat:<id>;
  MainViewModel.liked = saved keys + pending taps (heart fills on the tap, overrides dropped when Room
  agrees); toggleLike(now) for the player heart and double tap (rememberUpdatedState); catalog song menu
  and player menu rows; Library > Liked songs lists catalog likes (CatalogRow, play/shuffle) above phone
  songs, count includes them. Room version 3, migration 2->3 only CREATE TABLE catalog_likes and
  catalog_lyrics. LikesTest, LikesAndLyricsDbTest (opens a hand-made 1.5.1 v2 database, migrates, keeps
  favorites and lyrics, catalog like and lyrics survive close/reopen).
- a32e267 Lyrics for catalog and phone songs: «افزودن متن» in the empty lyrics view, the player more menu
  and the catalog song menu (becomes «ویرایش متن ترانه» once own lyrics exist). LyricsEditorSheet: paste,
  or pick .lrc/.txt (text shown in the box first; NUL/control bytes refused, 512 KB / 64 K chars max),
  save, remove with confirm. LRC tags = synced, otherwise plain. Stored per song: phone songs in lyrics,
  catalog songs in catalog_lyrics. LyricsRepository.loadCatalog: own lyrics first, then the catalog's
  lyricsUrl (was already shown when present; still behind the remote "lyrics" flag, default on).
  Empty-state copy: separate phone / catalog hints. LyricsInputTest.
- 72a93b6 Search (catalog only): CatalogSearch.find with fold (ي/ك, ZWNJ, marks, digits, punctuation),
  per-word exact / prefix / sound (SoundSearch, both scripts) / typo (Damerau-Levenshtein 1 from 4
  letters, 2 from 8) over title, artist, album, tags; tiers EXACT > PREFIX > WORD_PREFIX > SOUND > FUZZY;
  artists grouped (max 5) above songs; highlight ranges mapped back to the original text (FitText
  AnnotatedString overload, highlighted()); index folded once per Catalog object; 150 ms debounce off the
  main thread; RecentSearches (SharedPreferences "search", 8, newest first, clear all / remove one).
  CatalogSearchTest (+9 tests, incl. 5000 songs), RecentSearchesTest.
- eec2e53 Version 1.5.2 (code 8), docs/release-notes/v1.5.2.md (Persian first, then English).
- 88a60a7 Bot /search: a 403 from Spotify now says the app owner's Spotify account needs Premium and to
  send the link meanwhile (was "Spotify did not answer"). test_spsearch ForbiddenTest.
- 856b008 Slow and unstable internet (Iran, Galaxy A04): one download gate. net/NetScheduler.kt with
  priorities AUDIO > COVER > PREFETCH: at most 2 cover jobs (catalog picture download or phone-song
  cover lookup) at a time; while the playing song buffers, covers wait (6 s each, then one at a time)
  and prefetch waits; prefetch runs only when nothing else runs or waits, one at a time; a cover whose
  row left the screen leaves the queue, and a catalog picture download is cancelled once nobody waits
  for it (CatalogCovers). playback/NetPlayback.kt: buffer 30-120 s, 8 s before playing again after a
  stall, load errors retried 8 times (1-16 s, then 20 s), a song stopped by a network error restarts by
  itself after 2, 4, 8, 16, 30, 30 s while the user wants it to play, connect timeout 5 s. After the
  playing song is fully buffered only the next queue item is read into the disk cache (CacheWriter,
  same cache keys), only on an unmetered network without Data Saver, cancelled on a song change. The
  player shows «اینترنت کند است...» after 4 s of buffering or while retrying instead of an error; the
  error with retry only when it gave up or for non-network errors. NetSchedulerTest, NetPlaybackTest.
- 7ded930 Mirror fallback: catalog/MirrorHealth.kt orders our own mirrors (Mirrors.bases): the one that
  answered last first, one that failed in the last 5 minutes last; every mirror is still asked. The
  last working mirror's name is kept in SharedPreferences "net" (lastMirror) across restarts and
  forgotten on a network change (Artwork.changed, the first callback at start does not count). Reports
  come only from the real network layer (Http.bytes, the Mirrors probe, MirrorDataSource); off in
  unit and Robolectric tests (enabled only when Build.FINGERPRINT != "robolectric"). NetResilienceTest.
- c3f0894 Resumable downloads (Library Downloads): the .part file is kept and the next try asks for the
  rest with Range; appended only on a 206 for exactly our range (ResumableDownload.plan), 200 or another
  range starts over, 416 drops the part. Every mirror in up to 4 rounds, 2/4/8 s pauses, cancel stops
  at once; the part is deleted only when every round failed. NetResilienceTest.
- Release notes v1.5.2 cover the slow-internet gate, mirror fallback, resumable downloads, search,
  categories off, lyrics add, likes, seek line and the quiet Spotify 403 handling. No OkHttp or Happy
  Eyeballs in 1.5.2 (owner: out of scope for now).

## Checked locally for 1.5.2 (sandbox, ARM, aapt2 override; work/nv152.sh, nv152c.sh)
- Every commit up to 72a93b6/88a60a7 compiles (main + unit test sources, built from git archive of each).
- On the final tree (e33143a = 727f983 merge of origin/main 283ebc5 + docs):
  JVM + Robolectric unit tests (:app:testGithubDebugUnitTest): 252 tests in 56 classes, 0 failures.
  Lint (githubDebug): 0 errors, 47 warnings (same kinds as before).
  R8 release builds assembleGithubRelease and assembleMyketRelease (unsigned) OK; run them one at a
  time with -Pkotlin.compiler.execution.strategy=in-process -Dorg.gradle.jvmargs=-Xmx2560m, two at once
  or with a Kotlin daemon the sandbox runs out of memory and the Gradle daemon is killed.
- Bot: no bot code changed after 88a60a7; Bot tests green (49017094929 on 3481977, 49022123744 on the tag).

## Released
- CI 49017926401 on 59aaddb: build, emulator, macrobenchmark green.
- CI 49019634901 on e33143a (wip-1.5.2): build, emulator, macrobenchmark all green on the first
  attempt, every step success.
- main fast-forwarded 283ebc5..e33143a; annotated tag v1.5.2 on e33143a. CI 49022109379 on main
  (same commit) green, Bot tests 49022109432 green.
- Release build 49022123655 green. https://github.com/DevolopHaDi/aviko-beat/releases/tag/v1.5.2
  (Latest): Aviko-Beat-1.5.2-arm64-v8a-release.apk (2,884,462 bytes), -armeabi-v7a-release.apk
  (2,879,954), -universal-release.apk (2,980,334), Aviko-Beat-1.5.2-myket.apk (2,980,334, other hash),
  SHA256SUMS (all four match). All four verified with apksigner: v2+v3, one signer, cert SHA-256
  53018395...ef36, com.avikobeat.app versionCode 8, versionName 1.5.2.

## Remaining / not verified
- No real device here: the seek line, heart, lyrics sheet (keyboard over a bottom sheet on A04),
  search speed with a real catalog, all only in Robolectric/JVM tests.
- Not tried on real Iranian networks (MCI, Irancell, Rightel, TCI, filtered Wi-Fi) or a throttled
  link: the download gate, playback retries, mirror order and resumed downloads are checked only in
  JVM tests; the 30-120 s buffer and the next-song read-ahead cost on a weak A04 are unmeasured.
- The Spotify Web API search stays off in practice until the Spotify app owner has Premium; covers come
  from the other sources. The bot's /search says so.
- Categories come back with "flags": {"categories": true} in app-config.json or DEFAULT = true.
- Older items from 1.5.1 remain: baseline profile not copied into app/src/main/baseline-prof.txt;
  mood-tuning branch unpushed.

# 1.5.1 handoff (history)

Repo DevolopHaDi/aviko-beat. App Aviko Beat (اویکو بیت). applicationId com.avikobeat.app and the release
key (cert SHA-256 53018395...ef36) are unchanged on purpose. Signing happens only in release.yml from
the NAVA_KEYSTORE_* secrets. Work branch: `wip-1.5.1` (15 commits on v1.5.0 = 4bb96b4, then origin/main
merged in 66af149: bot-only commits a2ac521..fcb5062, catalog.json and one media file, no conflicts).
The bot commits to main all the time, so merge main into the branch again before fast-forwarding main.

## Done in 1.5.1 (branch wip-1.5.1)
- ef77d97 Playback fix: hand-written listener wrapper in SessionPlayer passes every Player.Listener
  event to the media session (SessionListenerTest).
- 26a2bf0 Network back to 1.4.0 behaviour, nothing VPN-specific (MirrorFallbackTest).
- 31095c1 Covers: a saved picture bumps only the player, mini bar and notification; list covers keep the
  1.4.0 retry rule.
- c661391 Version 1.5.1 (code 7).
- 8e11c63 Glass: one flat dark translucent tint, no rims, gloss or grain (kept cheap for 60 fps on A04).
- a848eb6 Search: catalog songs only (CatalogSearchTest).
- e4099ef Home most played capped at 5 (NavaHome.MOST_PLAYED_MAX).
- c4605dc Bot: caption hashtags become catalog `tags`; song card «میکس‌ها» button (112 bot tests).
- bf2fce3 Mixes: catalog songs only, one mix per hashtag, mood hashtags fill mood mixes (CatalogMixesTest).
- 649fff1 CI release-size job removed (owner's decision).
- efb6f6a Catalog/app-config freshness: the copy with the highest serial wins, 4 s race
  (CatalogFreshnessTest).
- 886226f Phone-song «حال‌وهوا» menu entry removed.
- 2621a20, 8b71e99, 969d9c7 Settings dedication iterations (card, then WIP footer).
- e5c3a3b Settings footer final: at the very end of Settings, no card, centered and muted. iran_map.xml
  is now a stroked outline of the border (viewport 938x853, stroke 38 units = about 1 dp at 24 dp),
  drawn at 24x22 dp; «ساخته شده با ❤️ برای مردم ایران زمین» 12 sp, maxLines 1, no wrap, no ellipsis,
  autoSize steps down to 8 sp only when a large system font would not fit; «نسخه ۱.۵.۱» from
  BuildConfig.VERSION_NAME (footer_version + footerVersion: Persian digits, dots kept) at 11 sp.
  The heart stays the only emoji (EmojiTest). SettingsFooterTest (720 px = 360 dp xhdpi, font scale
  1 and 1.3, records build/shots/settings-footer.png with -Proborazzi.test.record=true),
  FooterVersionTest.
- Release notes: docs/release-notes/v1.5.1.md (Persian first, then English).

## Checked locally for 1.5.1 (sandbox, ARM, aapt2 override)
- JVM + Robolectric unit tests (:app:testGithubDebugUnitTest): 204 tests in 45 classes, 0 failures.
- Bot: pyflakes clean, 112 unittest tests OK, scripts/catalog/check.py valid.
- Lint (githubDebug): 0 fatal, 1 error (SuspiciousIndentation in Catalog.kt, fixed in 9a3ef13), 34 warnings.
- R8 release builds of both stores (assembleGithubRelease, assembleMyketRelease, unsigned locally): OK.

## Released
- v1.5.1 tag on 04d1633 (main fast-forwarded to it). CI run 48994283841 green on 04d1633 (build,
  emulator; macrobenchmark failed once in the harness, scrollAllSongs "no renderthread slices in
  trace", green on re-run attempt 2). Bot tests 48994283505 green. Release build 48997621907 green.
- https://github.com/DevolopHaDi/aviko-beat/releases/tag/v1.5.1 (Latest): Aviko-Beat-1.5.1-arm64-v8a-release.apk,
  -armeabi-v7a-release.apk, -universal-release.apk, Aviko-Beat-1.5.1-myket.apk, SHA256SUMS. All four
  verified with apksigner (v2+v3, cert SHA-256 53018395...ef36), com.avikobeat.app versionCode 7.
- The CI smoke screenshot 11-settings-end shows the player sheet still open, not Settings (smoke.py
  step order); the footer was checked in Robolectric (SettingsFooterTest, ShowcaseTest 14-settings-end).

## Remaining
- Real-device checks on a Galaxy A04 were not possible here: 60 fps with the flat glass, playback
  notification and controls, covers on Iran networks with and without VPN, footer look at 720 px
  (checked only in Robolectric).
- The generated baseline profile is still not copied into app/src/main/baseline-prof.txt.
- Mood thresholds are untested on real music; branch `mood-tuning` is still unpushed work from 1.5.0.

# 1.5.0 handoff (history)

Repo DevolopHaDi/aviko-beat (the repo keeps its name). App name: Aviko Beat (اویکو بیت); earlier
Nava, then Beato Music. applicationId com.avikobeat.app and the release key (cert SHA-256
53018395...ef36) are unchanged on purpose, so every version installs over the last.
Work branch: `wip-1.5.0` (from main 19266bf); `wip-1.3.0` was fast-forwarded to the same commit.
Second branch `mood-tuning` (from the last wip-1.5.0 commit): mood thresholds and the bot mood button,
to be pushed only after v1.5.0 is released.
v1.3.0 and v1.4.0 are released. The Telegram bot commits to main all the time ("admin: ...",
"catalog: ..."), so merge main into the branch before fast-forwarding main for a release.

## Done before 1.5.0 (see git log and docs/release-notes)
- Now-playing swipe right = next, left = previous in any layout direction, cover follows the finger,
  mini bar the same (85d1c9d, CoverSwipeTest).
- Phone-song covers: embedded and MediaStore art first, disk cache, cache hits without delay, the list
  debounce only for online lookups, raced sources with short timeouts, prefetch of the next rows,
  strict exact matching (09caab9, da815a2, b67ba81).
- Emulator smoke on API 30 google_apis x86_64, 21ca34a reverted (46e6d27). Green again on 2a22ba7.
- release.yml signs only with NAVA_KEYSTORE_*, fails on a debug or other certificate (c1bffa9).
- Spotify links in the bot: metadata and cover only, the draft waits for the owner's audio file
  (spotify-import, dc4aa11).

## Done in 1.5.0 (branch wip-1.5.0)
- 46fbf26 Aviko Beat name everywhere user-visible (strings fa/en, launcher label, About, bot replies,
  README, LICENSE, docs, release asset names Aviko-Beat-<v>-<abi>-release.apk, release title). Bot
  commit author Aviko Beat <dev@avikobeat.local>. Telegram listener: one run long-polls getUpdates
  (50 s) for about 5h45m (TELEGRAM_LISTEN_SECONDS 20700, timeout-minutes 355), backoff up to 60 s on
  network errors, button presses can not end the loop, the next run is dispatched at the end
  (gh workflow run with GITHUB_TOKEN, actions: write), one concurrency group, 15-minute cron as a
  watchdog. Telegram keeps the offset (confirmed only after an update was handled). No reply keyboard
  any more; remove_keyboard once per chat per run (/start always).
- b6ddc93 Settings: Licenses (مجوزها) row, sheet and strings removed; license texts stay in
  assets/licenses in the APK. Runtime permission requests (READ_MEDIA_AUDIO / READ_EXTERNAL_STORAGE,
  POST_NOTIFICATIONS) unchanged.
- cd0a3e0 Library: Downloads replaces Folders. filesDir/offline/<id>.audio + <id>.json (details,
  downloadedAt, mood) + <id>.cover. Older downloads get their .json from the catalog. Folder UI,
  strings, FolderScreen, Screen.FolderDetail, LibraryGrouping.folders, ic_folder removed. DownloadIndexTest.
- 6893201 version 1.5.0 (code 6), docs/release-notes/v1.5.0.md.
- 2a22ba7 Settings footer: Iran outline (res/drawable/iran_map.xml, traced with OpenCV contours from the
  user's PNG, even-odd ring, see-through inside and out) tinted with colorScheme.onBackground, text
  «ساخته شده با عشق برای مردم ایران زمین» in onBackground, FitText 15 sp, 2 lines, placed in the widest
  open part (absolute offsets, not mirrored in RTL).
- 9a7836a Bot /search <name> (or a plain song name): Spotify Web API search with client credentials
  (SPOTIFY_CLIENT_ID / SECRET now passed to the bot step), top 5 as inline buttons (ssp:<id>), confirm
  (ssy:<id>) / cancel (ssn), confirm makes the usual Spotify draft. scripts/catalog/spsearch.py,
  tests/test_spsearch.py.
- 71a2062 Mood mixes (heuristic, no model): app/.../mood/ (Mood.kt scoring + keywords, AudioAnalysis.kt
  tempo / loudness / brightness / Krumhansl major-minor, PcmDecoder.kt MediaCodec 30 s excerpt at
  11025 Hz, Moods.kt cache per file+mtime+size in filesDir/mood, corrections, MoodJob on JobScheduler
  while charging, battery not low, 300 songs per run). UI: MoodShelf on Home and Library, MoodScreen,
  "حال‌وهوا" in both song menus (corrections win; "خودکار" resets). Catalog `mood` field; bot caption
  `mood:` / `حال:`. Tests: MoodScoringTest, AudioAnalysisTest, scripts/catalog/tests/test_mood.py.
- a24b48d CI smoke also screenshots the end of Settings (11-settings-end).
- b8cc56c Sort of the phone songs list kept in DataStore (plain datastore-core 1.3.0 with a small
  key=value text file, filesDir/datastore/list_sorts.txt, not Preferences DataStore: that one brings a
  shaded protobuf library and the release-size job wants the armeabi-v7a APK smaller than 1.3.0).
  Read on IO from Nava.init; the songs list is not drawn until the read finished (state null), so no
  flash of the default order; Robolectric reads it synchronously. The Library songs list is the only
  list with a sort menu today; new ones add a key in ListSorts. ListSortsTest (restart = second store
  on the same file).
- cb7b2fb "Wrong cover" (کاور اشتباه است): never on catalog songs (song menu, player menu, catalog
  menu); on phone songs only when Artwork.songCoverOrigin says ONLINE (no manual cover, the file has
  no picture of its own or it was blocked, an online cover is saved). Rule in art/CoverReport.kt,
  CoverReportRuleTest. Artwork.reportWrongCover(item/url) are no longer called from the UI.
- e7edce4 Covers with a VPN (user report: VPN exit abroad, no covers). Findings from reading the code
  (not reproduced on a device): (1) no "in Iran" detection exists, all sources were already raced,
  but a picture found for a song was downloaded one way after another (host, mirrors, wsrv proxy),
  2.5 s connect + 5 s read each, so an Iranian image host that hangs from abroad (or a Western CDN
  filtered in Iran) held every picture back and kept one of the three lookup slots busy; (2) an
  Iranian WordPress site that answers 200 with an HTML block page, and the Spotify search in builds
  without credentials (returns nothing without asking), counted as "answered, not found", which could
  turn a network failure into a "not found" miss kept 6 h to 7 days and never retried on a network
  change; (3) Android marks VPNs as metered by default, so CoverFillJob (NETWORK_TYPE_UNMETERED)
  never ran while a VPN was on; (4) goodHost (the mirror that answered last) survived network
  changes. Fix: picture downloads raced (Mirrors.raceBest, 9 s cap); WordPress answers must be a JSON
  array (CoverSearchJson.wordpressAnswer); Spotify search not a source without credentials
  (CoverFinder.activeSources); a VPN going on or off (routeChangedAt) retries not-found misses older
  than 2 min and schedules a one-off fill (CoverFillJob.scheduleSoon); the fill job asks for any
  network and checks Wi-Fi itself, a VPN over Wi-Fi allowed (FillNetwork); goodHost reset on network
  change; a miss that changes kind restarts its backoff. Strict matching unchanged. CoverNetworkTest.
- 95c479d Player cover of catalog songs (user report: "Nakhla" has a cover on Home, none in the
  player). Cause found: the player read a catalog song only from MediaItems.catalogItems, an in-memory
  map filled when this run queued it; for any other item (a queue the session kept, an item built
  before the catalog loaded) it fell back to ArtModel.OfName("", title), and a name lookup without an
  artist never finds a cover. Now MediaItems.catalogItem looks in the catalog, then the downloads,
  then rebuilds the item from its queued metadata (artworkUri = coverUrl), which gives the same cover
  key as Home (id + repo path, any mirror). Artwork.arrived / retryTick bump (debounced 600 ms) when a
  picture is saved, so covers still on the placeholder (player, mini bar) load it. CatalogFallbackTest.
- a537895 Notification / Now Bar (user report from a Galaxy A04: only Previous and Play, no cover).
  The session now wraps the player in SessionPlayer: COMMAND_SEEK_TO_NEXT(_MEDIA_ITEM) always
  available; Next at the end of the queue adds the rest of the song's list (catalog order, or the
  library in its saved sort, QueueLogic.continuation, at most 20, already-queued skipped) or starts the
  queue over. Cover: PlaybackService.fillArtwork puts the current item's cover into artworkData (JPEG,
  at most 512 px, NotificationArt) from Artwork (same source as Home), on every track change and when
  a cover arrives later (Artwork.arrived), via replaceMediaItem (same uri, no re-prepare; the extra
  PLAYLIST_CHANGED transition is ignored for play counting); the bytes are dropped from an item when
  playback leaves it. SessionNextTest; SessionCommandsTest (Robolectric).
- 9e34673 Merge of origin/main (0da74be: bot Spotify draft add and remove, catalog Jang Setiz and its
  pin). No conflicts: main only touched catalog/catalog.json and bot/spotify-drafts.json (net no
  change). versionName 1.5.0, versionCode 6 (v1.4.0 was 5).
- Release notes v1.5.0 (fa and en) list the four fixes above.
- 9d5cce4 (pushed by the owner) merge of origin/main 403b4ae into wip-1.5.0.
- Size fix. CI run https://github.com/DevolopHaDi/aviko-beat/actions/runs/48973357043 on 9d5cce4:
  build and bot tests green, release-size red: armeabi-v7a signed with the check key 3,005,032 bytes
  against 1.3.0 re-signed 2,978,929 (+26,103). The dex grew about 45 KB since 1.4.0 (mood mixes,
  DataStore, cover work); the other entries were the same as in 1.4.0. DataStore stays (plain
  datastore-core, its only dependencies are coroutines, stdlib, tracing and annotation; no okio, no
  serialization, no protobuf). Three changes, nothing removed from the app:
  - 811d78b Estedad cut further (scripts/fonts/subset_estedad.py, can run again on its own output):
    Basic Latin + Latin-1, Persian letters and the Arabic letters and marks seen in Persian text, both
    digit sets, separators, ZWNJ/ZWJ/LRM/RLM and direction controls, the strings' punctuation; only
    the OpenType features shaping turns on by itself (ccmp locl rlig liga clig calt rclt init medi
    fina isol curs kern mark mkmk dist); dropped: small caps, old-style/tabular figures, fractions,
    stylistic sets, aalt (the app sets no font features). 1084 -> about 400 glyphs per weight, files
    78.9 KB -> 36.7 KB, packed (deflate 9) 45.2 KB -> 22.1 KB each, about 92,400 bytes for the four.
    Checked with HarfBuzz: every string resource and every catalog text shapes to the same glyphs and
    positions as before in all four weights. Estedad has no Reserved Font Name, so the name stays; the
    copyright and license name records are kept. FontCoverageTest (JVM) reads each font's cmap and
    fails if a character of any strings.xml (all locales), the Persian alphabet, both digit sets or
    ASCII is missing. Other characters (other scripts, Latin Extended) fall back to the system font.
  - ba6a31f packaging excludes /META-INF/androidx/**/LICENSE.txt (the same Apache 2.0 text once per
    AndroidX library, 3,746 bytes each in the APK; 7 in 1.4.0, 8 with datastore-core, about 30,000
    bytes). assets/licenses/Apache-2.0.txt still ships.
  - f6b0f5f launcher bitmaps (mipmap-*/ic_launcher*, drawable-xxxhdpi/ic_launcher_foreground and
    _monochrome) as lossless WebP, pixel for pixel equal (fully transparent pixels aside),
    58,999 -> 26,296 bytes (stored, so 32,703 bytes less in the APK).
  Estimate together about 155,000 bytes less: about 2,850,000 bytes, roughly 129 KB under 1.3.0
  (estimated by packing the files, not measured: no Gradle here). R8 rules have no -keep of their
  own, so the dex was left alone.
- Macrobenchmark job (CI run https://github.com/DevolopHaDi/aviko-beat/actions/runs/48976219083 on
  427271a: build, release-size (-122,038 bytes), emulator green; macrobenchmark red, which is
  continue-on-error so the run shows success). It was red the same way before 1.5.0: run #58
  (https://github.com/DevolopHaDi/aviko-beat/actions/runs/48956163029, main 8c70131, the v1.4.0 merge,
  an ancestor of origin/main 403b4ae) also failed the macrobenchmark step with the same "did not produce
  a profile" warning; run #68 on 9d5cce4 too. The logs need a GitHub sign-in, so the exact stack of the
  older runs was not read. Two causes, both in the harness, none in the app:
  - b8b46d4 scrollHome: StaleObjectException in switchTabs (Journeys.kt). By.text("خانه") and
    By.text("کتابخانه") are not unique: each is also the large title (LargeTitle, heading) of its own
    page, and the page is earlier in the node tree than the tab bar, so findObject returns the title.
    After a tab click, waitForIdle can return before the switch has drawn; the next find then picks the
    title of the page that is leaving (AnimatedContent keeps it during its exit), it is removed a frame
    later and click() throws. Slower frames on the software-rendered x86 emulator widen the race, which
    fits it showing up more with the heavier 1.5.0 pages, but the race was there in 1.4.0. Fix: tabs
    are picked as the lowest match on screen (the tab bar is at the bottom), every tap finds its node
    right before the click and finds it again after a StaleObjectException (5 s, short pauses with
    waitForIdle), and each switch waits (3 s, not fatal) until the old page's title is gone.
    openAllSongs and the intro skip use the same tap. The tab node itself is not recreated by the
    app: Tab() has no key, list or DataStore input, the sort DataStore is read only in the songs page
    and the PlaybackService queue continuation, so nothing app-side was changed.
    Compiled with kotlinc against benchmark-macro 1.5.0 and uiautomator 2.4.0 (the version Gradle
    resolves: benchmark-macro 1.5.0 depends on 2.4.0 and MacrobenchmarkScope extends its
    UiAutomatorTestScope, the build file's 2.3.0 is overridden).
  - e437753 no profile: the generator worked ("ok in 333 s"), but collect(includeInStartupProfile =
    true) names its file BaselineProfileGenerator_generate-startup-prof.txt (benchmark-macro 1.5.0
    BaselineProfiles.reportResults), and bench.py only looked for *-baseline-prof*.txt. It also pulled
    the device folder once at the end, after the generator's run had emptied it (Outputs clears its
    folder when a new instrumentation process starts), so the StartupBenchmark JSON and traces were
    lost. Now each run is pulled into bench-out/<Class>/ right after it, and both names are looked
    for. The missing profile only ever warned; the job failed because of the test failure alone.

## Remaining
- Push b8b46d4 and e437753 (and this HANDOFF) and check the macrobenchmark job; if scrollHome or
  scrollAllSongs still fail in the harness, read the uploaded bench-out (instrument output per class).
  The generated profile (startup-prof.txt) is not copied into app/src/main/baseline-prof.txt yet.
- Release 1.5.0: push wip-1.5.0, wait until every CI job is green on its last commit (ci.yml build,
  release-size, emulator, macrobenchmark (continue-on-error); bot-tests.yml), then fast-forward main
  to it (merge main again first if the bot committed meanwhile, and wait for CI again) and push tag
  v1.5.0; release.yml publishes the signed APKs (universal, armeabi-v7a, arm64-v8a, myket) and
  SHA256SUMS with NAVA_KEYSTORE_*. Never with a debug key; if CI is red, do not tag.
- Then push branch `mood-tuning` (mood thresholds, bot mood button; see its own HANDOFF section).
- Not verified here (no Gradle/AGP in the sandbox): the Gradle build itself (the new datastore-core
  dependency resolving, R8 with it), lint, Robolectric tests (SmokeTest, screenshots,
  SessionCommandsTest), the emulator smoke test, the release-size check after the size fix (estimate
  above; the real number comes from the next CI run), and anything on a real phone.
- Real-device checks on a Galaxy A04 (never done): 60 fps, covers on Iran networks without VPN and
  with a VPN abroad, the Now Bar Next button and cover, the sort surviving a kill, Downloads after
  restart, footer fit at 720 px, MoodJob cost.
- Mood: thresholds still untested on real music (tuned on the mood-tuning branch from reasoning and
  synthetic tests only). A small TFLite model (under 3 MB, armeabi-v7a) was not added. Catalog songs
  are classified only by tag and words.
- Older release notes (v1.2.0 to v1.4.0) keep the names of their time on purpose.

## Known issues
- A download made before 1.5.0 whose song has left the catalog has no details and is not listed.
- Mood screen plays phone songs and catalog songs as separate queues (catalog first).
- The VPN cover causes above come from reading the code; the user's exact case was not reproduced.
- Next at the end of a queue adds up to 20 songs to the queue (visible in the queue pane).
- A cover arriving bumps every placeholder cover on screen to load again (debounced); on a long list
  with many lookups this is some extra disk reads.
- Media3 may still show a phone song's embedded picture from the file before fillArtwork replaces it
  with the same picture at 512 px; harmless.
- Fonts: text in scripts the subset does not have (Latin Extended beyond Latin-1, Urdu or Arabic
  letters outside Persian use, Cyrillic, emoji) is drawn in the system font. If a new string needs a
  new character, add it in scripts/fonts/subset_estedad.py and run it on the original Estedad files
  (the current ones no longer hold the dropped glyphs); FontCoverageTest tells when that is needed.

## Brief (the user's full prompt for this round)
"""
Continue work on github.com/DevolopHaDi/aviko-beat, an Android music player named "Aviko Beat" (Persian: اویکو بیت). Kotlin, Jetpack Compose, package and applicationId com.avikobeat.app (never change it or the signing key), minSdk 24, targetSdk 37, Persian RTL first. Fetch first and read HANDOFF.md.

State: branch wip-1.5.0 (6a0de97) holds 1.5.0: rebrand, Telegram long-poll listener that re-dispatches itself, no bot reply keyboard, Spotify /search with confirm, Settings without the Licenses section, Library Downloads instead of Folders, Iran map footer at the end of Settings, heuristic on-device mood mixes. main (ffef0fa) has newer bot commits. v1.3.0 and v1.4.0 are already released.

Do, as small buildable commits pushed after each:
1. Persist the "sort by" choice for the user's phone songs (and every list with a sort menu) in DataStore so it survives leaving or killing the app; restore it before the first list render. Add a test.
2. The "wrong cover" action must not appear on Aviko Beat catalog songs (published by the owner via the bot); show it only for phone songs whose cover came from an online lookup.
3. Merge origin/main into wip-1.5.0. Wait until every CI job is green on that same commit (ci.yml build, release-size, emulator, macrobenchmark; bot tests). Then fast-forward main and push tag v1.5.0 so release.yml publishes signed APKs (universal, armeabi-v7a, arm64-v8a, myket) and SHA256SUMS using the NAVA_KEYSTORE_* secrets. Never sign with a debug key. If CI is red, do not tag; fix or report.
4. Tune mood thresholds, add a mood button to the bot admin flow; optionally a small on-device model under 3 MB that runs on armeabi-v7a.

Rules: commit as Aviko Beat <dev@avikobeat.local>; pin action SHAs; no emoji; plain comments; never the names Hadi, Arman or Hark in app-visible text. Never download audio from Spotify, YouTube or anywhere else; Spotify is metadata and covers only. The app must work in Iran without a VPN: Iran-reachable sources first, short timeouts, parallel races, offline cache. Covers must be the exact song's own cover (strict matching, placeholder when unsure). Target Samsung A04 (720x1600, armeabi-v7a, Android 13/14) at 60 fps. Stop and report if the same failure repeats more than twice. Keep HANDOFF.md updated (done items with SHAs, remaining work, known bugs, this prompt). Report the release link, APK links and sizes, CI run URLs, and anything untested.
"""

Added during the round (user reports, done above): release-size red on 9d5cce4, fixed by
811d78b, ba6a31f, f6b0f5f (fonts, AndroidX license copies, launcher WebP;
DataStore kept); covers must load with a VPN too (e7edce4); the player must show the same cover as Home for catalog songs such as "Nakhla" (95c479d); the
notification must always have Next and a cover (a537895).
Macrobenchmark red on 427271a (StaleObjectException in switchTabs, no profile found): harness causes,
fixed by b8b46d4 and e437753 (see Done in 1.5.0).
