package ua.dazhboh.widget.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.StripSegment

/**
 * Renders purely horizontal proportional bar bitmaps (track + fill, and 24h colored segments)
 * WITHOUT any circular thumbs or text inside the bitmap.
 * Circular thumbs and the floating current-time pill are rendered as native non-weighted Glance
 * views overlaid on top so resizing a widget across any grid width (e.g. 2x2 -> 4x3 on ColorOS)
 * NEVER stretches circles into ovals or distorts pill typography.
 */
object WidgetBarRenderer {

    private const val BAR_WIDTH_PX = 800
    private const val PROGRESS_HEIGHT_PX = 20
    private const val DEFAULT_TIMELINE_WIDTH_PX = 900
    private const val DEFAULT_TIMELINE_HEIGHT_PX = 42
    private const val DEFAULT_TIMELINE_GAP_PX = 10.5f

    fun renderProgressTrackOnly(
        fillFraction: Float,
        fillColor: Int,
        trackColor: Int,
        widthPx: Int = BAR_WIDTH_PX,
        heightPx: Int = PROGRESS_HEIGHT_PX
    ): Bitmap {
        val w = widthPx.coerceAtLeast(80)
        val h = heightPx.coerceAtLeast(10)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val radius = h / 2f

        // Full horizontal track with crisp semicircular end caps (radius == h / 2f)
        paint.color = trackColor
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, paint)

        // Proportional colored fill matching the overlaid thumb center
        val clamped = fillFraction.coerceIn(0f, 1f)
        if (clamped > 0f) {
            paint.color = fillColor
            val fillRight = (w * clamped).coerceAtLeast(h.toFloat())
            canvas.drawRoundRect(RectF(0f, 0f, fillRight, h.toFloat()), radius, radius, paint)
        }

        return bitmap
    }

    fun renderTimelineBarsOnly(
        segments: List<StripSegment>,
        widthPx: Int = DEFAULT_TIMELINE_WIDTH_PX,
        heightPx: Int = DEFAULT_TIMELINE_HEIGHT_PX,
        gapPx: Float = DEFAULT_TIMELINE_GAP_PX
    ): Bitmap {
        val w = widthPx.coerceAtLeast(120)
        val h = heightPx.coerceAtLeast(12)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        val radius = h / 2f
        val totalMinutes = segments.sumOf { (it.endMinute - it.startMinute).coerceAtLeast(1) }.coerceAtLeast(1)
        val count = segments.size
        val safeGap = if (count > 1) gapPx.coerceIn(2f, (w * 0.25f) / (count - 1)) else 0f
        val totalGaps = if (count > 1) safeGap * (count - 1) else 0f
        val usableW = (w.toFloat() - totalGaps).coerceAtLeast(1f)

        // Compute raw proportional widths and ensure short intervals stay cleanly pill-shaped
        val rawWidths = FloatArray(count) { idx ->
            val segMinutes = (segments[idx].endMinute - segments[idx].startMinute).coerceAtLeast(1)
            usableW * (segMinutes.toFloat() / totalMinutes.toFloat())
        }
        val minPillW = (h.toFloat() * 0.85f).coerceAtMost(usableW / count.coerceAtLeast(1))
        var deficit = 0f
        var surplusTotal = 0f
        for (i in 0 until count) {
            if (rawWidths[i] < minPillW) {
                deficit += (minPillW - rawWidths[i])
                rawWidths[i] = minPillW
            } else {
                surplusTotal += (rawWidths[i] - minPillW)
            }
        }
        if (deficit > 0f && surplusTotal > 0f) {
            for (i in 0 until count) {
                val surplus = rawWidths[i] - minPillW
                if (surplus > 0f) {
                    rawWidths[i] -= deficit * (surplus / surplusTotal)
                }
            }
        }

        var cursorX = 0f
        segments.forEachIndexed { idx, seg ->
            val rightX = if (idx == count - 1) {
                w.toFloat()
            } else {
                (cursorX + rawWidths[idx]).coerceAtMost(w.toFloat())
            }

            val baseRgb = when (seg.state) {
                PowerState.ON -> 0x2FB36B
                PowerState.OFF -> 0xE5484D
                PowerState.UNKNOWN -> 0x9CA3AF
            }
            // Past segments dimmed (~45% alpha = 0x73), current & future full saturation (0xFF)
            val alpha = if (seg.isPast) 0x73 else 0xFF
            paint.color = (alpha shl 24) or baseRgb

            if (rightX > cursorX) {
                canvas.drawRoundRect(RectF(cursorX, 0f, rightX, h.toFloat()), radius, radius, paint)
            }
            cursorX = rightX + safeGap
        }

        return bitmap
    }
}
