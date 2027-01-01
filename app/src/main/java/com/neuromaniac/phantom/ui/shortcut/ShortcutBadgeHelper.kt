package com.neuromaniac.phantom.ui.shortcut

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import com.neuromaniac.phantom.R
import com.neuromaniac.phantom.data.SessionSlotInfo
import com.neuromaniac.phantom.data.SlotMetaCodec

/**
 * Shared icon badging and pinning helper for profile and session-slot home-screen shortcuts.
 */
object ShortcutBadgeHelper {

    fun buildBadgedIcon(
        context: Context,
        appIcon: Drawable?,
        badgeColor: Int,
        badgeText: String? = null,
    ): IconCompat {
        val rawBmp = appIcon?.toBitmap() ?: return IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        val scaled = if (maxOf(rawBmp.width, rawBmp.height) > 192) {
            Bitmap.createScaledBitmap(rawBmp, 192, 192, true)
        } else {
            rawBmp
        }
        val badged = scaled.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(badged)
        val minDim = minOf(badged.width, badged.height).toFloat()
        val r = (minDim * (if (!badgeText.isNullOrBlank()) 0.21f else 0.16f)).coerceAtLeast(8f)
        val cx = badged.width - r - (r * 0.25f)
        val cy = badged.height - r - (r * 0.25f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(cx, cy, r * 1.22f, paint)
        paint.color = badgeColor
        canvas.drawCircle(cx, cy, r, paint)

        val label = badgeText?.trim()?.take(1)?.uppercase()
        if (!label.isNullOrEmpty()) {
            paint.color = 0xFFFFFFFF.toInt()
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = r * 1.25f
            paint.isFakeBoldText = true
            val fm = paint.fontMetrics
            val textY = cy - (fm.ascent + fm.descent) / 2f
            canvas.drawText(label, cx, textY, paint)
        }
        return IconCompat.createWithBitmap(badged)
    }

    fun pinSlotShortcut(
        context: Context,
        appId: String,
        appName: String,
        appIcon: Drawable?,
        slot: SessionSlotInfo,
    ): Boolean = runCatching {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val badgeColor = slot.badgeColor ?: SlotMetaCodec.pickBadgeColor(slot.slotId)
        val icon = buildBadgedIcon(
            context = context,
            appIcon = appIcon,
            badgeColor = badgeColor,
            badgeText = slot.title,
        )
        val shortcut = ShortcutInfoCompat.Builder(context, "slot_${appId}_${slot.slotId}")
            .setShortLabel(slot.title.take(24))
            .setLongLabel("$appName • ${slot.title}")
            .setIcon(icon)
            .setIntent(ShortcutLaunchActivity.intentForSlot(context, appId, slot.slotId))
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }.getOrDefault(false)
}
