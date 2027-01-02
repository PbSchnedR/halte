package app.halte.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import app.halte.Diagnostics
import app.halte.data.AppRule
import app.halte.data.HalteDatabase
import app.halte.data.Protection
import app.halte.data.SettingKey
import app.halte.data.UsageTime
import app.halte.data.lockOf
import app.halte.data.startOfDayMillis
import app.halte.friction.FrictionActivity
import app.halte.shorts.Covers
import app.halte.shorts.FeedDetector
import app.halte.shorts.FeedDetector.Sight
import app.halte.shorts.ScreenMap
import app.halte.shorts.ShortVideos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Watches which app comes to the foreground and puts the friction screen in front of guarded apps,
 * when they open and again after a while if the user asked to be interrupted.
 * Only listens to window-state changes. The one exception is an app whose short videos or suggested feed the user
 * asked to block, after agreeing to it: while that app is in front, its screen is checked for the video player
 * (see [FeedDetector]) and for the parts to cover (see [ScreenMap]).
 *
 * The rule is: a guarded app in front without a session (see [OpenSessions]) gets a pause.
 * Nothing depends on having seen the user leave, because some launchers do not always report it.
 */
class LaunchWatcherService : AccessibilityService() {

    // An error here must never take the service down: Android would then mark it "not working".
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, e -> Diagnostics.record(this, "Service : tâche de fond", e) }
    )

    private var loadedRules: Map<String, AppRule>? = null
    private val rules: Map<String, AppRule> get() = loadedRules.orEmpty()

    /** App last seen in front. The friction screen itself is not counted. */
    private var front: String? = null
    private var launcher: String? = null
    private var showing: Job? = null

    /** The user agreed to have the screen looked at, see [SettingKey.READ_SCREEN]. */
    private var mayReadScreen = false
    private var listeningToContent = false
    private val feedDetector = FeedDetector()
    private var looking: Job? = null
    private var lookAgain = false

    private var protection = Protection()
    /** Time used today by the apps with a daily limit, read now and then. */
    private var usedToday = emptyMap<String, Long>()
    private var usedReadAt = 0L

    private val covers by lazy { Covers(this, ::openFollowing) }
    private var covering: Job? = null
    private var coverAgain = false
    private var openingFollowing = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> OpenSessions.leaveAllBut(null)
                Intent.ACTION_USER_PRESENT -> onUnlocked()
            }
        }
    }
    private var receiverOn = false

    override fun onServiceConnected() {
        running = true
        launcher = findLauncher()
        listeningToContent = serviceInfo?.let { it.eventTypes and AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED != 0 } ?: false
        updateListening()
        if (!receiverOn) {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) }
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverOn = true
            scope.launch {
                HalteDatabase.get(this@LaunchWatcherService).dao().observeRules().collect { list ->
                    val first = loadedRules == null
                    loadedRules = list.filter { it.enabled }.associateBy { it.packageName }
                    // An app may have come up while the rules were being read.
                    if (first) front?.let(::onFront)
                    updateListening()
                }
            }
            scope.launch {
                HalteDatabase.get(this@LaunchWatcherService).dao().observeSettings().collect { all ->
                    mayReadScreen = all.any { it.key == SettingKey.READ_SCREEN && it.value == "1" }
                    protection = Protection.of(all)
                    updateListening()
                }
            }
            // Does not wake the phone up: the delay stands still while it sleeps.
            scope.launch {
                while (true) {
                    delay(TICK_MS)
                    try {
                        HalteDatabase.get(this@LaunchWatcherService).dao().endPauses(System.currentTimeMillis())
                        if (rules.isNotEmpty()) tick()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Diagnostics.record(this@LaunchWatcherService, "Service : suivi", e)
                    }
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        try {
            handle(event)
            if (listeningToContent && event.packageName?.toString() == front) {
                lookForShorts()
                updateCovers()
            }
        } catch (e: Exception) {
            Diagnostics.record(this, "Service : événement ${event.packageName}", e)
        }
    }

    private fun handle(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return

        // System sheets shown over an app (share sheet, photo picker, permission prompt) are
        // activities too. Treat them as overlays: coming back from one is not "opening" the app.
        if (pkg in OVERLAY_PACKAGES) return
        if (cls == FrictionActivity::class.java.name) return
        // Keyboards, toasts and in-app dialogs also fire this event.
        // Only a real activity means the user switched app.
        if (isActivity(pkg, cls)) return onFront(pkg)
        // Some guarded apps report a class that is not a resolvable activity. Do not miss them, but make sure
        // it is not a bubble or a toast over another app.
        if (rules[pkg] != null && "Toast" !in cls) scope.launch {
            delay(300)
            if (isInFront(pkg)) onFront(pkg)
        }
    }

    private fun onFront(pkg: String) {
        front = pkg
        if (!hidesSomething(pkg)) covers.clear()
        updateListening()
        if (pkg == launcher) return OpenSessions.endAll()
        OpenSessions.leaveAllBut(pkg)
        if (rules[pkg] == null || OpenSessions.resume(pkg)) return

        val quiet = OpenSessions.quietUntil - System.currentTimeMillis()
        if (quiet <= 0) return show(pkg)
        // The user has just given up: most likely the app's window closing. Look again in a moment.
        scope.launch {
            delay(quiet + 300)
            if (front == pkg && isInFront(pkg) && !OpenSessions.resume(pkg)) show(pkg)
        }
    }

    /** The friction screen closes when the screen turns off, which would leave the app free on unlock. */
    private fun onUnlocked() {
        launcher = findLauncher()
        val pkg = front ?: return
        if (rules[pkg] == null) return
        scope.launch {
            delay(700)
            if (front == pkg && isInFront(pkg)) onFront(pkg)
        }
    }

    private suspend fun tick() {
        val awake = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (!awake) {
            OpenSessions.leaveAllBut(null)
            return OpenSessions.dropExpired()
        }

        // Second opinion from the system, when allowed: catches an app switch no event told us about.
        val before = front
        val top = topPackage(RECENT_MS)
        if (top != null && top != packageName && top !in OVERLAY_PACKAGES && front == before) onFront(top)

        readUsedToday()
        val now = System.currentTimeMillis()
        OpenSessions.active.value.forEach { (pkg, session) ->
            val rule = rules[pkg] ?: return@forEach OpenSessions.end(pkg)
            if (session.leftAt == null && FrictionActivity.resumedFor != pkg && lockOf(rule, protection, usedToday[pkg]) != null) {
                front = pkg
                OpenSessions.end(pkg)
                // The screen finds out by itself that the app is closed for now.
                return@forEach show(pkg)
            }
            // The "short videos blocked" screen is up: the interruption can wait until the user is back in the app.
            if (FrictionActivity.resumedFor == pkg) return@forEach
            if (session.leftAt == null && session.interruptAt != null && session.interruptAt <= now) {
                front = pkg
                // From here on the app needs a new decision, even if the screen below gets dismissed.
                OpenSessions.end(pkg)
                show(pkg, interruptedSince = session.openedAt)
            }
        }
        OpenSessions.dropExpired()
    }

    /** Going through a day of events takes a moment, so not at every tick. */
    private suspend fun readUsedToday() {
        val limited = rules.values.any { it.dailyLimitMinutes > 0 && it.packageName == front }
        val now = SystemClock.elapsedRealtime()
        if (!limited || usedReadAt > 0 && now - usedReadAt < USED_MS) return
        usedReadAt = now
        usedToday = withContext(Dispatchers.IO) { UsageTime.foreground(applicationContext, startOfDayMillis()) }
    }

    /** Shows the friction screen, and makes sure it really came up: the system can drop the request. */
    private fun show(pkg: String, interruptedSince: Long? = null, shorts: Boolean = false) {
        if (FrictionActivity.resumedFor == pkg) return
        covers.clear()
        val askedAt = System.currentTimeMillis()
        val intent = FrictionActivity.intent(this, pkg, interruptedSince, shorts)
        startActivity(intent)
        showing?.cancel()
        showing = scope.launch {
            repeat(3) {
                delay(1_200)
                if (FrictionActivity.lastResumedAt >= askedAt || front != pkg || !isInFront(pkg)) return@launch
                startActivity(intent)
            }
        }
    }

    private fun blocksShorts(pkg: String) =
        mayReadScreen && rules[pkg]?.blockShorts == true && ShortVideos.nameFor(pkg) != null

    private fun hidesFeed(pkg: String) =
        mayReadScreen && rules[pkg]?.hideFeed == true && ScreenMap.canHideFeed(pkg)

    private fun hidesSomething(pkg: String) = blocksShorts(pkg) || hidesFeed(pkg)

    /** Asks the system for screen changes only while an app with something to block is in front. */
    private fun updateListening() {
        val wanted = front?.let(::hidesSomething) ?: false
        if (wanted == listeningToContent) return
        // Must never cost a pause: this runs on the way to showing one.
        try {
            val info = serviceInfo ?: return
            val flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            val content = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            info.eventTypes = if (wanted) info.eventTypes or content else info.eventTypes and content.inv()
            info.flags = if (wanted) info.flags or flags else info.flags and flags.inv()
            serviceInfo = info
            listeningToContent = wanted
        } catch (e: Exception) {
            Diagnostics.record(this, "Service : réglage de l'écoute", e)
        }
    }

    /** True when the user is really in [pkg], past the pause. */
    private fun isInside(pkg: String): Boolean {
        val session = OpenSessions.active.value[pkg]
        return session != null && session.leftAt == null && FrictionActivity.resumedFor == null
    }

    /** The app in front, if its short videos are blocked. */
    private fun shortsTarget(): String? = front?.takeIf { blocksShorts(it) && isInside(it) }

    private fun coverTarget(): String? = front?.takeIf { hidesSomething(it) && isInside(it) && !openingFollowing }

    /**
     * Keeps the covers over what the user does not want to see. While some are up it also looks on its own now and
     * then: a cover must never stay behind over another screen.
     */
    private fun updateCovers() {
        coverAgain = true
        if (covering?.isActive == true) return
        covering = scope.launch {
            try {
                while (coverAgain || covers.visible) {
                    coverAgain = false
                    val pkg = coverTarget()
                    if (pkg == null) {
                        covers.clear()
                        break
                    }
                    val spots = withContext(Dispatchers.Default) {
                        rootInActiveWindow?.let { ScreenMap.spots(it, pkg, packageName, blocksShorts(pkg), hidesFeed(pkg)) }
                    }
                    // Null: between two screens, or a finger on the cover itself. Nothing has changed then.
                    if (coverTarget() != pkg) covers.clear() else if (spots != null) covers.show(pkg, spots)
                    for (i in 1..COVER_IDLE_MS / COVER_MS) {
                        delay(COVER_MS)
                        if (coverAgain) break
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                covers.clear()
                Diagnostics.record(this@LaunchWatcherService, "Service : masquage", e)
                delay(10_000)
            }
        }
    }

    /** Instagram has no link to the accounts the user follows: open its own menu and choose for them. */
    private fun openFollowing() {
        val pkg = coverTarget() ?: return
        openingFollowing = true
        scope.launch {
            try {
                val opened = withContext(Dispatchers.Default) {
                    if (rootInActiveWindowOf(pkg)?.let(ScreenMap::openMenu) != true) return@withContext false
                    repeat(12) {
                        delay(150)
                        if (rootInActiveWindowOf(pkg)?.let(ScreenMap::chooseFollowing) == true) return@withContext true
                    }
                    false
                }
                if (opened) delay(900)
                else Toast.makeText(
                    this@LaunchWatcherService, "Touche le logo Instagram en haut, puis « Suivis ».", Toast.LENGTH_LONG
                ).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diagnostics.record(this@LaunchWatcherService, "Service : fil des abonnements", e)
            } finally {
                openingFollowing = false
                updateCovers()
            }
        }
    }

    /** The button just pressed is in Halte's own window, which may still be the active one for a moment. */
    private suspend fun rootInActiveWindowOf(pkg: String): AccessibilityNodeInfo? {
        repeat(6) {
            rootInActiveWindow?.takeIf { it.packageName?.toString() == pkg }?.let { return it }
            delay(80)
        }
        return null
    }

    /** Called for every screen change, so the looks are spaced out. A change during the wait gets a last look. */
    private fun lookForShorts() {
        if (shortsTarget() == null) return
        lookAgain = true
        if (looking?.isActive == true) return
        looking = scope.launch {
            try {
                var seenSince = 0L
                while (lookAgain || seenSince > 0) {
                    lookAgain = false
                    val pkg = shortsTarget() ?: break
                    val sight = look(pkg)
                    val now = SystemClock.elapsedRealtime()
                    when {
                        sight != Sight.FEED -> {
                            seenSince = 0
                            if (sight == Sight.UNCLEAR) lookAgain = true
                        }
                        seenSince == 0L -> seenSince = now
                        // Seen twice: not just a screen passing by.
                        now - seenSince >= CONFIRM_MS -> {
                            seenSince = 0
                            leaveShorts(pkg)
                            delay(COOLDOWN_MS)
                        }
                    }
                    delay(LOOK_MS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diagnostics.record(this@LaunchWatcherService, "Service : vidéos courtes", e)
                // Whatever broke would break again at the next screen change.
                delay(10_000)
            }
        }
    }

    /** Null when the system gives no window, which happens between two screens. */
    private suspend fun look(pkg: String): Sight? = withContext(Dispatchers.Default) {
        rootInActiveWindow?.let { feedDetector.look(it, pkg) }
    }

    /** Goes back out of the feed, then says why. The session is left alone: the user is still in the app. */
    private suspend fun leaveShorts(pkg: String) {
        var sight: Sight? = Sight.FEED
        var backs = 0
        while (sight == Sight.FEED && backs < 2) {
            if (shortsTarget() != pkg) return
            backs++
            // Back may close the app, and its closing window must not be taken for an opening.
            OpenSessions.quiet()
            performGlobalAction(GLOBAL_ACTION_BACK)
            // Give the app time to change screen: a second Back too early would go one step too far.
            for (i in 1..5) {
                delay(LOOK_MS)
                sight = look(pkg)
                if (sight == Sight.NO_FEED || sight == Sight.OTHER_APP) break
            }
        }

        // Back closed the app: there is nothing to return to, so a word is enough.
        if (front == launcher) return tellShortsBlocked(pkg)
        if (shortsTarget() != pkg) return
        when (sight) {
            Sight.OTHER_APP -> tellShortsBlocked(pkg)
            Sight.FEED -> {
                OpenSessions.quiet()
                performGlobalAction(GLOBAL_ACTION_HOME)
                tellShortsBlocked(pkg)
            }
            else -> show(pkg, shorts = true)
        }
    }

    private fun tellShortsBlocked(pkg: String) = Toast.makeText(
        this, "Les vidéos courtes (${ShortVideos.nameFor(pkg)}) sont bloquées.", Toast.LENGTH_LONG
    ).show()

    /** True unless the system says another app is in front. */
    private suspend fun isInFront(pkg: String): Boolean = topPackage(3_600_000L).let { it == null || it == pkg }

    private suspend fun topPackage(withinMs: Long): String? =
        withContext(Dispatchers.IO) { UsageTime.topPackage(applicationContext, withinMs) }

    private fun findLauncher(): String? = packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
    )?.activityInfo?.packageName

    private fun isActivity(pkg: String, cls: String): Boolean = try {
        packageManager.getActivityInfo(ComponentName(pkg, cls), 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        covers.clear()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        running = false
        if (receiverOn) unregisterReceiver(screenReceiver)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** True while the system has this service bound in our process. Lets the UI spot a ticked-but-killed service. */
        @Volatile var running = false
            private set

        private const val TICK_MS = 3_000L
        private const val LOOK_MS = 200L
        private const val CONFIRM_MS = 250L
        private const val COOLDOWN_MS = 800L
        private const val COVER_MS = 100L
        private const val COVER_IDLE_MS = 600L
        private const val USED_MS = 20_000L
        /** Longer than a tick, so no app switch falls between two looks. */
        private const val RECENT_MS = 10_000L

        private val OVERLAY_PACKAGES = setOf(
            "android",
            "com.android.intentresolver",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.systemui",
            "com.android.providers.media.module",
            "com.google.android.providers.media.module",
            "com.android.documentsui",
            "com.google.android.documentsui",
        )

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, LaunchWatcherService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }
    }
}
