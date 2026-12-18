# Continuation prompt: Aviko Beat 1.5.8 (versionCode 14)

Self-contained. No secrets in here. Kept up to date after every step (also at
/workspace/work/nava-music-next-prompt.txt in the sandbox).

## Where things are
- Repo: DevolopHaDi/aviko-beat (Kotlin, Compose, Media3, Room). Read HANDOFF.md first (1.5.8 section on top).
- main = 665feb4 (v1.5.7 released, tag v1.5.7 on c1e7171).
- Work branch: `wip-1.5.8` (pushed). Commits on top of main, in order:
  a494a74 swipe direction · 84ef088 queue reorder · 0b05278 rescan spinner · 21e8531 phone-song cover resolver ·
  9dde264 lock player kept over the lock · d2c07aa sound analysis + sound mixes (pure Kotlin, tests) ·
  (next) Myket background sound measuring + wiring + radio + Settings row + contact email + no-GitHub-links rule ·
  (next) new app icon. `git log --oneline origin/main..origin/wip-1.5.8` shows the real list.
- `wip-1.5.8-sound` (9f965c6) is the old unbuilt WIP, fully superseded by wip-1.5.8; can be deleted.
- Sandbox (may be gone): working copy /tmp/t/nm (link /workspace/work/nava-music), JDK/SDK env
  /workspace/work/env158.sh (function G = gradle with aapt2 override, in-process Kotlin, 2.5 GB heap),
  /workspace/work/bg.sh <log> <gradle args> runs gradle in the background (shell calls time out at 120 s).
  `git push` over https works in this sandbox (the gateway adds the token); the REST API needs no auth header.
  If /tmp is gone: re-clone and rely on CI only.

## Done for 1.5.8 (see HANDOFF.md for details)
1. Sound analysis (app/src/main/java/com/avikobeat/app/sound/): SoundAnalysis (tempo by onset autocorrelation with
   onset-strength gating, beat clarity, loudness, dynamic range, spectral centroid, brightness, onset rate, key and
   major/minor via Krumhansl profiles; 3 x 10 s pieces at 20/45/70 %, medians), SoundStore (Room table
   sound_features, DB v5 with 4->5 migration, key = file fingerprint, incremental runBatch), SoundMixes (daily mixes =
   k-means clusters with 6 restarts, k chosen by silhouette (most groups within 80 % of the best, min 0.25); party,
   focus, night, feel-good, wistful, energy, calm with library-relative cuts; coherence filter vs medoid; no dupes;
   artist cap 15 %; a song in at most 2 mood mixes; smooth nearest-neighbour order with no artist back-to-back;
   similar-songs radio). LocalMixes.build(..., sound=) uses them when >= 24 songs are measured, tags otherwise.
2. Myket only: sound/SoundJobs in src/myket (WorkManager 2.11.0 as myketImplementation; periodic "sound-charging"
   (charging + device idle, 600 songs / 9 min) and "sound-trickle" (battery not low, 30 songs / 90 s, every 30 min);
   lowest-priority thread; Pause/Resume persisted); src/github SoundJobs is a no-op (no WorkManager in that APK).
   RECEIVE_BOOT_COMPLETED removed from the Myket manifest. MainViewModel: soundRows, soundProgress, soundStage
   (mixes rebuilt every 250 measured songs), songRadio(); radio row in song menu and player menu (Myket only);
   Settings row (progress, Pause/Resume 48 dp).
3. Contact: com.avikobeat.app.Contact (EMAIL = Thehadimoradi@gmail.com, ACTION_SENDTO mailto:, subject
   "Aviko Beat <version>"), row in Settings > About in both builds; no phone number.
4. Myket link rule: BuildConfig GH_WEB/GH_RAW/GH_API are GitHub hosts in github and "" in myket, used by Catalog,
   MirrorHealth, RemoteConfig APK prefix, Http user agent. MyketBuildTest.myketTextHasNoOtherDownloadPlaces scans
   every string (fa, en) for github.com, githubusercontent, t.me/, telegram.me, tmpfiles, cafebazaar, play.google.
