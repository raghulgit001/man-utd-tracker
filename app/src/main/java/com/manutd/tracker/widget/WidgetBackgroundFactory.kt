package com.manutd.tracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.manutd.tracker.data.WidgetTint

/**
 * Generates crisp anti-aliased 3D frosted-glass card bitmaps at runtime, optionally
 * compositing the moody Old Trafford night stadium graphic underneath the translucent tint
 * so the user's in-app Opacity slider & Tint picker control how vividly the stadium shines through.
 */
object WidgetBackgroundFactory {
    private val stadiumCache = mutableMapOf<Int, Bitmap>()

    private fun loadStadiumBitmap(context: Context, resId: Int): Bitmap? {
        synchronized(stadiumCache) {
            stadiumCache[resId]?.takeIf { !it.isRecycled }?.let { return it }
            return try {
                val decoded = BitmapFactory.decodeResource(context.resources, resId)
                if (decoded != null) stadiumCache[resId] = decoded
                decoded
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun createGlassCardBitmap(
        widthPx: Int,
        heightPx: Int,
        cornerPx: Float,
        opacityPercent: Int,
        tint: WidgetTint,
        context: Context? = null,
        stadiumResId: Int? = null,
        showStadium: Boolean = true
    ): Bitmap {
        val w = widthPx.coerceAtLeast(120)
        val h = heightPx.coerceAtLeast(60)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val alpha = ((opacityPercent.coerceIn(20, 85) / 100f) * 255f).toInt().coerceIn(45, 225)
        val shadowPadBottom = 10f
        val shadowPadX = 3f
        val cardRect = RectF(shadowPadX, 2f, w - shadowPadX, h - shadowPadBottom)

        // 1. Soft 3D offset drop shadow
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((alpha * 0.45f).toInt().coerceIn(20, 120), 0, 0, 0)
        }
        val shadowRect = RectF(cardRect.left + 2f, cardRect.top + 6f, cardRect.right - 2f, cardRect.bottom + 7f)
        canvas.drawRoundRect(shadowRect, cornerPx + 2f, cornerPx + 2f, shadowPaint)

        val clipPath = Path().apply {
            addRoundRect(cardRect, cornerPx, cornerPx, Path.Direction.CW)
        }

        // 2. Optional Old Trafford stadium background graphic (center-cropped inside rounded glass)
        if (showStadium && context != null && stadiumResId != null) {
            loadStadiumBitmap(context, stadiumResId)?.let { stadium ->
                val saved = canvas.save()
                canvas.clipPath(clipPath)
                val dstW = cardRect.width()
                val dstH = cardRect.height()
                val srcRatio = stadium.width.toFloat() / stadium.height.toFloat()
                val dstRatio = dstW / dstH
                val srcRect = if (srcRatio > dstRatio) {
                    val cropW = (stadium.height * dstRatio).toInt().coerceAtLeast(1)
                    val left = ((stadium.width - cropW) / 2).coerceAtLeast(0)
                    Rect(left, 0, left + cropW, stadium.height)
                } else {
                    val cropH = (stadium.width / dstRatio).toInt().coerceAtLeast(1)
                    // Bias slightly lower so the glowing green pitch stays visible
                    val top = ((stadium.height - cropH) * 0.62f).toInt().coerceIn(0, (stadium.height - cropH).coerceAtLeast(0))
                    Rect(0, top, stadium.width, top + cropH)
                }
                val imgAlpha = if (tint == WidgetTint.LIGHT_FROST) 90 else 210
                val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    this.alpha = imgAlpha
                }
                canvas.drawBitmap(stadium, srcRect, cardRect, imgPaint)
                canvas.restoreToCount(saved)
            }
        }

        // 3. Translucent frosted tint overlay
        val overlayAlpha = if (showStadium && stadiumResId != null) {
            (alpha * 0.88f).toInt().coerceIn(48, 215)
        } else {
            alpha
        }
        val (cStart, cMid, cEnd) = when (tint) {
            WidgetTint.MINIMAL -> Triple(
                Color.argb(overlayAlpha, 20, 14, 18),
                Color.argb((overlayAlpha * 0.90f).toInt(), 16, 12, 16),
                Color.argb(overlayAlpha, 30, 14, 18)
            )
            WidgetTint.RED_DEVILS -> Triple(
                Color.argb(overlayAlpha, 168, 22, 22),
                Color.argb((overlayAlpha * 0.90f).toInt(), 64, 12, 18),
                Color.argb(overlayAlpha, 18, 10, 14)
            )
            WidgetTint.MIDNIGHT -> Triple(
                Color.argb((overlayAlpha + 22).coerceAtMost(228), 7, 11, 22),
                Color.argb((overlayAlpha + 16).coerceAtMost(222), 10, 15, 28),
                Color.argb((overlayAlpha + 22).coerceAtMost(228), 14, 18, 32)
            )
            WidgetTint.LIGHT_FROST -> Triple(
                Color.argb((overlayAlpha + 18).coerceAtMost(230), 248, 250, 252),
                Color.argb(overlayAlpha, 232, 240, 248),
                Color.argb((overlayAlpha + 12).coerceAtMost(225), 241, 245, 249)
            )
        }

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(cStart, cMid, cEnd),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(cardRect, cornerPx, cornerPx, bodyPaint)

        // 4. Diagonal top-left glass specular sheen
        val sheenStart = if (tint == WidgetTint.LIGHT_FROST) Color.argb(120, 255, 255, 255) else Color.argb(56, 255, 255, 255)
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w * 0.78f, h * 0.78f,
                intArrayOf(sheenStart, Color.argb(10, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(cardRect, cornerPx, cornerPx, sheenPaint)

        // 5. Crisp 3D rim border
        val rimColor = if (tint == WidgetTint.LIGHT_FROST) {
            Color.argb(170, 255, 255, 255)
        } else {
            Color.argb(118, 255, 255, 255)
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = rimColor
        }
        canvas.drawRoundRect(cardRect, cornerPx, cornerPx, rimPaint)

        return bmp
    }

    fun isLight(tint: WidgetTint): Boolean = tint == WidgetTint.LIGHT_FROST
}
