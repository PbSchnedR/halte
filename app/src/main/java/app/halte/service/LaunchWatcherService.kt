package app.halte.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import app.halte.Diagnostics
import app.halte.data.AppRule
import app.halte.data.HalteDatabase
import app.halte.friction.FrictionActivity
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Watches which app comes to the foreground and puts the friction screen in front of guarded apps.
 * Only listens to window-state changes; never reads screen content.
 */
class LaunchWatcherService : AccessibilityService() {

    // An error here must never take the service down: Android would then mark it "not working".
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, e -> Diagnostics.record(this, "Service : lecture des règles", e) }
    )

    @Volatile private var rules: Map<String, AppRule> = emptyMap()

    /** Package of the last *activity* seen in front. */
    private var lastForeground: String? = null

    override fun onServiceConnected() {
        running = true
        scope.launch {
            HalteDatabase.get(this@LaunchWatcherService).dao().observeRules().collect { list ->
                rules = list.filter { it.enabled }.associateBy { it.packageName }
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

        // System sheets shown over an app (share sheet, app chooser, permission prompt) are
        // activities too. Treat them as overlays: coming back from one is not "opening" the app.
        if (pkg in OVERLAY_PACKAGES) return
        // Keyboards, notification shade, toasts and in-app dialogs also fire this event.
        // Only a real activity means the user switched app, except for guarded apps: some report
        // a class name that is not a resolvable activity, and missing them is worse than an extra pause.
        if (!isActivity(pkg, cls) && rules[pkg] == null) return
        if (pkg == lastForeground) return
        lastForeground = pkg

        if (pkg == packageName) return
        if (rules[pkg] == null) return
        if (GracePeriods.isActive(pkg)) return

        startActivity(FrictionActivity.intent(this, pkg))
    }

    private fun isActivity(pkg: String, cls: String): Boolean = try {
        packageManager.getActivityInfo(ComponentName(pkg, cls), 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        running = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** True while the system has this service bound in our process. Lets the UI spot a ticked-but-killed service. */
        @Volatile var running = false
            private set

        private val OVERLAY_PACKAGES = setOf(
            "android",
            "com.android.intentresolver",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.systemui",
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
