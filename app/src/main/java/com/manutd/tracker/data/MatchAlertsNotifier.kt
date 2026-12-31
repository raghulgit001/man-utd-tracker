package com.manutd.tracker.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.manutd.tracker.MainActivity
import com.manutd.tracker.R
import com.manutd.tracker.widget.BarcelonaWidgetUpdater

object MatchAlertsNotifier {
    private const val CHANNEL_ID = "manutd_match_alerts"
    private const val NOTIF_ID = 2602

    fun maybeNotify(context: Context, prev: LiveMatchOverlay?, next: LiveMatchOverlay) {
        val s = WidgetPrefs.loadWidgetSettings(context)
        if (!s.matchAlertsKickoff && !s.matchAlertsGoals && !s.matchAlertsCards && !s.matchAlertsHalfFull) return
        if (s.spoilerBlur) return

        val (key, title, body) = detectAlert(prev, next, s) ?: return
        if (WidgetPrefs.getLastMatchAlertKey(context) == key) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("man_utd2://match?id=espn-${next.espnEventId}")
            putExtra(BarcelonaWidgetUpdater.EXTRA_MATCH_ID, "espn-${next.espnEventId}")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            4061,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.crest_man_utd)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIF_ID, notif)
        WidgetPrefs.setLastMatchAlertKey(context, key)
    }

    private fun detectAlert(
        prev: LiveMatchOverlay?,
        next: LiveMatchOverlay,
        s: WidgetSettings
    ): Triple<String, String, String>? {
        val matchTitle = "${CrestResolver.compactName(next.home)} ${next.scoreH ?: 0}–${next.scoreA ?: 0} ${CrestResolver.compactName(next.away)}"
        val sameMatch = prev != null && prev.espnEventId == next.espnEventId

        if (s.matchAlertsGoals && sameMatch) {
            val prevGoals = prev!!.events.count { it.type == "goal" }
            val nextGoals = next.events.filter { it.type == "goal" }
            if (nextGoals.size > prevGoals) {
                val g = nextGoals.last()
                val clk = g.clockLabel ?: "${g.min}'"
                return Triple(
                    "${next.espnEventId}-goal-${nextGoals.size}",
                    "⚽ GOAL! $matchTitle",
                    "${g.player} ($clk) · ${next.compName}"
                )
            }
        }

        if (s.matchAlertsCards && sameMatch) {
            val prevReds = prev!!.events.count { it.type == "red" }
            val nextReds = next.events.filter { it.type == "red" }
            if (nextReds.size > prevReds) {
                val r = nextReds.last()
                val clk = r.clockLabel ?: "${r.min}'"
                return Triple(
                    "${next.espnEventId}-red-${nextReds.size}",
                    "🟥 RED CARD! $matchTitle",
                    "${r.player} ($clk) · ${next.compName}"
                )
            }
        }

        if (s.matchAlertsKickoff && next.statusCode == "1H" && (!sameMatch || prev?.statusCode == "NS")) {
            return Triple(
                "${next.espnEventId}-ko",
                "🟢 KICKOFF · ${CrestResolver.compactName(next.home)} vs ${CrestResolver.compactName(next.away)}",
                "${next.compName} is underway!"
            )
        }

        if (s.matchAlertsHalfFull && sameMatch && prev?.statusCode != next.statusCode) {
            when (next.statusCode) {
                "HT" -> return Triple(
                    "${next.espnEventId}-ht",
                    "⏸ HALFTIME · $matchTitle",
                    "${next.displayClock ?: "HT"} · ${next.compName}"
                )
                "FT", "AET", "PEN_FT" -> {
                    val pen = if (next.penH != null && next.penA != null) " (${next.penH}–${next.penA} pen)" else ""
                    return Triple(
                        "${next.espnEventId}-ft",
                        "🏁 FULL TIME · $matchTitle$pen",
                        "${next.compName} final result"
                    )
                }
            }
        }
        return null
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Live Match Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Manchester United kickoff, goals, red cards, HT & FT alerts"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }
}
