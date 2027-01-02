package app.halte.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.halte.data.DayUsage
import app.halte.data.Gratitude
import app.halte.data.OpenAttempt
import app.halte.data.formatDuration
import app.halte.ui.components.AppIcon
import app.halte.ui.components.HalteCard
import app.halte.ui.components.IconTile
import app.halte.ui.components.PillButton
import app.halte.ui.components.Segmented
import app.halte.ui.stats.AppTotal
import app.halte.ui.stats.Bar
import app.halte.ui.stats.BarChart
import app.halte.ui.stats.LegendGoal
import app.halte.ui.stats.LegendLevel
import app.halte.ui.stats.LegendMissing
import app.halte.ui.stats.LegendSwatch
import app.halte.ui.stats.LocalAttempt
import app.halte.ui.stats.MonthCalendar
import app.halte.ui.stats.Period
import app.halte.ui.stats.RiskWindow
import app.halte.ui.stats.Span
import app.halte.ui.stats.TimeTotal
import app.halte.ui.stats.UsageDays
import app.halte.ui.stats.WEEK_LETTERS
import app.halte.ui.stats.averageAttempts
import app.halte.ui.stats.averageTime
import app.halte.ui.stats.avoidedPercent
import app.halte.ui.stats.capital
import app.halte.ui.stats.countStep
import app.halte.ui.stats.dailyAttempts
import app.halte.ui.stats.dailyTime
import app.halte.ui.stats.dayName
import app.halte.ui.stats.formatCount
import app.halte.ui.stats.hourlyAttempts
import app.halte.ui.stats.localise
import app.halte.ui.stats.monthName
import app.halte.ui.stats.monthlyAttempts
import app.halte.ui.stats.monthlyTime
import app.halte.ui.stats.opened
import app.halte.ui.stats.periodOf
import app.halte.ui.stats.periodTitle
import app.halte.ui.stats.plural
import app.halte.ui.stats.rankApps
import app.halte.ui.stats.rateChange
import app.halte.ui.stats.rateSentence
import app.halte.ui.stats.riskWindow
import app.halte.ui.stats.timeSentence
import app.halte.ui.stats.timeStep
import app.halte.ui.stats.timeTotal
import app.halte.ui.stats.topAnswers
import app.halte.ui.stats.windowText
import app.halte.ui.stats.within
import app.halte.ui.theme.Halte
import app.halte.ui.theme.HalteShapes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Everything shown for one period, computed once per change of data or period. */
private class Report(
    val period: Period,
    val today: LocalDate,
    /** True: the headline is time. False: openings avoided (no usage access, or no guarded app). */
    val byTime: Boolean,
    val attempts: List<LocalAttempt>,
    val time: TimeTotal,
    val comparison: String?,
    val average: Bar?,
    val bars: List<Bar>,
    val apps: List<AppTotal>,
    val risk: RiskWindow?,
    val answers: List<Pair<String, Int>>,
) {
    val avoided = attempts.count { it.avoided }
    val running = today.toEpochDay() in period.days
    /** A day is always drawn by openings: time is only stored per day. */
    val timeChart = byTime && period.span != Span.DAY
}

private fun report(
    all: List<LocalAttempt>,
    usage: UsageDays,
    guarded: Set<String>,
    byTime: Boolean,
    period: Period,
    today: LocalDate,
    minuteNow: Int,
): Report {
    val firstAttempt = all.minOfOrNull { it.day }
    val attempts = all.within(period)
    val time = timeTotal(usage, period, today)
    return Report(
        period = period,
        today = today,
        byTime = byTime,
        attempts = attempts,
        time = time,
        comparison = if (byTime) timeSentence(usage, period, today)
        else rateChange(all, firstAttempt, period, today, minuteNow)?.let { rateSentence(it, period, today) },
        average = if (byTime) averageTime(usage, period, today) else averageAttempts(all, firstAttempt, period, today),
        bars = when (period.span) {
            Span.DAY -> hourlyAttempts(attempts)
            Span.WEEK, Span.MONTH ->
                if (byTime) dailyTime(usage, period, today) else dailyAttempts(attempts, firstAttempt, period, today)
            Span.YEAR ->
                if (byTime) monthlyTime(usage, period, today) else monthlyAttempts(all, firstAttempt, period, today)
        },
        apps = rankApps(attempts, if (byTime && time.knownDays > 0) usage.perApp(period) else null, guarded),
        risk = riskWindow(attempts, period.span),
        answers = topAnswers(attempts),
    )
}

