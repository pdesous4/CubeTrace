package io.github.pdesous4.cubetrace.desktop.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val DateOnly = DateTimeFormatter.ofPattern("MMM d, yyyy")

/** "2026-12-03 17:42" in the local time zone, or "—" when unknown. */
fun formatDateTime(epochMs: Long?): String =
    epochMs?.let { DateTime.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) } ?: "—"

/** "Dec 3, 2026", or "—" when unknown. */
fun formatDate(epochMs: Long?): String =
    epochMs?.let { DateOnly.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) } ?: "—"

/** Total solving time as "3h 12m" or "12m 5s". */
fun formatDuration(ms: Double): String {
    val totalSec = (ms / 1000).toLong()
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m ${s}s"
}

/** Axis label for a time in ms: "15", "12.5", "1:30". */
fun formatAxisTime(ms: Double): String {
    val sec = ms / 1000
    if (sec >= 60) {
        val m = (sec / 60).toInt()
        val s = sec - m * 60
        return "$m:" + trimNumber(s).padStart(2, '0')
    }
    return trimNumber(sec)
}

private fun trimNumber(v: Double): String = "%.2f".format(v).trimEnd('0').trimEnd('.')

/** Percentage like "3.2%". */
fun formatPercent(part: Int, total: Int): String = if (total == 0) "—" else "%.1f%%".format(100.0 * part / total)
