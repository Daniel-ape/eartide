package com.danielape.eartide

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.Constraints
import androidx.work.NetworkType
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Notiser om nya avsnitt: var tredje timme kollas poddarna man följer i bakgrunden,
 * och kommer det något nytt visas en notis.
 */
object NewEpisodes {
    private const val CHANNEL = "new_episodes"
    private const val WORK = "eartide_new_episodes"

    /** Startar eller stoppar bakgrundskollen beroende på inställningen */
    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        if (!EartideApp.prefs.notifyNew) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val req = PeriodicWorkRequestBuilder<CheckWorker>(3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Kommer ihåg det senaste avsnittet för varje podd, så bara riktigt nya avsnitt ger notis */
    fun rememberLatest() {
        val lib = EartideApp.library
        val seen = JSONObject()
        lib.subscriptions.forEach { p ->
            val newest = lib.episodesByFeed[p.feedUrl]?.maxOfOrNull { it.pubDate ?: 0L } ?: 0L
            seen.put(p.feedUrl, newest)
        }
        EartideApp.prefs.putString("notifiedLatest", seen.toString())
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, com.danielape.eartide.ui.tr("Nya avsnitt"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "När poddar och ljudböcker du följer får nya avsnitt"
                    },
                )
            }
        }
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Uppdaterar poddarna och visar notiser för det som är nytt sedan förra gången */
    suspend fun check(context: Context) {
        val lib = EartideApp.library
        val before = runCatching { JSONObject(EartideApp.prefs.getString("notifiedLatest") ?: "{}") }.getOrDefault(JSONObject())
        lib.refreshAll()
        val fresh = mutableListOf<Episode>()
        lib.subscriptions.forEach { p ->
            val eps = lib.episodesByFeed[p.feedUrl] ?: return@forEach
            val last = before.optLong(p.feedUrl, -1L)
            if (last < 0) return@forEach // ny podd sedan senast: ingen notis, bara kom ihåg
            fresh += eps.filter { (it.pubDate ?: 0L) > last }.take(3)
        }
        rememberLatest()
        if (fresh.isEmpty() || !canNotify(context)) return
        ensureChannel(context)
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pi = PendingIntent.getActivity(context, 1, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val nm = NotificationManagerCompat.from(context)
        fresh.sortedByDescending { it.pubDate ?: 0L }.take(5).forEach { e ->
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(e.podcastTitle)
                .setContentText(com.danielape.eartide.ui.tr("Nytt avsnitt: #").replace("#", e.title))
                .setStyle(NotificationCompat.BigTextStyle().bigText(com.danielape.eartide.ui.tr("Nytt avsnitt: #").replace("#", e.title)))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setGroup(CHANNEL)
                .build()
            try { nm.notify(e.id.hashCode(), n) } catch (_: SecurityException) {}
        }
    }

    class CheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            runCatching { check(applicationContext) }
            return Result.success()
        }
    }
}
