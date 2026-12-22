# Permissions of the Myket build (justifications for the reviewer)

Merged manifest of the `myket` variant (checked by MyketBuildTest and by androguard on the release APK).

| Permission | API levels | Why (فارسی) |
|---|---|---|
| `READ_MEDIA_AUDIO` | Android 13+ | خواندن و پخش آهنگ‌های روی گوشی (تنها کار اصلی برنامه). |
| `READ_EXTERNAL_STORAGE` (maxSdkVersion 32) | Android 7 to 12 | همان کار برای اندرویدهای قدیمی‌تر؛ از اندروید ۱۳ درخواست نمی‌شود. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | 9+ / 14+ | ادامهٔ پخش موسیقی وقتی صفحه خاموش است یا برنامه بسته است (سرویس پخش رسانه). |
| `WAKE_LOCK` | all | خاموش نشدن پردازنده وسط پخش آهنگ؛ و برای کار پس‌زمینهٔ بررسی صدا (WorkManager). |
| `POST_NOTIFICATIONS` | Android 13+ | اعلان کنترل پخش (قبلی، پخش/توقف، بعدی، پسند). از کاربر پرسیده می‌شود. |
| `USE_FULL_SCREEN_INTENT` | 10+ | پخش‌کنندهٔ روی صفحهٔ قفل (اختیاری، در تنظیمات): وقتی صفحه روی قفل روشن می‌شود و آهنگ در حال پخش است، کاور و دکمه‌ها نمایش داده می‌شود. فقط با `setShowWhenLocked`، قفل گوشی را باز نمی‌کند و صفحه را روشن نمی‌کند. در اندروید ۱۴ به بعد خود کاربر در تنظیمات گوشی اجازه می‌دهد. |
| `com.avikobeat.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | 33+ | added by AndroidX itself for its own internal receivers; not a user permission. |

Not requested: `INTERNET`, `ACCESS_NETWORK_STATE` (removed with `tools:node="remove"`),
`RECEIVE_BOOT_COMPLETED` (removed; WorkManager reschedules at the next app start), location, contacts,
camera, microphone, SMS, phone, `QUERY_ALL_PACKAGES`, `REQUEST_INSTALL_PACKAGES`,
`MANAGE_EXTERNAL_STORAGE`, `SYSTEM_ALERT_WINDOW`.

If the user denies the audio permission, the app shows an empty state with a button to ask again
or open the app's settings; nothing else needs a permission.
