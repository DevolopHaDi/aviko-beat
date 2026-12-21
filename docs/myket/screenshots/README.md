# Myket screenshots (1.5.8)

1080 x 1920, Persian, dark theme, captured from the real Myket build by
app/src/testMyket/java/com/avikobeat/app/shots/MyketStoreShotsTest.kt (Robolectric, native graphics) with a
made-up library: invented song and artist names and generated abstract covers (no real artwork).
Regenerate: `G --offline :app:testMyketDebugUnitTest --tests "com.avikobeat.app.shots.MyketStore*" -Proborazzi.test.record=true`
then `python3 scripts/store/frame_shots.py docs/myket/screenshots/raw docs/myket/screenshots/framed`
(copy app/build/shots/myket-store/*.png into raw/ first).

| Framed (upload) | Raw | Caption |
|---|---|---|
| framed/01-home-mixes.png | raw/01-home-mixes.png | میکس‌های هر روز، از آهنگ‌های خودت |
| framed/02-now-playing-up-next.png | raw/02b-now-playing-queue.png (raw/02-now-playing.png: full cover) | پخش ساده و روان |
| framed/03-lock-player.png | raw/03-lock-player.png | کنترل از روی صفحهٔ قفل (2.5.4: do NOT upload; the lock screen player was removed, its shot test too. Remove this screenshot from the Myket listing.) |
