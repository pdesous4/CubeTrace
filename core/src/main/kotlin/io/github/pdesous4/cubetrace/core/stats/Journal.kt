package io.github.pdesous4.cubetrace.core.stats

import io.github.pdesous4.cubetrace.core.model.Solve
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A personal best set on a practice day: "ao12" with its value in ms. */
data class DayPb(val label: String, val valueMs: Double)

/** Every solve of one calendar day, in the local time zone. */
data class PracticeDay(
    val date: LocalDate,
    /** Counted times of the day's solves in order (DNF = +Infinity). */
    val values: List<Double>,
    val dnfs: Int,
    /** Mean of the non-DNF solves, null when every solve was a DNF. */
    val mean: Double?,
    val best: Double?,
    /** Sum of the non-DNF times. */
    val totalTimeMs: Double,
    /** The best result of each kind set this day, single first. Only the day's last PB of a kind is kept. */
    val pbs: List<DayPb>,
    /** Comments written on the day's solves. */
    val comments: List<String>,
) {
    val count: Int get() = values.size
}

/** Practice history grouped by day, for the journal. */
data class Journal(
    /** Days with at least one solve, newest first. Undated solves are left out. */
    val days: List<PracticeDay>,
    /** Consecutive days with solves, ending today (or yesterday, when today has none yet). */
    val streak: Int,
    /** The most consecutive days with solves, ever. */
    val longestStreak: Int,
    /** Solve count per day, for the calendar. */
    val countsByDay: Map<LocalDate, Int>,
) {
    /** Days on or after [from]. */
    fun since(from: LocalDate): List<PracticeDay> = days.takeWhile { !it.date.isBefore(from) }
}

/** Averages whose PBs the journal marks. */
private val JOURNAL_PB_LABELS = listOf("ao5", "ao12", "ao50", "ao100")

/**
 * Groups [solves] (chronological, the same list [summary] was computed from) into days in [zone].
 * A solve sets a PB when its single, or an average ending on it, beats every earlier one.
 */
fun buildJournal(solves: List<Solve>, summary: Summary, zone: ZoneId, today: LocalDate): Journal {
    require(solves.size == summary.values.size) { "summary must be computed from the same solves" }

    // Index of each solve that set a PB, per kind.
    val pbAt = HashMap<Int, MutableList<DayPb>>()
    fun scan(label: String, series: List<Double?>) {
        var best = Double.POSITIVE_INFINITY
        series.forEachIndexed { i, v ->
            if (v != null && v.isFinite() && v < best) {
                best = v
                pbAt.getOrPut(i) { mutableListOf() } += DayPb(label, v)
            }
        }
    }
    scan("single", summary.values)
    for (label in JOURNAL_PB_LABELS) summary.average(label)?.let { scan(label, it.series) }

    val byDay = LinkedHashMap<LocalDate, MutableList<Int>>()
    solves.forEachIndexed { i, s ->
        val at = s.solvedAt ?: return@forEachIndexed
        byDay.getOrPut(Instant.ofEpochMilli(at).atZone(zone).toLocalDate()) { mutableListOf() } += i
    }

    val order = listOf("single") + JOURNAL_PB_LABELS
    val days = byDay.entries.sortedByDescending { it.key }.map { (date, indices) ->
        val values = indices.map { summary.values[it] }
        val finite = values.filter { it.isFinite() }
        val pbs = indices.flatMap { pbAt[it].orEmpty() }
            .groupBy { it.label }
            .map { (_, list) -> list.last() }
            .sortedBy { order.indexOf(it.label) }
        PracticeDay(
            date = date,
            values = values,
            dnfs = values.size - finite.size,
            mean = if (finite.isEmpty()) null else meanOf(finite),
            best = finite.minOrNull(),
            totalTimeMs = finite.sum(),
            pbs = pbs,
            comments = indices.map { solves[it].comment }.filter { it.isNotBlank() },
        )
    }

    val counts = days.associate { it.date to it.count }
    var day = if (today in counts) today else today.minusDays(1)
    var streak = 0
    while (day in counts) {
        streak++
        day = day.minusDays(1)
    }
    // days is newest first, so a run goes on while each date is the day before the previous one.
    var longest = 0
    var run = 0
    var prev: LocalDate? = null
    for (d in days) {
        run = if (prev != null && d.date == prev.minusDays(1)) run + 1 else 1
        longest = maxOf(longest, run)
        prev = d.date
    }
    return Journal(days, streak, longest, counts)
}
