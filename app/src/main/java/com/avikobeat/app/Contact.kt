package com.avikobeat.app

import android.content.Intent
import android.net.Uri

// How people reach the app's maker: one support email, shown in Settings >
// About in both builds (Myket asks for a contact in the app). No phone
// number. Empty EMAIL hides the row.
object Contact {
    const val EMAIL = "Thehadimoradi@gmail.com"

    fun subject(version: String = BuildConfig.VERSION_NAME) = "Aviko Beat $version"

    // Opens an email app with the address and subject filled in (only apps
    // that handle mailto: answer ACTION_SENDTO, so no chooser of other apps).
    fun emailIntent(version: String = BuildConfig.VERSION_NAME): Intent =
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, subject(version))
        }
}
