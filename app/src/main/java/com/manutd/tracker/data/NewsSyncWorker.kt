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
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.manutd.tracker.MainActivity
import com.manutd.tracker.R
import com.manutd.tracker.widget.BarcelonaWidgetUpdater
import java.util.concurrent.TimeUnit

class NewsSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val syncResult = ClubRepository.refreshFromRemote(ctx)
        val stResult = runCatching { LiveMatchClient.refreshStandings(ctx, minIntervalMs = 0L) }.getOrNull()
        if (syncResult.isSuccess || stResult?.isSuccess == true) {
            runCatching { BarcelonaWidgetUpdater.updateAll(ctx) }
            val settings = WidgetPrefs.loadWidgetSettings(ctx)
            if (settings.tier1Notifications) {
                runCatching { maybeNotifyTier1(ctx) }
            }
            return Result.success()
        }
        return Result.retry()
    }

    private fun maybeNotifyTier1(ctx: Context) {
        val feed = ClubRepository.loadFeed(ctx, forceReload = true)
        val now = System.currentTimeMillis()
        val topBreaking = feed.newsTicker.firstOrNull { it.isFreshBreaking(now) && it.id.isNotBlank() } ?: return
        val lastId = WidgetPrefs.getLastNotifiedStoryId(ctx)
        if (topBreaking.id == lastId) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(ctx)
        val openIntent = Intent(ctx, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("man_utd2://news?id=${Uri.encode(topBreaking.id)}")
            putExtra(BarcelonaWidgetUpdater.EXTRA_TAB, "news")
            putExtra(BarcelonaWidgetUpdater.EXTRA_NEWS_ID, topBreaking.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            ctx,
            4041,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (topBreaking.journalist.isNotBlank()) {
            "Tier 1 · ${topBreaking.journalist}"
        } else {
            "Man Utd FC · Tier 1 Update"
        }
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.crest_man_utd)
            .setContentTitle(title)
            .setContentText(topBreaking.headline)
            .setStyle(NotificationCompat.BigTextStyle().bigText(topBreaking.headline))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        NotificationManagerCompat.from(ctx).notify(NOTIF_ID, notif)
        WidgetPrefs.setLastNotifiedStoryId(ctx, topBreaking.id)
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Tier 1 Transfer & News Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Breaking Manchester United updates from Tier 1 journalists"
            }
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val WORK_NAME = "manutd_news_sync"
        private const val CHANNEL_ID = "manutd_tier1_news"
        private const val NOTIF_ID = 2402

        fun schedule(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val req = PeriodicWorkRequestBuilder<NewsSyncWorker>(3, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            }
        }
    }
}
