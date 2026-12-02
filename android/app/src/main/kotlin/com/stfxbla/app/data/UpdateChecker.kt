package com.stfxbla.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Opens the GitHub Releases page in the system browser instead of self-updating in-app.
 */
object UpdateChecker {
    const val RELEASES_URL = "https://github.com/ZinexDa/sonic-the-fighters-recomp/releases"

    fun openReleasesPage(context: Context): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
