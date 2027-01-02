package app.halte.friction

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.halte.R
import app.halte.data.AppRule
import app.halte.data.Challenge
import app.halte.ui.components.HalteCard
import app.halte.ui.components.LabeledField
import app.halte.ui.components.PillKind
import app.halte.ui.components.motionAllowed
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteShapes
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The wait that stands in for a challenge the user cannot do is never shorter than this. */
private const val INSTEAD_SECONDS = 15

/** One of the challenges the user picked that works on this phone, or null when there is nothing to do. */
internal fun pickChallenge(rule: AppRule, context: Context): Challenge? {
    val picked = rule.challengeList
    val possible = picked.filter {
        when (it) {
            Challenge.BREATH -> rule.timerSeconds > 0
            Challenge.SHAKE -> accelerometer(context) != null
            Challenge.MEMORY, Challenge.GRATITUDE -> true
        }
    }
    // Shaking was the only one left and the phone cannot feel it: wait instead.
    return possible.randomOrNull() ?: Challenge.BREATH.takeIf { Challenge.SHAKE in picked }
}

/** [waitInstead]: the user said they cannot do [challenge]. */
@Composable
internal fun ChallengeStep(
    challenge: Challenge,
    label: String,
    timerSeconds: Int,
    waitInstead: Boolean,
    onWaitInstead: () -> Unit,
    instead: List<InsteadApp>,
    onInstead: (String) -> Unit,
    onGratitude: (String) -> Unit,
    onDone: () -> Unit,
) {
    PauseColumn {
        when (if (waitInstead) Challenge.BREATH else challenge) {
            Challenge.BREATH -> BreathChallenge(
                label = label,
                seconds = if (waitInstead || timerSeconds <= 0) timerSeconds.coerceAtLeast(INSTEAD_SECONDS) else timerSeconds,
                onDone = onDone,
            )
            Challenge.SHAKE -> ShakeChallenge(onDone)
            Challenge.MEMORY -> MemoryChallenge(onDone)
            Challenge.GRATITUDE -> GratitudeChallenge { onGratitude(it); onDone() }
        }
        if (!waitInstead && challenge != Challenge.BREATH) {
            Spacer(Modifier.height(8.dp))
            PauseButton("Je ne peux pas, attendre à la place", onClick = onWaitInstead, kind = PillKind.Ghost)
        }
        InsteadRow(instead, onInstead)
    }
}

/** Whole breaths only, about ten seconds each, so the wait always ends on a full exhale. */
@Stable
private class BreathClock(seconds: Int) {
    val totalMs = seconds * 1000L
    private val breathMs = totalMs.toFloat() / (seconds / 10f).roundToInt().coerceAtLeast(1)
    private val inhaleMs = breathMs * 0.4f

    var elapsedMs by mutableLongStateOf(0L)

    private val positionMs: Float get() = elapsedMs.coerceAtMost(totalMs - 1).toFloat() % breathMs
    val inhaling: Boolean by derivedStateOf { positionMs < inhaleMs }
    val secondsLeft: Int by derivedStateOf { ceil((totalMs - elapsedMs) / 1000.0).toInt().coerceAtLeast(1) }

    /** 0 = lungs empty, 1 = full. */
    fun level(): Float {
        val at = positionMs
        return if (at < inhaleMs) ease(at / inhaleMs) else 1f - ease((at - inhaleMs) / (breathMs - inhaleMs))
    }

    private fun ease(x: Float) = ((1 - cos(x * PI)) / 2).toFloat()
}

/** Time left to answer after a wait, before the screen may turn off. */
private const val ANSWER_MS = 30_000L

