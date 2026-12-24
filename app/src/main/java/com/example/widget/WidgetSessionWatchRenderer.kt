package com.example.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.example.model.ForexSessionType
import com.example.model.MadagascarClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders the XauCore 24h Madagascar trading session radial watch into a crisp Bitmap
 * for native RemoteViews home screen widgets (100% local, zero network bytes, zero extra deps).
 */
object WidgetSessionWatchRenderer {

    private data class ArcSpec(
        val type: ForexSessionType,
        val startHourMga: Float,
        val durationHours: Float,
        val activeColor: Int,
        val inactiveColor: Int
    )

    private val ARCS = listOf(
        ArcSpec(
            type = ForexSessionType.ROLLOVER,
            startHourMga = 1f,
            durationHours = 2f,
            activeColor = Color.parseColor("#FFFF3B5C"),
            inactiveColor = Color.parseColor("#887F1D32")
        ),
        ArcSpec(
            type = ForexSessionType.ASIE,
            startHourMga = 3f,
            durationHours = 7f,
            activeColor = Color.parseColor("#FFA7BCC2"),
            inactiveColor = Color.parseColor("#883E4E54")
        ),
        ArcSpec(
            type = ForexSessionType.LONDRES,
            startHourMga = 10f,
            durationHours = 6f,
            activeColor = Color.parseColor("#FF00E676"),
            inactiveColor = Color.parseColor("#99086B43")
        ),
        ArcSpec(
            type = ForexSessionType.LONDRES_NY,
            startHourMga = 16f,
            durationHours = 4f,
            activeColor = Color.parseColor("#FF3DFF9E"),
            inactiveColor = Color.parseColor("#990B9E59")
        ),
        ArcSpec(
            type = ForexSessionType.NEW_YORK,
            startHourMga = 20f,
            durationHours = 5f,
            activeColor = Color.parseColor("#FF26E6A8"),
            inactiveColor = Color.parseColor("#990B5C49")
        )
    )

    fun sessionAccentHex(type: ForexSessionType): String = when (type) {
        ForexSessionType.LONDRES_NY -> "#3DFF9E"
        ForexSessionType.LONDRES -> "#00E676"
        ForexSessionType.NEW_YORK -> "#26E6A8"
        ForexSessionType.ROLLOVER, ForexSessionType.FERME -> "#FF3B5C"
        ForexSessionType.ASIE -> "#A7BCC2"
    }

