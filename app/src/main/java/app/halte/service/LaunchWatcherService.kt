package app.halte.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import app.halte.Diagnostics
import app.halte.data.AppRule
import app.halte.data.HalteDatabase
import app.halte.data.UsageTime
import app.halte.friction.FrictionActivity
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
 * Only listens to window-state changes; never reads screen content.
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
                }
            }
            // Does not wake the phone up: the delay stands still while it sleeps.
            scope.launch {
                while (true) {
                    delay(TICK_MS)
                    try {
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

        val now = System.currentTimeMillis()
        OpenSessions.active.value.forEach { (pkg, session) ->
            if (rules[pkg] == null) return@forEach OpenSessions.end(pkg)
            if (session.leftAt == null && session.interruptAt != null && session.interruptAt <= now) {
                front = pkg
                // From here on the app needs a new decision, even if the screen below gets dismissed.
                OpenSessions.end(pkg)
                show(pkg, interruptedSince = session.openedAt)
            }
        }
        OpenSessions.dropExpired()
    }

    /** Shows the friction screen, and makes sure it really came up: the system can drop the request. */
    private fun show(pkg: String, interruptedSince: Long? = null) {
        if (FrictionActivity.resumedFor == pkg) return
        val askedAt = System.currentTimeMillis()
        val intent = FrictionActivity.intent(this, pkg, interruptedSince)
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