5. New icon (owner, 14 Dec): design/app-icon-source.png + design/make_icon.py -> adaptive icon (gradient vector
   background #FD535C -> #F31C37, traced white note vector foreground inside the 66 dp safe circle, monochrome),
   legacy mipmaps mdpi..xxxhdpi incl. round (PNG), ic_notification + media3_notification_small_icon (white
   silhouette vectors), docs/myket/icon-512.png and docs/store/beato-icon-512.png. AppIconTest checks safe zone.
Tests: 445 GitHub unit tests green locally before the icon commit; Myket set (sound, SoundJobs, MyketBuild,
MyketFlavor, LocalMixes, rows) green locally.

## Remaining, in order
1. DONE: store screenshots (docs/myket/screenshots/{raw,framed}, copies in /workspace/work/aviko-assets/screenshots/),
   Myket pack (docs/myket/README.md with owner-only checklist), version 1.5.8/14 + notes, audit items:
   48 dp artist links, reduced-motion toasts, bench.py flake retry, 5k-song speed test, decoder box filter.
   Read-only checks done: audio focus + becoming-noisy (PlaybackService), queue restore after process death
   (PlaybackService.saveQueue/restore), permission-denied and empty states (LibraryScreen, LocalHome).
2. Release (in progress): wait for CI green on wip-1.5.8 (all jobs), then: `git fetch; git merge origin/main`
   if the bot committed (keep catalog/ and bot/ from main), fast-forward main to it and push; EVERY CI job
   green on that exact main commit (rerun macrobenchmark once if it flakes); dispatch "Bot tests" on main;
   annotated tag v1.5.8 on that commit and push the tag (release.yml builds + signs + publishes);
   verify the 4 APKs (verify_apk.py: v2+v3, cert 53018395...ef36, com.avikobeat.app, code 14, name 1.5.8,
   Myket APK without INTERNET); then catalog/app-config.json on main: update.apkUrl = 1.5.8 universal URL,
   latestVersionName 1.5.8, latestVersionCode 14, serial + 1, minVersionCode stays 10, nothing else;
   HANDOFF.md 1.5.8 "Released" section; tmpfiles uploads of the armeabi-v7a and myket APKs.
3. Left from the audit (not done): lint UseKtx (19 warnings) / VectorPath (iran_map); copying a generated
   baseline profile into app/src/main/baseline-prof.txt (take it from a green macrobenchmark artifact);
   a Compose test that renders NowPlaying itself for the 48 dp link (now a source check + minimumInteractiveComponentSize).
   Commit 67508ad alone does not build (icon resources deleted before the icon commit ac0e1fd); the
   branch head builds.

## Commands
- Local (sandbox): `source /workspace/work/env158.sh; pkill -f GradleDaemon; G --offline :app:testGithubDebugUnitTest`
  and `G --offline :app:testMyketDebugUnitTest --tests "com.avikobeat.app.sound.*" ...` (one flavor at a time).
  Background: `/workspace/work/bg.sh /tmp/t/x.log --offline :app:testMyketDebugUnitTest`, then tail the log.
- CI status: /workspace/work/ghruns.sh, /workspace/work/ghjobs.sh <run id>, /workspace/work/ghwait.sh <sha>.
- Python bot tests: `PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s scripts/catalog/tests`.

## Standing rules (never break)
- Package com.avikobeat.app never changes. Release signing only in .github/workflows/release.yml from the
  NAVA_KEYSTORE_* secrets; never sign with a debug key; cert SHA-256 53018395...ef36.
- Commit author "Aviko Beat <dev@avikobeat.local>"; small buildable commits, pushed after each step.
- Myket build: phone songs only, no INTERNET / ACCESS_NETWORK_STATE, no catalog, no in-app APK update, no links
  to GitHub / Telegram / other download places (only myket:// or myket.ir). GitHub flavor: no user-visible change
  from the sound work.
- Lock screen: setShowWhenLocked only, no turnScreenOn, no full-screen intent while the screen is off,
  requestDismissKeyguard only for actions needing the app, never bypass the keyguard, no SYSTEM_ALERT_WINDOW.
- No emoji except the Settings footer heart; respect reduced motion; 48 dp targets; fa + en, RTL, no ellipsis.
- Free: no ads, accounts or tracking. Never download from Spotify or YouTube.
- Never tag on red CI. Never print secrets. Don't touch the owner's kill switch or admin bot settings.
- Same failure more than twice: stop and report.
