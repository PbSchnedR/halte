package app.halte.friction

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import app.halte.data.AppRule
import app.halte.data.Gratitude
import app.halte.data.HalteDao
import app.halte.data.HalteDatabase
import app.halte.data.OpenAttempt
import app.halte.data.Outcome
import app.halte.data.Protection
import app.halte.data.UsageTime
import app.halte.data.extensions
import app.halte.data.lockOf
import app.halte.data.startOfDayMillis
import app.halte.service.OpenSessions
import app.halte.shorts.ShortVideos
import app.halte.shortcuts.Shortcut
import app.halte.shortcuts.Shortcuts
import app.halte.ui.appLabel
import app.halte.ui.loadIcon
import app.halte.ui.theme.HalteTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Outlives the activity, so the attempt is saved even though we finish() right away. */
private val recordScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

class FrictionActivity : ComponentActivity() {

    private lateinit var targetPkg: String
    private var startedAt = 0L
    private var answer: String? = null
    private var decided = false

    /** Set when the user is already in the app and gets interrupted: when they opened it. */
    private var interruptedSince: Long? = null

    /** The user is in the app and ran into its short videos. Nothing to decide, nothing to count. */
    private var shorts = false

    /** The app is closed for now: there was no choice to make, so nothing to count. */
    private var locked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // onNewIntent() restarts this screen for something else: then nothing may carry over from the previous one.
        val saved = savedInstanceState?.takeIf { it.getString(SAVED_VISIT) == visitOf(intent) }
        super.onCreate(saved)
        enableEdgeToEdge()
        targetPkg = intent.getStringExtra(EXTRA_PKG) ?: run { finish(); return }
        startedAt = saved?.getLong(SAVED_STARTED_AT) ?: System.currentTimeMillis()
        answer = saved?.getString(SAVED_ANSWER)
        decided = saved?.getBoolean(SAVED_DECIDED) ?: false
        interruptedSince = intent.getLongExtra(EXTRA_SINCE, 0L).takeIf { it > 0 }
        shorts = intent.getBooleanExtra(EXTRA_SHORTS, false)
        onBackPressedDispatcher.addCallback(this) { abandon(celebrate = false) }

        val dao = HalteDatabase.get(this).dao()
        val label = appLabel(this, targetPkg)
        val icon = loadIcon(this, targetPkg)
        val since = interruptedSince