/** The arch breathing for [seconds], with the pace in words below it. */
@Composable
internal fun BreathArch(seconds: Int, onDone: () -> Unit) {
    val p = Halte.palette
    val clock = remember(seconds) { BreathClock(seconds) }
    val motion = motionAllowed()
    val done by rememberUpdatedState(onDone)
    // Nobody touches the screen while breathing: if it went to sleep, the wait would start all over.
    // It stays on a little longer: the last touch is long ago, so Android would turn it off before the user can answer.
    val view = LocalView.current
    DisposableEffect(view) {
        view.removeCallbacks(view.getTag(R.id.let_sleep) as? Runnable)
        view.keepScreenOn = true
        onDispose {
            val letSleep = Runnable { view.keepScreenOn = false }
            view.setTag(R.id.let_sleep, letSleep)
            view.postDelayed(letSleep, ANSWER_MS)
        }
    }
    LaunchedEffect(clock) {
        // Real time, not an animation: with animations off in the system (or by a battery saver) those end at once.
        val start = SystemClock.elapsedRealtime()
        while (clock.elapsedMs < clock.totalMs) {
            if (motion) withFrameMillis { } else delay(200)
            clock.elapsedMs = SystemClock.elapsedRealtime() - start
        }
        done()
    }
    val left = clock.secondsLeft
    Arch(level = { if (motion) clock.level() else 1f }) { ArchNumber("$left") }
    Spacer(Modifier.height(16.dp))
    Text(
        if (clock.inhaling) "Inspire" else "Expire",
        style = Halte.type.title,
        color = p.ink,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    Detail(if (left > 1) "Encore $left secondes" else "Encore $left seconde")
}

@Composable
private fun BreathChallenge(label: String, seconds: Int, onDone: () -> Unit) {
    Headline("Respire.")
    Spacer(Modifier.height(4.dp))
    Detail("$label peut attendre un peu.")
    Spacer(Modifier.height(20.dp))
    BreathArch(seconds, onDone)
}

private const val SHAKES = 10
/** How far from plain gravity (m/s²) counts as a shake. Walking stays well below. */
private const val SHAKE_FORCE = 7f
/** One back-and-forth gives several peaks. */
private const val SHAKE_GAP_MS = 250L

private fun accelerometer(context: Context): Sensor? =
    context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

@Composable
private fun ShakeChallenge(onDone: () -> Unit) {
    val context = LocalContext.current
    val done by rememberUpdatedState(onDone)
    var count by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        val manager = context.getSystemService(SensorManager::class.java)
        val listener = object : SensorEventListener {
            private var lastAt = 0L

            override fun onSensorChanged(event: SensorEvent) {
                val (x, y, z) = event.values
                val force = abs(sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH)
                val now = SystemClock.elapsedRealtime()
                if (count >= SHAKES || force < SHAKE_FORCE || now - lastAt < SHAKE_GAP_MS) return
                lastAt = now
                count += 1
                if (count == SHAKES) done()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        accelerometer(context)?.let { manager?.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        onDispose { manager?.unregisterListener(listener) }
    }

    val level by animateFloatAsState(count / SHAKES.toFloat(), label = "shakes")
    val left = SHAKES - count
    Headline("Secoue ton téléphone.")
    Spacer(Modifier.height(4.dp))
    Detail("Tiens-le bien en main.")
    Spacer(Modifier.height(20.dp))
    Arch(level = { level }) { ArchNumber("$left") }
    Spacer(Modifier.height(16.dp))
    Text(
        if (left > 1) "Encore $left secousses" else "Encore $left secousse",
        style = Halte.type.title,
        color = Halte.palette.ink,
        textAlign = TextAlign.Center,
    )
}

private class MemoryTile(val name: String, val icon: ImageVector)

private val MEMORY_TILES = listOf(
    MemoryTile("Étoile", Icons.Rounded.Star),
    MemoryTile("Fleur", Icons.Rounded.LocalFlorist),
    MemoryTile("Goutte", Icons.Rounded.WaterDrop),
    MemoryTile("Lune", Icons.Rounded.Bedtime),
)
private const val MEMORY_LENGTH = 4

/** Never the same tile twice in a row: it would look like a single flash. */
private fun newSequence(): List<Int> {
    val sequence = mutableListOf<Int>()
    repeat(MEMORY_LENGTH) {
        val last = sequence.lastOrNull()
        sequence.add(MEMORY_TILES.indices.filter { it != last }.random())
    }
    return sequence
}

@Composable
private fun MemoryChallenge(onDone: () -> Unit) {
    val p = Halte.palette
    val context = LocalContext.current
    var round by remember { mutableIntStateOf(0) }
    val sequence = remember(round) { newSequence() }
    var watching by remember { mutableStateOf(true) }
    /** Position in the sequence being shown, -1 before it starts. */
    var showing by remember { mutableIntStateOf(-1) }
    var lit by remember { mutableStateOf(false) }
    var entered by remember { mutableIntStateOf(0) }

    LaunchedEffect(round) {
        // Each tile is also read out, which takes longer than a flash.
        val spoken = context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
        delay(if (spoken) 3_000 else 1_400)
        sequence.indices.forEach { i ->
            showing = i
            lit = true
            delay(if (spoken) 1_500 else 750)
            lit = false
            delay(250)
        }
        watching = false
    }

    val onTap: (Int) -> Unit = { tile ->
        if (!watching && entered < sequence.size) {
            if (sequence[entered] == tile) {
                entered += 1
                if (entered == sequence.size) onDone()
            } else {
                entered = 0
                showing = -1
                watching = true
                round += 1
            }
        }
    }

    Headline(if (watching) "Retiens la suite." else "À toi.")
    Spacer(Modifier.height(4.dp))
    Text(
        when {
            !watching -> "Refais-la dans l'ordre : $entered sur ${sequence.size}"
            showing >= 0 -> "${showing + 1}. ${MEMORY_TILES[sequence[showing]].name}"
            round > 0 -> "Pas grave, en voici une autre."
            else -> "Regarde bien l'ordre."
        },
        style = Halte.type.body,
        color = p.pageMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    Spacer(Modifier.height(20.dp))

    val colors = listOf(p.sun to p.onSun, p.accent to p.onAccent, p.good to p.onGood, p.primary to p.onPrimary)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MEMORY_TILES.indices.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { i ->
                    MemoryTileButton(
                        tile = MEMORY_TILES[i],
                        colors = colors[i],
                        lit = watching && lit && showing >= 0 && sequence[showing] == i,
                        enabled = !watching,
                        onClick = { onTap(i) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Coloured when it is the user's turn or when lit, which also gives it a thick outline. */
@Composable
private fun MemoryTileButton(
    tile: MemoryTile,
    colors: Pair<Color, Color>,
    lit: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = Halte.palette
    val (fill, onFill) = if (lit || enabled) colors else p.cardMuted to p.ink
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = HalteShapes.tile,
        color = fill,
        contentColor = onFill,
        border = if (lit) BorderStroke(4.dp, p.ink) else null,
        modifier = modifier.heightIn(min = 104.dp),
    ) {
        Column(
            Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(tile.icon, contentDescription = null, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(4.dp))
            Text(tile.name, style = Halte.type.label, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun GratitudeChallenge(onWritten: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    HalteCard {
        Text("Une bonne chose aujourd'hui\u00A0?", style = Halte.type.headline, color = Halte.palette.ink)
        Spacer(Modifier.height(16.dp))
        LabeledField(
            label = "Même toute petite",
            value = text,
            onValueChange = { text = it },
            placeholder = "Un café au soleil, un message…",
            helper = "Gardé dans Stats, sur ce téléphone seulement.",
            singleLine = false,
        )
        Spacer(Modifier.height(16.dp))
        PauseButton("Continuer", onClick = { onWritten(text.trim()) }, kind = PillKind.Soft, enabled = text.isNotBlank())
    }
}
