# Myket pack for Aviko Beat 1.5.8 (اویکو بیت)

Everything needed to publish the `myket` build on Myket. General rules and history: ../myket.md.

| File | What |
|---|---|
| store-listing-fa.md | Persian title, short and full description, features, 1.5.8 changelog (fa + en), category |
| privacy-policy.md | Privacy policy (fa + en): offline, no data collected, contact email |
| permissions.md | Every permission of the Myket APK with its reason, per Android version |
| content-rating.md | Answers for the content-rating questions and the note for the reviewer |
| icon-512.png | 512 x 512 store icon, the same mark as the launcher icon (new coral-red note, 1.5.8) |
| screenshots/ | raw/ = 1080 x 1920 captures of the real Myket build (MyketStoreShotsTest, made-up library and covers); framed/ = the same on the brand gradient with a Persian caption (upload these, or raw/ if Myket rejects framed ones) |

Contact for the store page and the app: **Thehadimoradi@gmail.com** (in the app: Settings > About > Contact us).

## Upload checklist (what is ready)
- APK: `Aviko-Beat-1.5.8-myket.apk` from the GitHub release v1.5.8. Package `com.avikobeat.app`,
  versionCode 14, signed with the release key (SHA-256 53018395...ef36), no INTERNET permission,
  minSdk 24, targetSdk 37. The universal Myket APK runs on armeabi-v7a, arm64-v8a and x86_64.
- Title «اویکو بیت», short and full description, changelog: store-listing-fa.md.
- Icon: icon-512.png. Screenshots: screenshots/framed/01..03.
- Category: موسیقی و صدا. Price: free. No in-app purchases, no ads.
- Privacy policy: privacy-policy.md (Myket asks for a link: publish it on a page you own, e.g. the
  repo's docs page, but see the link rule below).
- Content rating: content-rating.md (3+).

## Owner-only steps (cannot be done by anyone else; no account was created for you)
1. **Developer account** on https://developer.myket.ir with your own email and phone (Myket sends a
   code). Choose personal (حقیقی) or company (حقوقی).
2. **Identity**: national ID card image and the details Myket asks for; for a company, its
   registration documents. Accept the publishing contract (the text you pasted) in the panel.
3. **شناسهٔ الکترونیکی محتوای دیجیتال** (contract 6.20): Myket will not publish an app without the
   digital content ID from the Ministry of Culture (samandehi / ارشاد). Apply with the app name,
   package and description; put the ID in the panel when it arrives.
4. **Payment details** (Sheba) only if you ever sell something; the app is free, so this can wait.
5. **Contact in the app and on the page** (contract 6.13 ز): the email is in the app and in these
   docs. The contract also mentions a phone number; you asked for email only. If the reviewer asks
   for a phone number, add it to the store page (not the app) or tell me to add a row.
6. **Other channels** (contract 6.21): wherever you announce the app (GitHub README, Telegram
   channel), Myket must be named next to the other download places. Add the Myket link to the
   GitHub README and the Telegram channel description once the app page exists. (The Myket APK
   itself contains no links to GitHub, Telegram or any other download place.)
7. **Upload** the Myket APK, fill the listing from store-listing-fa.md, add the screenshots and icon,
   the reviewer note from content-rating.md, and submit. Review takes up to 3 working days.
8. After Myket publishes 1.5.8, set `update.myket.latestVersionCode` to 14 in
   catalog/app-config.json (only then; see ../myket.md). The Myket build itself has no network and
   never reads that file, so this only matters for a later network-enabled Myket build.