@Composable
fun StatsScreen(
    apps: List<InstalledApp>,
    attempts: List<OpenAttempt>,
    usage: List<DayUsage>,
    usageOn: Boolean,
    goalMinutes: Int,
    guarded: Set<String>,
    journal: List<Gratitude>,
    /** At least one app uses the gratitude challenge. */
    gratitudeOn: Boolean,
    onJournal: () -> Unit,
    onEnableUsage: () -> Unit,
    onEdit: (String) -> Unit,
) {
    val p = Halte.palette
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { now = System.currentTimeMillis() }
    LaunchedEffect(attempts) { now = System.currentTimeMillis() }

    var span by rememberSaveable { mutableStateOf(Span.WEEK) }
    // Null follows today, so the screen is still right when it is reopened after midnight.
    var anchor by rememberSaveable { mutableStateOf<Long?>(null) }

    val zone = ZoneId.systemDefault()
    val clock = remember(now, zone) { Instant.ofEpochMilli(now).atZone(zone) }
    val today = clock.toLocalDate()
    val period = periodOf(span, anchor?.let(LocalDate::ofEpochDay) ?: today)
    val byTime = usageOn && guarded.isNotEmpty()

    val all = remember(attempts, zone) { localise(attempts, zone) }
    val usageDays = remember(usage, guarded) { UsageDays(usage, guarded) }
    val oldest = remember(all, usageDays, byTime) {
        listOfNotNull(all.minOfOrNull { it.day }, usageDays.firstDay.takeIf { byTime }).minOrNull()
    }
    val r = remember(all, usageDays, byTime, period, clock) {
        report(all, usageDays, guarded, byTime, period, today, clock.hour * 60 + clock.minute)
    }
    val byPkg = remember(apps) { apps.associateBy { it.packageName } }

    Column(
        Modifier.fillMaxSize().background(p.page).statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Tes stats", style = Halte.type.headline, color = p.ink, modifier = Modifier.semantics { heading() })
        SpanPicker(span) { span = it }
        PeriodBar(
            title = periodTitle(period, today),
            canGoBack = oldest != null && oldest < period.firstDay,
            canGoForward = period.lastDay < today.toEpochDay(),
            onBack = { anchor = period.previous().lastDay },
            onForward = { anchor = period.next().lastDay.takeIf { it < today.toEpochDay() } },
        )

        if (oldest == null) {
            EmptyCard(hasApps = guarded.isNotEmpty())
            if (!usageOn) UsageAccessCard(onEnableUsage)
            if (gratitudeOn || journal.isNotEmpty()) JournalCard(journal, onJournal)
            return@Column
        }

        HeroCard(r)
        if (!usageOn) UsageAccessCard(onEnableUsage)
        ChartCard(r, goalMinutes)
        if (gratitudeOn || journal.isNotEmpty()) JournalCard(journal, onJournal)
        if (r.byTime && r.attempts.isNotEmpty()) AvoidedCard(r)
        if (r.apps.isNotEmpty()) RankingCard(r, byPkg, guarded, onEdit)
        r.risk?.let { RiskCard(it, labelOf(it.topPackage, byPkg)) { onEdit(it.topPackage) } }
        if (r.answers.isNotEmpty()) AnswersCard(r.answers)
    }
}

