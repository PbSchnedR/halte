package app.halte.shorts

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/** Apps whose short-video feed Halte knows how to recognise. */
object ShortVideos {
    /**
     * How to recognise the feed of one app, by view names only. They come from public research, not from the
     * apps' makers: an app update can rename them, and the feed is then simply no longer blocked.
     */
    internal class Feed(
        val name: String,
        /** Any of these, filling the window, is the video player. */
        val players: List<String>,
        /** With one of these in view, the video was sent by a friend: that is a message, not the feed. */
        val sentByFriend: List<String> = emptyList(),
        /** A player inside this one is something else. */
        val notInside: String? = null,
    )

    // TikTok is nothing but a feed, and Facebook hides its view names: neither belongs here.
    private val feeds = mapOf(
        "com.instagram.android" to Feed(
            name = "Reels",
            // Not reel_viewer_root: despite the name, that is Stories.
            players = listOf("clips_viewer_view_pager", "clips_viewer_container", "clips_video_container"),
            sentByFriend = listOf("sender_username_or_fullname", "reply_bar_edittext", "reply_bar_container_scroll_view"),
            notInside = "merged_feed_view_pager",
        ),
        "com.google.android.youtube" to Feed(
            name = "Shorts",
            // Not reel_time_bar: it is also on the home page.
            players = listOf("reel_recycler", "reel_player_page_container", "reel_watch_player"),
        ),
        "com.snapchat.android" to Feed(
            name = "Spotlight",
            // Not opera_viewer: it also shows private Snaps.
            players = listOf("spotlight_container"),
        ),
    )

    /** What the app calls its short videos ("Reels", "Shorts"), or null when Halte cannot recognise them there. */
    fun nameFor(pkg: String): String? = feeds[pkg]?.name

    internal fun feedOf(pkg: String): Feed? = feeds[pkg]
}

/**
 * Tells whether the window in front shows a short-video feed. Asks for a few views by name and looks at their
 * position only: no walk through the screen, no text read, nothing kept.
 */
class FeedDetector {
    enum class Sight { FEED, NO_FEED, UNCLEAR, OTHER_APP }

    private var sentByFriendAt = 0L

    /** [root] is the window in front. Each question goes to the other app and may block: not on the main thread. */
    fun look(root: AccessibilityNodeInfo, pkg: String): Sight {
        if (root.packageName?.toString() != pkg) return Sight.OTHER_APP
        val feed = ShortVideos.feedOf(pkg) ?: return Sight.NO_FEED
        val window = Rect().also(root::getBoundsInScreen)

        val players = feed.players.flatMap { root.named(pkg, it) }.filter { it.fills(window) }
        if (players.isEmpty()) return Sight.NO_FEED
        if (feed.notInside != null) {
            val others = root.named(pkg, feed.notInside)
                .flatMap { outer -> feed.players.flatMap { outer.named(pkg, it) } }
            if (players.all { it in others }) return Sight.NO_FEED
        }

        val now = SystemClock.elapsedRealtime()
        if (feed.sentByFriend.any { name -> root.named(pkg, name).any { it.isVisibleToUser } }) {
            sentByFriendAt = now
            return Sight.NO_FEED
        }
        // Opening the keyboard hides those views for a moment.
        if (sentByFriendAt > 0 && now - sentByFriendAt < SENT_BY_FRIEND_MS) return Sight.UNCLEAR
        return Sight.FEED
    }

    private fun AccessibilityNodeInfo.named(pkg: String, name: String): List<AccessibilityNodeInfo> =
        findAccessibilityNodeInfosByViewId("$pkg:id/$name").orEmpty().filterNotNull()

    /** A video inside an ordinary feed takes about two thirds of the height, the player nearly all of it. */
    private fun AccessibilityNodeInfo.fills(window: Rect): Boolean {
        if (!isVisibleToUser) return false
        val seen = Rect().also(this::getBoundsInScreen)
        return seen.intersect(window) && seen.height() >= window.height() * MIN_HEIGHT
    }

    private companion object {
        const val MIN_HEIGHT = 0.8f
        const val SENT_BY_FRIEND_MS = 1_000L
    }
}
