package app.halte.shortcuts

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.ui.graphics.vector.ImageVector

/** A way into the useful part of an app, without going through its feed. */
data class Shortcut(val id: String, val label: String, val icon: ImageVector, val intent: Intent)

object Shortcuts {
    /** Only those that really resolve on this phone. Empty for unknown apps. */
    fun forApp(context: Context, pkg: String): List<Shortcut> = candidates(pkg)
        .onEach { it.intent.setPackage(pkg) }
        .filter { resolves(context, it.intent) }

    // "Unverified": the app may accept the link and still open on its home page. Not seen on a phone yet.
    // instagram://explore is left out on purpose: it opens a grid of suggestions.
    private fun candidates(pkg: String): List<Shortcut> = when (pkg) {
        "com.instagram.android" -> listOf(messages("instagram://direct-inbox"))
        "com.google.android.youtube" -> listOf(
            Shortcut(
                "subscriptions", "Abonnements", Icons.Rounded.Subscriptions,
                link("https://www.youtube.com/feed/subscriptions"),
            ),
            // Unverified.
            Shortcut(
                "search", "Recherche", Icons.Rounded.Search,
                Intent("com.google.android.youtube.action.open.search"),
            ),
            Shortcut(
                "watch_later", "À regarder plus tard", Icons.Rounded.WatchLater,
                link("https://www.youtube.com/playlist?list=WL"),
            ),
        )
        // Unverified.
        "com.twitter.android" -> listOf(messages("https://x.com/messages"))
        // Unverified.
        "com.reddit.frontpage" -> listOf(messages("https://www.reddit.com/message/inbox"))
        else -> emptyList()
    }

    private fun messages(uri: String) =
        Shortcut("messages", "Messages", Icons.AutoMirrored.Rounded.Chat, link(uri))

    private fun link(uri: String) = Intent(Intent.ACTION_VIEW, Uri.parse(uri))

    private fun resolves(context: Context, intent: Intent): Boolean {
        val activity = context.packageManager
            .resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return false
        return activity.exported && activity.permission == null
    }
}