/** The way to everything the user wrote, whatever the period shown. */
@Composable
private fun JournalCard(journal: List<Gratitude>, onOpen: () -> Unit) {
    val p = Halte.palette
    HalteCard(Modifier.clip(HalteShapes.card).clickable(role = Role.Button, onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Favorite, container = p.accent, tint = p.onAccent)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Tes bonnes choses", style = Halte.type.title, color = p.ink)
                Text(
                    when (journal.size) {
                        0 -> "Tes réponses au défi Gratitude s'afficheront ici."
                        1 -> "1 note"
                        else -> "${journal.size} notes"
                    },
                    style = Halte.type.bodySmall,
                    color = p.inkMuted,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = p.ink)
        }
        journal.firstOrNull()?.let {
            Spacer(Modifier.height(12.dp))
            Text("« ${it.text} »", style = Halte.type.body, color = p.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Two rows when the text is large: four labels would be cut. */
@Composable
private fun SpanPicker(span: Span, onSelect: (Span) -> Unit) {
    val options = listOf(Span.DAY to "Jour", Span.WEEK to "Semaine", Span.MONTH to "Mois", Span.YEAR to "Année")
    if (LocalDensity.current.fontScale <= 1.2f) {
        Segmented(options, span, onSelect)
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.chunked(2).forEach { Segmented(it, span, onSelect) }
        }
    }
}

@Composable
private fun PeriodBar(title: String, canGoBack: Boolean, canGoForward: Boolean, onBack: () -> Unit, onForward: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ArrowButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Période précédente", canGoBack, onBack)
        Text(
            title,
            style = Halte.type.title,
            color = Halte.palette.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        ArrowButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Période suivante", canGoForward, onForward)
    }
}

@Composable
private fun ArrowButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    val p = Halte.palette
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = HalteShapes.pill,
        color = if (enabled) p.card else p.page,
        contentColor = if (enabled) p.ink else p.ink.copy(alpha = 0.38f),
        modifier = Modifier.size(52.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, description, Modifier.size(28.dp)) }
    }
}

