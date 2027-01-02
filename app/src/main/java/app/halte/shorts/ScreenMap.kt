package app.halte.shorts

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** A part of the screen to cover. */
data class Spot(val kind: Kind, val area: Rect) {
    enum class Kind { TAB, FEED, EXPLORE }
}

/**
 * Finds the parts of an app that the user does not want to see. Like [FeedDetector], it asks for a few views by
 * name and looks at where they are. The names were seen in Instagram 447 and YouTube 21.14: if an update renames
 * them, nothing gets covered any more, and the app works as usual.
 */
object ScreenMap {
    private const val INSTAGRAM = "com.instagram.android"
    private const val YOUTUBE = "com.google.android.youtube"

    fun canHideFeed(pkg: String) = pkg == INSTAGRAM

    /** Null when this says nothing about [pkg]: [root] belongs to Halte's own cover. Goes to the other app: not on the main thread. */
    fun spots(root: AccessibilityNodeInfo, pkg: String, own: String, shorts: Boolean, feed: Boolean): List<Spot>? {
        when (root.packageName?.toString()) {
            own -> return null
            pkg -> Unit
            else -> return emptyList()
        }
        return when (pkg) {
            INSTAGRAM -> instagram(root, shorts, feed)
            YOUTUBE -> if (shorts) youtube(root) else emptyList()
            else -> emptyList()
        }
    }

    private fun instagram(root: AccessibilityNodeInfo, shorts: Boolean, feed: Boolean): List<Spot> {
        // Gone in messages, stories, comments and the "Following" feed: nothing to cover there.
        val tabs = root.seen("tab_bar") ?: root.seen("feed_tab") ?: return emptyList()
        return buildList {
            if (shorts) root.seen("clips_tab")?.let { add(Spot(Spot.Kind.TAB, it)) }
            if (!feed) return@buildList
            val window = Rect().also(root::getBoundsInScreen)

            val stories = root.seen("reels_tray_container")
            val logo = root.seen("title_logo")
            // A scrolled home page has neither. Its list is also used by pages with a written title: a list of posts.
            val scrolled = root.seen("sticky_header_list") != null && root.seen("action_bar_title") == null &&
                root.seen("action_bar_search_edit_text") == null && root.seen("profile_header_container") == null
            if (stories != null || logo != null || scrolled) {
                val bar = (root.seen("action_bar_title_view") ?: logo)?.bottom ?: (window.top + window.height() / 9)
                add(Spot(Spot.Kind.FEED, Rect(window.left, maxOf(stories?.bottom ?: 0, bar), window.right, tabs.top)))
                return@buildList
            }

            val search = root.named("action_bar_search_edit_text").firstOrNull { it.isVisibleToUser }
            if (search != null && !search.isFocused && search.isEmptySearch()) {
                val bar = Rect().also(search::getBoundsInScreen)
                add(Spot(Spot.Kind.EXPLORE, Rect(window.left, bar.bottom, window.right, tabs.top)))
            }
        }.filter { it.area.height() > 0 && it.area.width() > 0 }
    }

    /** What Instagram writes in the empty search field. Anything else is a search: leave its results alone. */
    private fun AccessibilityNodeInfo.isEmptySearch(): Boolean {
        val written = text?.toString()?.trim().orEmpty()
        return written.isEmpty() || isShowingHintText || SEARCH_HINTS.any { written.startsWith(it, ignoreCase = true) }
    }

    /** The bottom bar has no name per button, only what a screen reader says. */
    private fun youtube(root: AccessibilityNodeInfo): List<Spot> {
        val bar = root.named("pivot_bar").firstOrNull { it.isVisibleToUser } ?: return emptyList()
        val button = bar.find(depth = 3) {
            it.contentDescription?.toString().equals("Shorts", true) || it.text?.toString().equals("Shorts", true)
        } ?: return emptyList()
        return listOf(Spot(Spot.Kind.TAB, Rect().also(button::getBoundsInScreen)))
    }

    /** The logo itself does not react, what holds it does. */
    fun openMenu(root: AccessibilityNodeInfo): Boolean =
        root.named("action_bar_title_view").firstOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

    fun chooseFollowing(root: AccessibilityNodeInfo): Boolean {
        val labels = root.named("context_menu_item_label")
        val items = root.named("context_menu_item")
        // In a language not listed here: "Following" is the first of the two.
        val row = labels.firstOrNull { it.text?.toString()?.trim()?.lowercase() in FOLLOWING }
            ?: items.firstOrNull { it.contentDescription?.toString()?.trim()?.lowercase() in FOLLOWING }
            ?: items.takeIf { it.size == 2 }?.first()
            ?: return false
        var node: AccessibilityNodeInfo? = row
        repeat(5) {
            val at = node ?: return false
            if (at.isClickable) return at.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            node = at.parent
        }
        return false
    }

    private fun AccessibilityNodeInfo.named(name: String): List<AccessibilityNodeInfo> =
        findAccessibilityNodeInfosByViewId("$packageName:id/$name").orEmpty().filterNotNull()

    private fun AccessibilityNodeInfo.seen(name: String): Rect? =
        named(name).firstOrNull { it.isVisibleToUser }?.let { Rect().also(it::getBoundsInScreen) }
            ?.takeIf { it.height() > 0 && it.width() > 0 }

    private fun AccessibilityNodeInfo.find(depth: Int, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        for (i in 0 until childCount) {
            val child = getChild(i) ?: continue
            if (test(child)) return child
            if (depth > 1) child.find(depth - 1, test)?.let { return it }
        }
        return null
    }

    private val FOLLOWING = setOf(
        "following", "suivis", "suivi(e)s", "suivi", "abonnements", "siguiendo", "seguidos", "seguindo",
        "a seguir", "gefolgt", "seguiti", "segui già",
    )
    private val SEARCH_HINTS = listOf("search", "recherche", "busca", "ask meta", "demande", "pregunt", "suche", "cerca", "pesquis")
}
