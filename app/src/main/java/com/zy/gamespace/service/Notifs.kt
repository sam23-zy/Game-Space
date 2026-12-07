package com.zy.gamespace.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.zy.gamespace.R
import com.zy.gamespace.feature.AppliedFeature
import com.zy.gamespace.ui.GameSpaceActivity

object Notifs {
    const val CH_BOOST = "boost"
    const val CH_ALERT = "alerts"
    const val CH_PAIR = "adb_pair"
    const val ID_BOOST = 1001
    const val ID_DONE = 1002
    const val ID_PAIR = 1003
    const val RED = 0xFFFF1E3C.toInt()

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_BOOST, "Active game session", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shows which Game Space features are active"
            setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, "Session alerts", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_PAIR, "Wireless debugging pairing", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun openSpace(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, GameSpaceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun stopAction(ctx: Context): PendingIntent = PendingIntent.getService(
        ctx, 1, Intent(ctx, GameBoostService::class.java).setAction(GameBoostService.ACTION_STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Opens a confirmation dialog first; the restore itself runs only after the user agrees. */
    private fun restoreAction(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 2,
        Intent(ctx, com.zy.gamespace.ui.RestoreConfirmActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun preparing(ctx: Context, label: String) = NotificationCompat.Builder(ctx, CH_BOOST)
        .setSmallIcon(R.drawable.ic_notif)
        .setColor(RED)
        .setContentTitle("Game Space • $label")
        .setContentText("Activating selected features…")
        .setProgress(0, 0, true)
        .setOngoing(true)
        .setContentIntent(openSpace(ctx))
        .build()

    fun active(ctx: Context, label: String, features: List<AppliedFeature>, extra: List<String>) = run {
        val ok = features.filter { it.ok }
        val lines = ok.map { f ->
            val opt = com.zy.gamespace.feature.Features[f.id]?.label(f.value).orEmpty()
            "✔ ${f.title}" + (if (opt.isNotEmpty()) " ($opt)" else "") + (f.note?.let { " · $it" } ?: "")
        } + extra.map { "✔ $it" } + features.filter { !it.ok }.map { "✖ ${it.title}" + (it.note?.let { n -> " · $n" } ?: "") }
        NotificationCompat.Builder(ctx, CH_BOOST)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(RED)
            .setColorized(true)
            .setContentTitle("Game Space active • $label")
            .setContentText("${ok.size + extra.size} features active • RESTORE resets all and closes the game")
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n").ifEmpty { "No features selected" }))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openSpace(ctx))
            .addAction(0, "RESTORE", restoreAction(ctx))
            .addAction(0, "DISABLE ALL", stopAction(ctx))
            .addAction(0, "GAME SPACE", openSpace(ctx))
            .build()
    }

    fun done(ctx: Context, title: String, text: String) {
        val n = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(RED)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setTimeoutAfter(8000)
            .setContentIntent(openSpace(ctx))
            .build()
        try {
            ctx.getSystemService(NotificationManager::class.java).notify(ID_DONE, n)
        } catch (_: SecurityException) {
        }
    }
}
