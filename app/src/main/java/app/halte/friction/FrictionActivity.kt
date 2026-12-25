package app.halte.friction

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.halte.data.AppRule
import app.halte.data.HalteDao
import app.halte.data.HalteDatabase
import app.halte.data.OpenAttempt
import app.halte.data.Outcome
import app.halte.data.UsageTime
import app.halte.data.formatDuration
import app.halte.data.ordinal
import app.halte.data.startOfDayMillis
import app.halte.service.OpenSessions
import app.halte.ui.appLabel
import app.halte.ui.components.AppIcon
import app.halte.ui.components.Chip
import app.halte.ui.components.HalteCard
import app.halte.ui.components.LabeledField
import app.halte.ui.components.PillButton
import app.halte.ui.components.PillKind
import app.halte.ui.loadIcon
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

/** Outlives the activity, so the attempt is saved even though we finish() right away. */
private val recordScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private data class FrictionData(
    val rule: AppRule,
    val attemptToday: Int,
    val usageTodayMs: Long?,
)

class FrictionActivity : ComponentActivity() {

    private lateinit var targetPkg: String
    private var startedAt = 0L
    private var answer: String? = null
    private var decided = false

    /** Set when the user is already in the app and gets interrupted: when they opened it. */
    private var interruptedSince: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        targetPkg = intent.getStringExtra(EXTRA_PKG) ?: run { finish(); return }
        startedAt = System.currentTimeMillis()
        interruptedSince = intent.getLongExtra(EXTRA_SINCE, 0L).takeIf { it > 0 }
        onBackPressedDispatcher.addCallback(this) { abandon(celebrate = false) }

        val dao = HalteDatabase.get(this).dao()
        val label = appLabel(this, targetPkg)
        val icon = loadIcon(this, targetPkg)

        val since = interruptedSince
        if (since != null) {
            setContent { HalteTheme { Interruption(dao, label, icon, since) } }
            return
        }