    fun render(
        clock: MadagascarClock,
        activeType: ForexSessionType,
        sizePx: Int = 240
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val arcStroke = sizePx * 0.082f
        val outerRadius = (sizePx / 2f) - arcStroke * 0.85f
        val arcRect = RectF(cx - outerRadius, cy - outerRadius, cx + outerRadius, cy + outerRadius)
        val isClosed = activeType == ForexSessionType.FERME

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Recessed dial background
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#040607")
        canvas.drawCircle(cx, cy, outerRadius - arcStroke * 0.50f, paint)

        // Subtle outer track ring
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = arcStroke * 0.34f
        paint.color = Color.parseColor("#172024")
        canvas.drawCircle(cx, cy, outerRadius, paint)

        // 24h session arc segments (00:00 EAT at top = -90 deg)
        val gapDeg = 3.2f
        paint.strokeCap = Paint.Cap.BUTT
        ARCS.forEach { spec ->
            val isActive = spec.type == activeType && !isClosed
            val startDeg = spec.startHourMga * 15f - 90f + (gapDeg / 2f)
            val sweepDeg = (spec.durationHours * 15f) - gapDeg

            if (isActive) {
                paint.strokeWidth = arcStroke * 1.55f
                paint.color = Color.argb(
                    68,
                    Color.red(spec.activeColor),
                    Color.green(spec.activeColor),
                    Color.blue(spec.activeColor)
                )
                canvas.drawArc(arcRect, startDeg, sweepDeg, false, paint)
            }

            paint.strokeWidth = if (isActive) arcStroke * 1.05f else arcStroke * 0.72f
            paint.color = if (isActive) spec.activeColor else spec.inactiveColor
            canvas.drawArc(arcRect, startDeg, sweepDeg, false, paint)
        }

        // 24 hour precision tick marks
        val tickOuter = outerRadius - arcStroke * 0.78f
        paint.strokeCap = Paint.Cap.ROUND
        for (h in 0 until 24) {
            val isMajor = h % 6 == 0
            val len = if (isMajor) sizePx * 0.048f else sizePx * 0.026f
            val rad = (h * 15f - 90f) * (PI / 180.0)
            val x1 = cx + (tickOuter * cos(rad)).toFloat()
            val y1 = cy + (tickOuter * sin(rad)).toFloat()
            val x2 = cx + ((tickOuter - len) * cos(rad)).toFloat()
            val y2 = cy + ((tickOuter - len) * sin(rad)).toFloat()
            paint.strokeWidth = if (isMajor) 2.6f else 1.4f
            paint.color = if (isMajor) Color.parseColor("#B8C7CC") else Color.parseColor("#47585E")
            canvas.drawLine(x1, y1, x2, y2, paint)
        }

        // Cardinal 24h labels (00, 06, 12, 18) inside ticks
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6E8289")
            textSize = sizePx * 0.068f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val labelR = outerRadius - arcStroke * 1.85f
        val textHalfOffset = (labelPaint.descent() + labelPaint.ascent()) / 2f
        listOf(0 to "00", 6 to "06", 12 to "12", 18 to "18").forEach { (h, lbl) ->
            val rad = (h * 15f - 90f) * (PI / 180.0)
            val lx = cx + (labelR * cos(rad)).toFloat()
            val ly = cy + (labelR * sin(rad)).toFloat() - textHalfOffset
            canvas.drawText(lbl, lx, ly, labelPaint)
        }

        // Live sweeping clock hand pointing at exact current Madagascar EAT hour
        val handAngleRad = (clock.fractionalHour * 15f - 90f) * (PI / 180.0)
        val tipR = outerRadius + arcStroke * 0.35f
        val innerStartR = outerRadius - arcStroke * 1.15f
        val accentColor = Color.parseColor(sessionAccentHex(activeType))

        val hx1 = cx + (innerStartR * cos(handAngleRad)).toFloat()
        val hy1 = cy + (innerStartR * sin(handAngleRad)).toFloat()
        val hx2 = cx + (tipR * cos(handAngleRad)).toFloat()
        val hy2 = cy + (tipR * sin(handAngleRad)).toFloat()

        // Outer subtle glow behind pointer
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 7f
        paint.color = Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        canvas.drawLine(hx1, hy1, hx2, hy2, paint)

        // Crisp white precision marker needle
        paint.strokeWidth = 3.6f
        paint.color = Color.WHITE
        canvas.drawLine(hx1, hy1, hx2, hy2, paint)

        // Glowing bead on the active arc edge
        paint.style = Paint.Style.FILL
        paint.color = accentColor
        val beadR = outerRadius
        val bx = cx + (beadR * cos(handAngleRad)).toFloat()
        val by = cy + (beadR * sin(handAngleRad)).toFloat()
        canvas.drawCircle(bx, by, arcStroke * 0.42f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(bx, by, arcStroke * 0.20f, paint)

        // Center digital Madagascar clock readout
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F4F7F6")
            textSize = sizePx * 0.165f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(clock.formattedHm, cx, cy + sizePx * 0.015f, timePaint)

        val sessionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = sizePx * 0.072f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(activeType.shortLabelFr.uppercase(), cx, cy + sizePx * 0.125f, sessionPaint)

        val tzPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6E8289")
            textSize = sizePx * 0.062f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        canvas.drawText("EAT", cx, cy - sizePx * 0.135f, tzPaint)

        return bitmap
    }
}