@Composable
private fun HeroCard(r: Report) {
    val p = Halte.palette
    // A 64 sp number doubled by the system setting no longer fits a small phone.
    val big = if (LocalDensity.current.fontScale > 1.3f) Halte.type.headline else Halte.type.display
    val total = r.attempts.size
    val known = r.time.knownDays
    val missing = r.time.elapsedDays - known
    HalteCard(color = p.sun) {
        if (r.byTime && known == 0) {
            Text("Pas de données", style = Halte.type.headline, color = p.onSun)
            Spacer(Modifier.height(4.dp))
            Text(
                if (r.running) "Aucun temps d'écran enregistré pour l'instant." else "Halte n'a pas enregistré de temps d'écran sur cette période.",
                style = Halte.type.body,
                color = p.onSun,
            )
            return@HalteCard
        }
        if (r.byTime) {
            Text(formatDuration(r.time.ms), style = big, color = p.onSun)
            Text("dans tes apps surveillées", style = Halte.type.title, color = p.onSun)
        } else {
            Text("${r.avoided}", style = big, color = p.onSun)
            Text(
                "${if (r.avoided > 1) "ouvertures évitées" else "ouverture évitée"} sur ${plural(total, "tentative", "tentatives")}" +
                    (avoidedPercent(r.attempts)?.let { ", soit $it %" } ?: ""),
                style = Halte.type.title,
                color = p.onSun,
            )
        }
        r.comparison?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = Halte.type.body, color = p.onSun)
        }
        if (r.byTime && missing > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Pas de données pour $missing jour${if (missing > 1) "s" else ""} sur ${r.time.elapsedDays}.",
                style = Halte.type.bodySmall,
                color = p.onSun,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChartCard(r: Report, goalMinutes: Int) {
    val p = Halte.palette
    val span = r.period.span
    val nothing = if (span == Span.DAY) r.attempts.isEmpty() else r.bars.none { it.state == Bar.State.KNOWN }
    // The headline already says there is no time for this period.
    if (nothing && r.timeChart) return

    HalteCard {
        Text(
            when (span) {
                Span.DAY -> "Tes ouvertures, heure par heure"
                Span.WEEK, Span.MONTH -> if (r.timeChart) "Ton temps, jour par jour" else "Tes ouvertures, jour par jour"
                Span.YEAR -> if (r.timeChart) "Ton temps, mois par mois" else "Tes ouvertures, mois par mois"
            },
            style = Halte.type.title,
            modifier = Modifier.semantics { heading() },
        )
        if (nothing) {
            Spacer(Modifier.height(4.dp))
            Text(
                if (span == Span.DAY) "Aucune ouverture interceptée ce jour-là." else "Pas de données sur cette période.",
                style = Halte.type.body,
                color = p.inkMuted,
            )
            return@HalteCard
        }
        if (span != Span.DAY) r.average?.let {
            Text(
                (if (r.timeChart) formatDuration(it.value.toLong()) else attemptsText(it.value)) + " par jour en moyenne" +
                    if (span == Span.YEAR) ". Chaque barre est une moyenne par jour." else "",
                style = Halte.type.bodySmall,
                color = p.inkMuted,
            )
        }
        Spacer(Modifier.height(16.dp))

        var selected by remember(r.period, r.timeChart) { mutableStateOf<Int?>(null) }
        val goalMs = if (r.timeChart && span == Span.WEEK && goalMinutes > 0) goalMinutes * 60_000.0 else null
        val max = maxOf(r.bars.maxOf { it.value }, goalMs ?: 0.0)
        val parts = if (span == Span.MONTH) 4 else 2
        val step = if (r.timeChart) timeStep(max, parts) else countStep(max, parts)
        val scale: (Double) -> String = { if (r.timeChart) formatDuration(it.toLong()) else formatCount(it) }

        if (span == Span.MONTH) {
            MonthCalendar(
                days = r.bars,
                blanks = r.period.start.dayOfWeek.value - 1,
                step = step,
                selected = selected,
                onSelect = { selected = it },
                describe = { describe(r, it) },
            )
        } else {
            val description = remember(r, goalMs) {
                buildList {
                    // An empty hour says nothing, and 24 of them would bury the rest.
                    r.bars.forEachIndexed { i, bar ->
                        if (bar.state != Bar.State.FUTURE && (span != Span.DAY || bar.value > 0)) add(describe(r, i))
                    }
                    if (goalMs != null) add(goalText(goalMs))
                }.joinToString(". ", prefix = "Graphique. ")
            }
            BarChart(
                bars = r.bars,
                step = step,
                tick = scale,
                axis = when (span) {
                    Span.DAY -> listOf("0 h", "6 h", "12 h", "18 h")
                    Span.WEEK -> WEEK_LETTERS
                    else -> YEAR_LETTERS
                },
                selected = selected,
                onSelect = { selected = it },
                description = description,
                stacked = !r.timeChart,
                goal = goalMs,
            )
        }

        Spacer(Modifier.height(12.dp))
        Text(
            selected?.let { describe(r, it) }
                ?: if (span == Span.MONTH) "Touche un jour pour voir sa valeur." else "Touche une barre pour voir sa valeur.",
            style = Halte.type.label,
            color = if (selected == null) p.inkMuted else p.ink,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (span == Span.MONTH) {
                val unit = if (r.timeChart) "" else " tentatives"
                LegendLevel(1, "jusqu'à ${scale(step)}".let { if (r.timeChart) it else it + if (step > 1) " tentatives" else " tentative" })
                LegendLevel(2, "jusqu'à ${scale(step * 2)}$unit")
                LegendLevel(3, "jusqu'à ${scale(step * 3)}$unit")
                LegendLevel(4, "au-delà")
            } else if (!r.timeChart) {
                LegendSwatch(p.primary, "évitées")
                LegendSwatch(p.opened, "ouvertes")
            }
            if (goalMs != null) LegendGoal(goalText(goalMs))
            if (r.bars.any { it.state == Bar.State.MISSING }) LegendMissing()
        }
    }
}

private val YEAR_LETTERS = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

/** "actuel" because past weeks are drawn against today's goal too. */
private fun goalText(goalMs: Double) = "objectif actuel : ${formatDuration(goalMs.toLong())}"

private fun attemptsText(value: Double) = "${formatCount(value)} ${if (value >= 2) "tentatives" else "tentative"}"

/** The value of one bar or day, as a sentence. */
private fun describe(r: Report, index: Int): String {
    val bar = r.bars[index]
    val span = r.period.span
    val date = if (span == Span.YEAR) r.period.start.plusMonths(index.toLong()) else r.period.start.plusDays(index.toLong())
    val name = when (span) {
        Span.DAY -> windowText(index, 1)
        Span.WEEK, Span.MONTH -> capital(dayName(date, r.today))
        Span.YEAR -> capital(monthName(date))
    }
    val value = when {
        bar.state == Bar.State.MISSING -> "pas de données"
        bar.state == Bar.State.FUTURE -> "à venir"
        r.timeChart -> formatDuration(bar.value.toLong())
        bar.value == 0.0 -> "aucune tentative"
        else -> attemptsText(bar.value) + ", dont ${formatCount(bar.part)} ${if (bar.part >= 2) "évitées" else "évitée"}"
    }
    val suffix = when {
        bar.state != Bar.State.KNOWN -> ""
        span == Span.YEAR -> " par jour en moyenne, sur ${plural(bar.days, "jour", "jours")}"
        span != Span.DAY && date == r.today -> " pour l'instant"
        else -> ""
    }
    return "$name : $value$suffix"
}

@Composable
private fun AvoidedCard(r: Report) {
    val p = Halte.palette
    HalteCard(color = p.good) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Check, container = p.onGood, tint = p.good)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${plural(r.avoided, "ouverture évitée", "ouvertures évitées")} sur ${r.attempts.size}",
                    style = Halte.type.title,
                    color = p.onGood,
                )
                avoidedPercent(r.attempts)?.let {
                    Text("Tu as fait demi-tour dans $it % des cas.", style = Halte.type.bodySmall, color = p.onGood)
                }
            }
        }
    }
}

