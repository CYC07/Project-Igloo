// app/src/main/java/com/igloo/focusapp/ui/CircularTimerView.kt
package com.igloo.focusapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.igloo.focusapp.R
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class CircularTimerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        const val MAX_DRAG_MINUTES = 120
        private const val START_ANGLE = -90f
        private const val STROKE_WIDTH_DP = 3.5f
        private const val THUMB_RADIUS_DP = 7f
        private const val PADDING_DP = 10f
    }

    var onTimeChanged: ((minutes: Int) -> Unit)? = null

    var currentMinutes: Int = 25
        private set

    private val density = context.resources.displayMetrics.density

    private val onBgColor = ContextCompat.getColor(context, R.color.on_background)
    private val bgColor = ContextCompat.getColor(context, R.color.igloo_background)

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = STROKE_WIDTH_DP * density
        color = (onBgColor and 0x00FFFFFF) or 0x1A000000  // on-background at 10% opacity
        strokeCap = Paint.Cap.ROUND
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = STROKE_WIDTH_DP * density
        color = onBgColor
        strokeCap = Paint.Cap.ROUND
    }

    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = onBgColor
    }

    private val thumbBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = bgColor
    }

    private val arcRect = RectF()
    private var centerX = 0f
    private var centerY = 0f
    private var radius = 0f

    // For delta-based dragging — prevents wraparound at boundaries
    private var prevDegrees = 0f
    private var isDragging = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(size, size)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val padding = PADDING_DP * density
        val halfStroke = (STROKE_WIDTH_DP * density) / 2f

        centerX = w / 2f
        centerY = h / 2f
        radius = (min(w, h) / 2f) - padding - halfStroke

        arcRect.set(
            centerX - radius,
            centerY - radius,
            centerX + radius,
            centerY + radius
        )
    }

    override fun onDraw(canvas: Canvas) {
        // Full track circle
        canvas.drawCircle(centerX, centerY, radius, trackPaint)

        // Progress arc — capped at 360° even if minutes > MAX_DRAG_MINUTES
        val fraction = (currentMinutes.toFloat() / MAX_DRAG_MINUTES).coerceAtMost(1f)
        val sweepAngle = fraction * 360f

        if (sweepAngle > 0f) {
            canvas.drawArc(arcRect, START_ANGLE, sweepAngle, false, progressPaint)
        }

        // Thumb at end of arc
        val thumbAngleDeg = START_ANGLE + sweepAngle
        val thumbAngleRad = Math.toRadians(thumbAngleDeg.toDouble())
        val thumbX = centerX + radius * cos(thumbAngleRad).toFloat()
        val thumbY = centerY + radius * sin(thumbAngleRad).toFloat()

        val thumbRadius = THUMB_RADIUS_DP * density
        canvas.drawCircle(thumbX, thumbY, thumbRadius + 3 * density, thumbBorderPaint)
        canvas.drawCircle(thumbX, thumbY, thumbRadius, thumbPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                prevDegrees = degreesFromTouch(event.x, event.y)
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isDragging) return true

                val newDegrees = degreesFromTouch(event.x, event.y)

                // Delta angle — normalised to -180..180 so we know direction
                var delta = newDegrees - prevDegrees
                if (delta > 180f) delta -= 360f
                if (delta < -180f) delta += 360f

                // Convert angular delta to minute delta
                val deltaMinutes = ((delta / 360f) * MAX_DRAG_MINUTES).roundToInt()
                val newMinutes = (currentMinutes + deltaMinutes).coerceIn(1, MAX_DRAG_MINUTES)

                // Always advance prevDegrees so the thumb tracks the finger,
                // even when clamped — this creates a natural dead-zone at the
                // boundary rather than a sudden jump.
                prevDegrees = newDegrees

                if (newMinutes != currentMinutes) {
                    currentMinutes = newMinutes
                    onTimeChanged?.invoke(currentMinutes)
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return false
    }

    private fun degreesFromTouch(x: Float, y: Float): Float {
        val angle = atan2((y - centerY).toDouble(), (x - centerX).toDouble())
        var degrees = Math.toDegrees(angle).toFloat() + 90f
        if (degrees < 0f) degrees += 360f
        if (degrees >= 360f) degrees -= 360f
        return degrees
    }

    /** Set time externally (e.g. manual input). Values > MAX_DRAG_MINUTES allowed. */
    fun setMinutes(minutes: Int) {
        currentMinutes = minutes.coerceIn(1, 720)
        invalidate()
    }
}