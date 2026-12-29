package com.manutd.tracker.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class TransferWindowPhase {
    HIDDEN,       // > 100h before next opening (or past all scheduled windows)
    OPENS_SOON,   // <= 100h before opening
    OPEN,         // open and > 100h before closing
    ENDING_SOON   // final 100h before deadline
}

enum class TransferWindowDemo(val label: String) {
    AUTO("Auto"),
    OPENS_SOON("Opens ≤100h"),
    OPEN("Open"),
    ENDING_SOON("Final 100h"),
    CLOSED("Closed")
}

data class TransferWindowDef(
    val name: String,
    val leagueLabel: String,
    val opensAtUtc: String,
    val closesAtUtc: String,
    val tbc: Boolean = false
) {
    val opensAtMillis: Long get() = MatchStateMachine.parseUtcIso(opensAtUtc) ?: 0L
    val closesAtMillis: Long get() = MatchStateMachine.parseUtcIso(closesAtUtc) ?: 0L
}

data class TransferWindowState(
    val phase: TransferWindowPhase,
    val window: TransferWindowDef,
    val nextWindow: TransferWindowDef?,
    val remainingMillis: Long,
    val progress: Float,
    val isDemo: Boolean = false
) {
    val isOpen: Boolean
        get() = phase == TransferWindowPhase.OPEN || phase == TransferWindowPhase.ENDING_SOON

    val showOnWidget: Boolean
        get() = phase != TransferWindowPhase.HIDDEN
}

object TransferWindowManager {
    const val WINDOW_ALERT_MS = 100L * 60L * 60L * 1000L

    val DEFAULT_WINDOWS = listOf(
        TransferWindowDef(
            name = "Winter 2027",
            leagueLabel = "Premier League",
            opensAtUtc = "2027-01-01T00:00:00Z",  // Fri, 01 Jan 2027 · 5:30 AM IST (00:00 GMT)
            closesAtUtc = "2027-02-01T23:00:00Z", // Tue, 02 Feb 2027 · 4:30 AM IST (23:00 GMT)
            tbc = false
        ),
        TransferWindowDef(
            name = "Summer 2027",
            leagueLabel = "Premier League",
            opensAtUtc = "2027-06-14T23:00:00Z",  // Tue, 15 Jun 2027 · 4:30 AM IST (expected)
            closesAtUtc = "2027-09-01T22:00:00Z", // Thu, 02 Sep 2027 · 3:30 AM IST (expected)
            tbc = true
        )
    )

    fun resolve(
        windows: List<TransferWindowDef>,
        nowMillis: Long,
        demo: TransferWindowDemo = TransferWindowDemo.AUTO
    ): TransferWindowState {
        val list = windows.ifEmpty { DEFAULT_WINDOWS }.sortedBy { it.opensAtMillis }
        val first = list.first()
        val second = list.getOrNull(1)

        if (demo != TransferWindowDemo.AUTO) {
            return when (demo) {
                TransferWindowDemo.OPENS_SOON -> TransferWindowState(
                    phase = TransferWindowPhase.OPENS_SOON,
                    window = first,
                    nextWindow = second,
                    remainingMillis = 65L * 3_600_000L + 8L * 60_000L,
                    progress = 0.35f,
                    isDemo = true
                )
                TransferWindowDemo.OPEN -> TransferWindowState(
                    phase = TransferWindowPhase.OPEN,
                    window = first,
                    nextWindow = second,
                    remainingMillis = 18L * 24L * 3_600_000L,
                    progress = 0.42f,
                    isDemo = true
                )
                TransferWindowDemo.ENDING_SOON -> TransferWindowState(
                    phase = TransferWindowPhase.ENDING_SOON,
                    window = first,
                    nextWindow = second,
                    remainingMillis = 99L * 3_600_000L + 42L * 60_000L,
                    progress = 0.99f,
                    isDemo = true
                )
                TransferWindowDemo.CLOSED -> TransferWindowState(
                    phase = TransferWindowPhase.HIDDEN,
                    window = second ?: first,
                    nextWindow = null,
                    remainingMillis = ((second?.opensAtMillis ?: (first.closesAtMillis + 120L * 24L * 3_600_000L)) - first.closesAtMillis).coerceAtLeast(0L),
                    progress = 0f,
                    isDemo = true
                )
                TransferWindowDemo.AUTO -> error("unreachable")
            }
        }

        for (i in list.indices) {
            val w = list[i]
            val next = list.getOrNull(i + 1)
            val openMs = w.opensAtMillis
            val closeMs = w.closesAtMillis
            if (openMs <= 0L || closeMs <= openMs) continue

            if (nowMillis < openMs) {
                val rem = openMs - nowMillis
                return if (rem <= WINDOW_ALERT_MS) {
                    val prog = (1f - rem.toFloat() / WINDOW_ALERT_MS.toFloat()).coerceIn(0.03f, 1f)
                    TransferWindowState(TransferWindowPhase.OPENS_SOON, w, next, rem, prog)
                } else {
                    TransferWindowState(TransferWindowPhase.HIDDEN, w, next, rem, 0f)
                }
            }

            if (nowMillis < closeMs) {
                val rem = closeMs - nowMillis
                val totalDur = (closeMs - openMs).coerceAtLeast(1L).toFloat()
                return if (rem <= WINDOW_ALERT_MS) {
                    val prog = (rem.toFloat() / WINDOW_ALERT_MS.toFloat()).coerceIn(0.02f, 1f)
                    TransferWindowState(TransferWindowPhase.ENDING_SOON, w, next, rem, prog)
                } else {
                    val prog = ((nowMillis - openMs).toFloat() / totalDur).coerceIn(0.02f, 1f)
                    TransferWindowState(TransferWindowPhase.OPEN, w, next, rem, prog)
                }
            }
        }

        val last = list.last()
        return TransferWindowState(TransferWindowPhase.HIDDEN, last, null, 0L, 0f)
    }

    fun formatIst(millis: Long, tbc: Boolean = false): String {
        if (millis <= 0L) return "TBC"
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy · h:mm a 'IST'", Locale.ENGLISH).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        val base = fmt.format(Date(millis))
        return if (tbc) "$base (Expected)" else base
    }

    fun formatIstShort(millis: Long): String {
        if (millis <= 0L) return "TBC"
        val fmt = SimpleDateFormat("dd MMM · h:mm a 'IST'", Locale.ENGLISH).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        return fmt.format(Date(millis))
    }

    fun formatHoursMinutes(remainingMillis: Long): String {
        val totalMin = ((remainingMillis + 59_999L) / 60_000L).coerceAtLeast(0L)
        val hours = totalMin / 60L
        val mins = totalMin % 60L
        return String.format(Locale.ENGLISH, "%dh %02dm", hours, mins)
    }

    fun formatHoursMinutesSeconds(remainingMillis: Long): String {
        val totalSec = (remainingMillis / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return String.format(Locale.ENGLISH, "%02dh %02dm %02ds", hours, mins, secs)
    }

    fun formatDaysOrHours(remainingMillis: Long): String {
        val totalHours = (remainingMillis / 3_600_000L).coerceAtLeast(0L)
        return if (totalHours >= 100L) {
            "${totalHours / 24L}d ${totalHours % 24L}h"
        } else {
            formatHoursMinutes(remainingMillis)
        }
    }
}