@Composable
private fun RankingCard(r: Report, byPkg: Map<String, InstalledApp>, guarded: Set<String>, onEdit: (String) -> Unit) {
    val p = Halte.palette
    var showAll by rememberSaveable { mutableStateOf(false) }
    val withTime = r.apps.any { it.ms != null }
    val weight: (AppTotal) -> Float = { if (withTime) (it.ms ?: 0L).toFloat() else it.attempts.toFloat() }
    val max = r.apps.maxOf { weight(it) }.coerceAtLeast(1f)
    HalteCard {
        Text("Par app", style = Halte.type.title, modifier = Modifier.semantics { heading() })
        Text(
            if (withTime) "De la plus longue à la plus courte. Touche une app pour la régler."
            else "De la plus demandée à la moins demandée. Touche une app pour la régler.",
            style = Halte.type.bodySmall,
            color = p.inkMuted,
        )
        Spacer(Modifier.height(6.dp))
        val shown = if (showAll) r.apps else r.apps.take(SHORT_LIST)
        shown.forEachIndexed { i, app ->
            if (i > 0) HorizontalDivider(color = p.cardMuted)
            Row(
                Modifier.fillMaxWidth().clip(HalteShapes.tile)
                    .clickable(onClickLabel = "Régler", role = Role.Button) { onEdit(app.packageName) }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(byPkg[app.packageName]?.icon, size = 44.dp, disc = p.cardMuted)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(labelOf(app.packageName, byPkg), style = Halte.type.title)
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(HalteShapes.pill).background(p.cardMuted)) {
                        Box(
                            Modifier.fillMaxWidth((weight(app) / max).coerceIn(0f, 1f)).height(8.dp)
                                .clip(HalteShapes.pill).background(p.primary)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        listOfNotNull(
                            app.ms?.let(::formatDuration),
                            plural(app.attempts, "tentative", "tentatives"),
                            if (app.avoided > 0) plural(app.avoided, "évitée", "évitées") else null,
                            if (app.packageName !in guarded) "plus surveillée" else null,
                        ).joinToString(", "),
                        style = Halte.type.bodySmall,
                        color = p.inkMuted,
                    )
                }
            }
        }
        if (r.apps.size > SHORT_LIST) {
            Text(
                if (showAll) "Voir moins" else "Voir les ${r.apps.size} apps",
                style = Halte.type.label,
                color = p.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(HalteShapes.pill)
                    .clickable(role = Role.Button) { showAll = !showAll }
                    .padding(vertical = 14.dp),
            )
        }
    }
}

