package com.igloo.focusapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.igloo.focusapp.R

class WeeklyBarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.density

    // Each day has two values: focus minutes and goal minutes
    // Bars show focus (teal) overlaid on goal (grey track)
    private var dailyMinutes = IntArray(7) { 0 }
    private var dailyGoal = 60  // default goal per day in minutes

    private val barRadius = 12f * density
    private val barSpacing = 8f * density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.surface_container_high)
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.primary_container)
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11f * density
        color = ContextCompat.getColor(context, R.color.on_surface_variant)
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT
    }

    private val labels = arrayOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
    private val rect = RectF()

    fun setData(minutes: IntArray, goal: Int = 60) {
        dailyMinutes = if (minutes.size == 7) minutes else IntArray(7) { 0 }
        dailyGoal = goal.coerceAtLeast(1)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = (180 * density).toInt()
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val labelHeight = 20f * density
        val chartTop = 8f * density
        val chartBottom = height - labelHeight - 4f * density
        val chartHeight = chartBottom - chartTop

        val totalBarWidth = (width - barSpacing * 8f) / 7f
        val barWidth = totalBarWidth.coerceAtMost(36f * density)

        val totalBarsWidth = barWidth * 7f + barSpacing * 6f
        val startX = (width - totalBarsWidth) / 2f

        for (i in 0 until 7) {
            val cx = startX + i * (barWidth + barSpacing) + barWidth / 2f
            val left = cx - barWidth / 2f
            val right = cx + barWidth / 2f

            // Track (full height, grey)
            rect.set(left, chartTop, right, chartBottom)
            canvas.drawRoundRect(rect, barRadius, barRadius, trackPaint)

            // Fill (from bottom, teal)
            val fraction = (dailyMinutes[i].toFloat() / dailyGoal).coerceIn(0f, 1f)
            if (fraction > 0f) {
                val fillTop = chartBottom - (chartHeight * fraction)
                rect.set(left, fillTop, right, chartBottom)
                canvas.drawRoundRect(rect, barRadius, barRadius, fillPaint)
            }

            // Label
            canvas.drawText(labels[i], cx, height.toFloat() - 2f * density, labelPaint)
        }
    }
}