        setContent {
            HalteTheme {
                val p = Halte.palette
                val loaded by produceState<Pair<AppRule, Int>?>(null) {
                    value = withContext(Dispatchers.IO) {
                        val rule = dao.getRule(targetPkg) ?: AppRule(targetPkg)
                        // +1: this attempt is only saved once the user decides.
                        rule to dao.countAttemptsSince(targetPkg, startOfDayMillis()) + 1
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
                var celebrating by remember { mutableStateOf<Int?>(null) }

                Box(Modifier.fillMaxSize().background(p.page)) {
                    val d = loaded?.let { (rule, attempt) -> FrictionData(rule, attempt, usage) }
                    when {
                        celebrating != null -> Celebrate(celebrating!!)
                        d == null -> FrictionHeader(label, icon, attemptToday = null)
                        else -> FrictionFlow(
                            label = label,
                            icon = icon,
                            data = d,
                            onAnswer = { answer = it },
                            onOpen = ::open,
                            onAbandon = {
                                abandon(celebrate = true) { count -> celebrating = count }
                            },
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Interruption(dao: HalteDao, label: String, icon: androidx.compose.ui.graphics.ImageBitmap?, since: Long) {
        val loaded by produceState<Pair<AppRule, String?>?>(null) {
            value = withContext(Dispatchers.IO) {
                val ideas = dao.getIdeas().map { it.text }
                // Not the same one twice in a row, unless it is the only one.
                val idea = (ideas - lastIdea).randomOrNull() ?: ideas.randomOrNull()
                lastIdea = idea
                (dao.getRule(targetPkg) ?: AppRule(targetPkg)) to idea
            }
        }
        val minutes = ((startedAt - since) / 60_000).toInt().coerceAtLeast(1)
        Box(Modifier.fillMaxSize().background(Halte.palette.page)) {
            val d = loaded
            if (d == null) FrictionHeader(label, icon, attemptToday = null)
            else InterruptionFlow(
                label = label,
                icon = icon,
                idea = d.second,
                minutes = minutes,
                timerSeconds = d.first.timerSeconds,
                nextMinutes = d.first.interruptMinutes,
                onStop = ::goHome,
                onContinue = { backToApp(d.first.interruptMinutes, since) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        resumedFor = targetPkg
        lastResumedAt = System.currentTimeMillis()
    }

    override fun onPause() {
        super.onPause()
        resumedFor = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Another guarded app was opened while this screen was up: drop the current one, restart.
        if (intent.getStringExtra(EXTRA_PKG) != targetPkg) {
            record(Outcome.ABANDONED)
            setIntent(intent)
            recreate()
        }
    }

    override fun onStop() {
        super.onStop()
        // Left with Home or the app switcher: that counts as giving up.
        if (!isChangingConfigurations) {
            record(Outcome.ABANDONED)
            finish()
        }
    }

    private fun open() {
        record(Outcome.OPENED)
        val pkg = targetPkg
        recordScope.launch {
            val minutes = HalteDatabase.get(applicationContext).dao().getRule(pkg)?.interruptMinutes ?: 0
            withContext(Dispatchers.Main) { backToApp(minutes) }
        }
    }

    private fun backToApp(interruptMinutes: Int, openedAt: Long = System.currentTimeMillis()) {
        OpenSessions.start(targetPkg, interruptMinutes, openedAt)
        // Same flags as a launcher tap: brings the existing task back where it was.
        packageManager.getLaunchIntentForPackage(targetPkg)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?.let(::startActivity)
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

    /** Interruptions are not openings, so they stay out of the stats. */
    private fun record(outcome: String) = if (decided || interruptedSince != null) null else {
        decided = true
        val attempt = OpenAttempt(
            packageName = targetPkg,
            timestamp = startedAt,
            outcome = outcome,
            answer = answer,
            secondsOnScreen = ((System.currentTimeMillis() - startedAt) / 1000).toInt(),
        )
        val dao = HalteDatabase.get(applicationContext).dao()
        recordScope.launch { dao.insertAttempt(attempt) }
    }

    companion object {
        private const val EXTRA_PKG = "pkg"
        private const val EXTRA_SINCE = "since"

        /** App this screen is currently shown for, if any. */
        @Volatile var resumedFor: String? = null
            private set
        @Volatile var lastResumedAt = 0L
            private set
        private var lastIdea: String? = null

        /** [interruptedSince]: when the user opened the app, if this interrupts them while they use it. */
        fun intent(context: Context, pkg: String, interruptedSince: Long? = null): Intent =
            Intent(context, FrictionActivity::class.java)
                .putExtra(EXTRA_PKG, pkg)
                .putExtra(EXTRA_SINCE, interruptedSince ?: 0L)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

private enum class Step { TIMER, QUESTION, CONFIRM }

@Composable
private fun FrictionFlow(
    label: String,
    icon: androidx.compose.ui.graphics.ImageBitmap?,
    data: FrictionData,
    onAnswer: (String) -> Unit,
    onOpen: () -> Unit,
    onAbandon: () -> Unit,
) {
    val rule = data.rule
    val steps = remember(rule) {
        buildList {
            if (rule.timerSeconds > 0) add(Step.TIMER)
            if (rule.hasQuestion) add(Step.QUESTION)
            if (rule.confirmBeforeOpen) add(Step.CONFIRM)
        }
    }
    if (steps.isEmpty()) {
        LaunchedEffect(Unit) { onOpen() }
        return
    }
    var index by remember { mutableIntStateOf(0) }
    val next: () -> Unit = { if (index + 1 < steps.size) index += 1 else onOpen() }
    val p = Halte.palette

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        HeaderRow(label, icon, data.attemptToday)

        AnimatedContent(
            targetState = steps[index],
            transitionSpec = {
                (fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 8 }) togetherWith fadeOut(tween(160))
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "step",
        ) { step ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when (step) {
                    Step.TIMER -> TimerStep(
                        rule.timerSeconds, "Respire.", "$label peut attendre quelques secondes.", onDone = next,
                    )
                    Step.QUESTION -> QuestionStep(rule.question, rule.options) { onAnswer(it); next() }
                    Step.CONFIRM -> ConfirmStep(label, data, onOpen = next, onAbandon = onAbandon)
                }
            }
        }

        if (steps[index] != Step.CONFIRM) {
            PillButton(
                "Laisse tomber",
                onClick = onAbandon,
                kind = PillKind.Cream,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** What shows for the instant the rule is being read: the app, never a blank screen. */
@Composable
private fun FrictionHeader(label: String, icon: androidx.compose.ui.graphics.ImageBitmap?, attemptToday: Int?) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
        HeaderRow(label, icon, attemptToday)
    }
}

@Composable
private fun HeaderRow(label: String, icon: androidx.compose.ui.graphics.ImageBitmap?, attemptToday: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(icon, size = 56.dp)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(label, style = Halte.type.title, color = Halte.palette.ink)
            if (attemptToday != null) {
                Spacer(Modifier.height(4.dp))
                Chip("${ordinal(attemptToday)} tentative aujourd'hui", onPage = true)
            }
        }
    }
}

@Composable
private fun TimerStep(seconds: Int, title: String, subtitle: String, onDone: () -> Unit) {
    val p = Halte.palette
    val progress = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        progress.animateTo(0f, tween(seconds * 1000, easing = LinearEasing))
        onDone()
    }
    val left = ceil(progress.value * seconds).toInt()

    Box(Modifier.size(272.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(p.ink.copy(alpha = 0.1f), 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            drawArc(
                p.primary, -90f, 360f * progress.value, false, topLeft, arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(
            Modifier.size(220.dp).clip(CircleShape).background(p.card),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("$left", style = Halte.type.display, color = p.ink)
            Text(if (left > 1) "secondes" else "seconde", style = Halte.type.body, color = p.inkMuted)
        }
    }
    Spacer(Modifier.height(36.dp))
    Text(title, style = Halte.type.headline, color = p.ink, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text(
        subtitle,
        style = Halte.type.body,
        color = p.pageMuted,
        textAlign = TextAlign.Center,
    )
}

/** Shown while the user is in the app: something else to do, a wait, then the choice to stop or go on. */
@Composable
private fun InterruptionFlow(
    label: String,
    icon: androidx.compose.ui.graphics.ImageBitmap?,
    idea: String?,
    minutes: Int,
    timerSeconds: Int,
    nextMinutes: Int,
    onStop: () -> Unit,
    onContinue: () -> Unit,
) {
    val p = Halte.palette
    var waiting by remember { mutableStateOf(timerSeconds > 0) }
    val title = idea ?: "Respire."
    val subtitle = "Ça fait $minutes min que tu es sur $label." + if (idea != null) " Et si tu faisais ça plutôt ?" else ""

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
        HeaderRow(label, icon, attemptToday = null)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (waiting) {
                TimerStep(timerSeconds, title, subtitle, onDone = { waiting = false })
            } else {
                Column(
                    Modifier.size(220.dp).clip(CircleShape).background(p.card),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("$minutes", style = Halte.type.display, color = p.ink)
                    Text(if (minutes > 1) "minutes" else "minute", style = Halte.type.body, color = p.inkMuted)
                }
                Spacer(Modifier.height(36.dp))
                Text(title, style = Halte.type.headline, color = p.ink, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(subtitle, style = Halte.type.body, color = p.pageMuted, textAlign = TextAlign.Center)
            }
        }
        PillButton("J'arrête là", onClick = onStop, kind = PillKind.Cream, modifier = Modifier.fillMaxWidth())
        if (!waiting) {
            Spacer(Modifier.height(8.dp))
            PillButton(
                if (nextMinutes > 0) "Encore $nextMinutes min" else "Continuer",
                onClick = onContinue,
                kind = PillKind.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun QuestionStep(question: String, options: List<String>, onAnswered: (String) -> Unit) {
    val p = Halte.palette
    HalteCard {
        Text(question, style = Halte.type.headline, color = p.ink)
        Spacer(Modifier.height(20.dp))
        if (options.isNotEmpty()) {
            options.forEach { option ->
                PillButton(
                    option,
                    onClick = { onAnswered(option) },
                    kind = PillKind.Primary,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
            }
        } else {
            var text by remember { mutableStateOf("") }
            LabeledField(
                label = "Ta réponse",
                value = text,
                onValueChange = { text = it },
                placeholder = "Sois honnête avec toi",
                singleLine = false,
            )
            Spacer(Modifier.height(16.dp))
            PillButton(
                "Continuer",
                onClick = { onAnswered(text.trim()) },
                enabled = text.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ConfirmStep(label: String, data: FrictionData, onOpen: () -> Unit, onAbandon: () -> Unit) {
    val p = Halte.palette
    Box(
        Modifier.size(200.dp).clip(CircleShape).background(p.card),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${data.attemptToday}", style = Halte.type.display, color = p.ink)
            Text(
                if (data.attemptToday > 1) "tentatives" else "tentative",
                style = Halte.type.body,
                color = p.inkMuted,
            )
        }
    }
    Spacer(Modifier.height(32.dp))
    Text(
        "Es-tu sûr de vouloir ouvrir $label ?",
        style = Halte.type.headline,
        color = p.ink,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(10.dp))
    val detail = buildString {
        append("C'est la ${ordinal(data.attemptToday)} fois que tu essaies aujourd'hui.")
        if (data.usageTodayMs != null && data.usageTodayMs >= 60_000) {
            append(" Tu y as déjà passé ${formatDuration(data.usageTodayMs)}.")
        }
    }
    Text(detail, style = Halte.type.body, color = p.pageMuted, textAlign = TextAlign.Center)
    Spacer(Modifier.height(36.dp))
    // The prominent choice is the healthy one.
    PillButton("Non, je laisse tomber", onClick = onAbandon, kind = PillKind.Cream, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    PillButton("Ouvrir quand même", onClick = onOpen, kind = PillKind.Ghost, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Celebrate(abandonedToday: Int) {
    val p = Halte.palette
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(120.dp).clip(CircleShape).background(p.card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = p.primary, modifier = Modifier.size(56.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text("Bien joué.", style = Halte.type.headline, color = p.ink)
        Spacer(Modifier.height(8.dp))
        Text(
            if (abandonedToday > 1) "Tu as renoncé $abandonedToday fois aujourd'hui."
            else "Premier renoncement de la journée.",
            style = Halte.type.body,
            color = p.pageMuted,
            textAlign = TextAlign.Center,
        )
    }
}