private const val SHORT_LIST = 5

@Composable
private fun labelOf(pkg: String, byPkg: Map<String, InstalledApp>): String {
    val context = LocalContext.current
    return byPkg[pkg]?.label ?: remember(pkg) { appLabel(context, pkg) }
}

@Composable
private fun RiskCard(risk: RiskWindow, label: String, onEdit: () -> Unit) {
    val p = Halte.palette
    HalteCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val night = risk.startHour >= 21 || risk.startHour < 6
            IconTile(if (night) Icons.Rounded.Bedtime else Icons.Rounded.Schedule, container = p.accent, tint = p.onAccent)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Ton heure à risque", style = Halte.type.bodySmall, color = p.inkMuted)
                Text(windowText(risk.startHour, 2), style = Halte.type.title)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "C'est là que tu ouvres le plus : ${plural(risk.count, "tentative", "tentatives")}, dont ${risk.topCount} sur $label. " +
                "Une pause plus longue sur cette app peut aider.",
            style = Halte.type.body,
            color = p.inkMuted,
        )
        Spacer(Modifier.height(14.dp))
        PillButton("Régler l'app", onEdit, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun AnswersCard(answers: List<Pair<String, Int>>) {
    val p = Halte.palette
    HalteCard {
        Text("Pourquoi tu y allais", style = Halte.type.title, modifier = Modifier.semantics { heading() })
        Text("Tes réponses, les plus fréquentes d'abord.", style = Halte.type.bodySmall, color = p.inkMuted)
        Spacer(Modifier.height(8.dp))
        // Rows rather than chips: a free-text answer can be long and must not be cut.
        answers.forEach { (answer, count) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) { }) {
                Text(answer, style = Halte.type.body, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(14.dp))
                Text("$count fois", style = Halte.type.label, color = p.inkMuted)
            }
        }
    }
}

@Composable
private fun UsageAccessCard(onEnableUsage: () -> Unit) {
    val p = Halte.palette
    HalteCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Schedule, container = p.primary, tint = p.onPrimary)
            Spacer(Modifier.width(14.dp))
            Text("Vois aussi ton temps d'écran", style = Halte.type.title, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Autorise l'accès aux données d'utilisation pour voir le temps passé dans chaque app. Tout reste sur ton téléphone.",
            style = Halte.type.body,
            color = p.inkMuted,
        )
        Spacer(Modifier.height(14.dp))
        PillButton("Autoriser", onEnableUsage, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun EmptyCard(hasApps: Boolean) {
    val p = Halte.palette
    HalteCard(color = p.sun) {
        IconTile(Icons.Rounded.Insights, container = p.onSun, tint = p.sun)
        Spacer(Modifier.height(14.dp))
        Text("Rien à montrer pour l'instant", style = Halte.type.headline, color = p.onSun)
        Spacer(Modifier.height(6.dp))
        Text(
            if (hasApps) "Tes stats arriveront dès qu'une de tes apps surveillées sera mise en pause."
            else "Choisis une app à surveiller dans l'onglet Apps. Tes stats arriveront à la première pause.",
            style = Halte.type.body,
            color = p.onSun,
        )
    }
}