        setContent {
            HalteTheme {
                when {
                    shorts -> Shorts(dao, label, icon)
                    since != null -> Interruption(dao, label, icon, since)
                    else -> Opening(dao, label, icon)
                }
            }
        }
    }

    @Composable
    private fun Opening(dao: HalteDao, label: String, icon: ImageBitmap?) {
        val loaded by produceState<PauseData?>(null) {
            value = withContext(Dispatchers.IO) {
                val rule = dao.getRule(targetPkg) ?: AppRule(targetPkg)
                val protection = Protection.of(dao.getSettings())
                val used = if (rule.dailyLimitMinutes > 0 && UsageTime.hasAccess(this@FrictionActivity)) {
                    UsageTime.foreground(this@FrictionActivity, startOfDayMillis())[targetPkg] ?: 0L
                } else null
                val lock = lockOf(rule, protection, used)
                locked = lock != null
                PauseData(
                    lock = lock,
                    rule = rule,
                    // +1: this attempt is only saved once the user decides.
                    attemptToday = dao.countAttemptsSince(targetPkg, startOfDayMillis()) + 1,
                    // A shortcut is a bonus: failing to read them must not cost the pause.
                    shortcuts = if (!rule.showShortcuts) emptyList()
                    else runCatching { Shortcuts.forApp(applicationContext, targetPkg) }.getOrDefault(emptyList()),
                )
            }
        }
        // Reading usage events can be slow; it is only needed on the last step, so it never blocks the screen.
        val usage by produceState<Long?>(null) {
            value = withContext(Dispatchers.IO) {
                if (UsageTime.hasAccess(this@FrictionActivity)) {
                    UsageTime.foreground(this@FrictionActivity, startOfDayMillis())[targetPkg] ?: 0L
                } else null
            }
        }
        val instead = instead(dao)
        var celebrating by rememberSaveable { mutableStateOf<Int?>(null) }

        val lock = loaded?.lock
        if (lock != null) return LockedScreen(
            label, icon, lock, loaded?.rule?.dailyLimitMinutes ?: 0, instead, ::openInstead, ::goHome,
        )
        val count = celebrating
        if (count != null) {
            Celebrate(count)
        } else {
            PauseFlow(
                label = label,
                icon = icon,
                data = loaded,
                usageTodayMs = usage,
                onAnswer = { answer = it },
                onGratitude = { text ->
                    val entry = Gratitude(text = text, timestamp = System.currentTimeMillis())
                    recordScope.launch { dao.insertGratitude(entry) }
                },
                instead = instead,
                onOpen = ::open,
                onInstead = ::openInstead,
                onAbandon = { abandon(celebrate = true) { celebrating = it } },
            )
        }
    }

    /** Empty until read: icons are slow to load, and the pause must not wait for them. */
    @Composable
    private fun instead(dao: HalteDao): List<InsteadApp> {
        val apps by produceState(emptyList<InsteadApp>()) {
            value = withContext(Dispatchers.IO) {
                runCatching { insteadApps(applicationContext, dao, Protection.of(dao.getSettings())) }.getOrDefault(emptyList())
            }
        }
        return apps
    }

    @Composable
    private fun Interruption(dao: HalteDao, label: String, icon: ImageBitmap?, since: Long) {
        val loaded by produceState<Pair<AppRule, String?>?>(null) {
            value = withContext(Dispatchers.IO) {
                (dao.getRule(targetPkg) ?: AppRule(targetPkg)) to nextIdea(dao)
            }
        }
        val rule = loaded?.first
        val chosen = chosenMinutes[targetPkg]
        InterruptionScreen(
            label = label,
            icon = icon,
            ready = rule != null,
            idea = loaded?.second,
            minutes = ((startedAt - since) / 60_000).toInt().coerceAtLeast(1),
            chosenMinutes = chosen,
            timerSeconds = rule?.timerSeconds ?: 0,
            more = extensions(chosen, rule?.sessionMinutes ?: 0),
            instead = instead(dao),
            onInstead = ::openInstead,
            onStop = ::goHome,
            onContinue = { backToApp(it, since) },
        )
    }

    @Composable
    private fun Shorts(dao: HalteDao, label: String, icon: ImageBitmap?) {
        val idea by produceState<String?>(null) { value = withContext(Dispatchers.IO) { nextIdea(dao) } }
        ShortsBlockedScreen(
            label = label,
            icon = icon,
            videos = ShortVideos.nameFor(targetPkg),
            idea = idea,
            // The app is right behind, already out of its video feed, and its session still runs.
            onBack = ::finish,
            onQuit = ::goHome,
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SAVED_VISIT, visitOf(targetPkg, interruptedSince ?: 0L, shorts))
        outState.putLong(SAVED_STARTED_AT, startedAt)
        outState.putString(SAVED_ANSWER, answer)
        outState.putBoolean(SAVED_DECIDED, decided)
    }

    override fun onResume() {
        super.onResume()
        resumedFor = targetPkg
        lastResumedPkg = targetPkg
        lastResumedAt = System.currentTimeMillis()
    }

    override fun onPause() {
        super.onPause()
        resumedFor = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Another guarded app was opened while this screen was up: drop the current one, restart.
        // The same goes for a real pause replacing the "short videos blocked" screen.
        val newPause = shorts && !intent.getBooleanExtra(EXTRA_SHORTS, false)
        if (intent.getStringExtra(EXTRA_PKG) != targetPkg || newPause) {
            record(Outcome.ABANDONED)
            setIntent(intent)
            recreate()
        }
    }

    override fun onStop() {
        super.onStop()
        // Left with Home or the app switcher: that counts as giving up.
        // Unless it was the app itself that opened a second screen over this one: the pause is then back in a
        // moment, and that one counts.
        if (!isChangingConfigurations) {
            record(Outcome.ABANDONED, unlessShownAgain = true)
            finish()
        }
    }

    /** [chosen]: the user picked [minutes] on this screen, rather than it coming from the rule. */
    private fun open(minutes: Int, chosen: Boolean, shortcut: Shortcut?) {
        if (decided) return
        record(Outcome.OPENED)
        if (chosen) chosenMinutes[targetPkg] = minutes else chosenMinutes.remove(targetPkg)
        backToApp(minutes, direct = shortcut?.intent)
    }

    private fun backToApp(minutes: Int, openedAt: Long = System.currentTimeMillis(), direct: Intent? = null) {
        if (isFinishing) return
        OpenSessions.start(targetPkg, minutes, openedAt)
        val wentDirect = direct != null &&
            runCatching { startActivity(Intent(direct).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!wentDirect) {
            // Same flags as a launcher tap: brings the existing task back where it was.
            packageManager.getLaunchIntentForPackage(targetPkg)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ?.let(::startActivity)
        }
        finish()
    }

    /**
     * Gives up on the app. With [celebrate], shows today's tally for a moment before going home,
     * so the choice gets acknowledged.
     */
    private fun abandon(celebrate: Boolean, show: (Int) -> Unit = {}) {
        val saved = record(Outcome.ABANDONED)
        if (!celebrate) return goHome()
        recordScope.launch {
            saved?.join()
            val count = HalteDatabase.get(applicationContext).dao().countAbandonedSince(startOfDayMillis())
            withContext(Dispatchers.Main) { show(count) }
            delay(1600)
            withContext(Dispatchers.Main) { goHome() }
        }
    }

    /** Turning to another app is giving up on this one. */
    private fun openInstead(pkg: String) {
        if (isFinishing) return
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        record(Outcome.ABANDONED)
        OpenSessions.quiet()
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun goHome() {
        if (isFinishing) return
        OpenSessions.quiet()
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    /** Interruptions and blocked videos are not openings, so they stay out of the stats. */
    private fun record(outcome: String, unlessShownAgain: Boolean = false) = if (decided || interruptedSince != null || shorts || locked) null else {
        decided = true
        val attempt = OpenAttempt(
            packageName = targetPkg,
            timestamp = startedAt,
            outcome = outcome,
            answer = answer,
            secondsOnScreen = ((System.currentTimeMillis() - startedAt) / 1000).toInt(),
        )
        val dao = HalteDatabase.get(applicationContext).dao()
        val leftAt = System.currentTimeMillis()
        recordScope.launch {
            if (unlessShownAgain) {
                delay(SHOWN_AGAIN_MS)
                if (lastResumedPkg == attempt.packageName && lastResumedAt > leftAt) return@launch
            }
            dao.insertAttempt(attempt)
        }
    }

    companion object {
        private const val EXTRA_PKG = "pkg"
        private const val EXTRA_SINCE = "since"
        private const val EXTRA_SHORTS = "shorts"
        private const val SAVED_VISIT = "visit"
        private const val SAVED_STARTED_AT = "startedAt"
        private const val SAVED_ANSWER = "answer"
        private const val SAVED_DECIDED = "decided"

        /** App this screen is currently shown for, if any. */
        @Volatile var resumedFor: String? = null
            private set
        @Volatile var lastResumedAt = 0L
            private set
        @Volatile private var lastResumedPkg: String? = null
        /** Longer than the service takes to put the pause back (see its show()). */
        private const val SHOWN_AGAIN_MS = 4_000L
        @Volatile private var lastIdea: String? = null

        /** How long the user said they would stay, per app. In memory only, like the sessions. Main thread only. */
        private val chosenMinutes = mutableMapOf<String, Int>()

        /** A random idea, not the same one twice in a row unless it is the only one. */
        private suspend fun nextIdea(dao: HalteDao): String? {
            val ideas = dao.getIdeas().map { it.text }
            val last = lastIdea
            return (ideas.filter { it != last }.randomOrNull() ?: ideas.randomOrNull()).also { lastIdea = it }
        }

        private fun visitOf(pkg: String?, since: Long, shorts: Boolean) = "$pkg|$since|$shorts"

        private fun visitOf(intent: Intent) = visitOf(
            intent.getStringExtra(EXTRA_PKG),
            intent.getLongExtra(EXTRA_SINCE, 0L),
            intent.getBooleanExtra(EXTRA_SHORTS, false),
        )

        /**
         * [interruptedSince]: when the user opened the app, if this interrupts them while they use it.
         * [shorts]: they ran into the app's short videos, which are blocked. The session is left alone.
         */
        fun intent(context: Context, pkg: String, interruptedSince: Long? = null, shorts: Boolean = false): Intent =
            Intent(context, FrictionActivity::class.java)
                .putExtra(EXTRA_PKG, pkg)
                .putExtra(EXTRA_SINCE, interruptedSince ?: 0L)
                .putExtra(EXTRA_SHORTS, shorts)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
