package com.neuromaniac.phantom.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import com.neuromaniac.phantom.MainActivity
import com.neuromaniac.phantom.R
import java.util.concurrent.atomic.AtomicInteger

object PhantomNotifier {
    private const val CHANNEL_ACTIONS = "phantom_actions"
    private val SEQ = AtomicInteger(9000)

    fun postActionNotification(
        context: Context,
        packageName: String,
        appLabel: String,
        title: String,
        shortText: String,
        detailText: String,
        accentColor: Int = 0xFF7C3AED.toInt(),
    ) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(nm)

        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = (launchIntent ?: Intent(context, MainActivity::class.java)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val contentPi = PendingIntent.getActivity(context, SEQ.incrementAndGet(), contentIntent, piFlags)

        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, CHANNEL_ACTIONS)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        builder.setSmallIcon(R.drawable.ic_stat_phantom)
            .setColor(accentColor)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(Notification.BigTextStyle().bigText(detailText))
            .setAutoCancel(true)
            .setContentIntent(contentPi)

        loadTargetBitmap(context, packageName)?.let { bmp ->
            builder.setLargeIcon(bmp)
        }

        if (launchIntent != null) {
            val openPi = PendingIntent.getActivity(context, SEQ.incrementAndGet(), launchIntent, piFlags)
            builder.addAction(Notification.Action.Builder(null, "Открыть", openPi).build())
        }

        val resetIntent = Intent(context, PhantomActionReceiver::class.java).apply {
            action = PhantomActionReceiver.ACTION_RESET_IDENTITY
            putExtra(PhantomActionReceiver.EXTRA_PACKAGE_NAME, packageName)
            putExtra(PhantomActionReceiver.EXTRA_APP_LABEL, appLabel)
        }
        val resetPi = PendingIntent.getBroadcast(context, SEQ.incrementAndGet(), resetIntent, piFlags)
        builder.addAction(Notification.Action.Builder(null, "Сброс", resetPi).build())

        runCatching { nm.notify(notificationIdFor(packageName), builder.build()) }
    }

    private fun notificationIdFor(packageName: String): Int =
        (packageName.hashCode() and 0x0FFFFFFF) + 1000

    private fun ensureChannel(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT < 26) return
        val existing = nm.getNotificationChannel(CHANNEL_ACTIONS)
        if (existing != null) return
        val ch = NotificationChannel(
            CHANNEL_ACTIONS,
            "Управление профилем",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Быстрый запуск и сброс личности из шторки уведомлений"
        }
        nm.createNotificationChannel(ch)
    }

    private fun loadTargetBitmap(context: Context, packageName: String): Bitmap? = runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        drawableToBitmap(drawable)
    }.getOrNull()

    private fun drawableToBitmap(drawable: Drawable): Bitmap? {
        if (drawable is BitmapDrawable) {
            val src = drawable.bitmap
            if (src != null && !src.isRecycled) {
                return if (src.width > 160 || src.height > 160) {
                    Bitmap.createScaledBitmap(src, 144, 144, true)
                } else {
                    src
                }
            }
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(144) ?: 128
        val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(144) ?: 128
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
    }
}
