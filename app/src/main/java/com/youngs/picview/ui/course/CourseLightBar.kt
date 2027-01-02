package com.youngs.picview.ui.course

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.youngs.picview.R
import com.youngs.picview.domain.course.ShootingCourse
import com.youngs.picview.domain.light.LightPhase
import java.time.LocalTime

/**
 * 하루의 빛 위에 정거장을 찍은 막대.
 *
 * 숫자로 "일출 07:40 · 일몰 17:26"만 적으면 코스가 그 사이 어디에 있는지
 * 머릿속으로 그려야 합니다. 여기서는 막대의 색이 그 시각의 빛이고, 흰 점이
 * 정거장이라 골든아워에 서는지가 바로 보입니다.
 */
class CourseLightBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * dp
        color = ContextCompat.getColor(context, R.color.text_primary)
    }
    private val rect = RectF()

    private var course: ShootingCourse? = null

    fun show(course: ShootingCourse) {
        this.course = course
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize((HEIGHT_DP * dp).toInt(), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val course = course ?: return
        val sunrise = course.sun.sunrise?.minute() ?: return
        val sunset = course.sun.sunset?.minute() ?: return
        val arrivals = course.stops.map { it.arriveAt.minute() }

        // 해 뜨기 전·진 뒤를 조금 남기고, 코스가 더 길면 코스를 따라 넓힙니다.
        val from = (minOf(sunrise, arrivals.minOrNull() ?: sunrise) - MARGIN).coerceAtLeast(0)
        val to = (maxOf(sunset, arrivals.maxOrNull() ?: sunset) + MARGIN).coerceAtMost(LAST)

        val radius = DOT_DP * dp
        val left = radius + ring.strokeWidth
        val span = width - left * 2
        val barHalf = BAR_DP * dp / 2
        val centerY = height / 2f
        fun x(minute: Int) = left + span * (minute - from) / (to - from)

        // 같은 빛이 이어지는 구간을 한 칸으로 칠합니다.
        canvas.save()
        rect.set(left, centerY - barHalf, left + span, centerY + barHalf)
        val clip = android.graphics.Path().apply {
            addRoundRect(rect, barHalf, barHalf, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clip)
        var start = from
        var phase = phaseAt(course, from)
        for (minute in from + 1..to) {
            val next = phaseAt(course, minute)
            if (next == phase && minute < to) continue
            fill.color = ContextCompat.getColor(context, phase.colorRes)
            // 구름에 가리는 골든아워는 진하게 칠하지 않습니다.
            val lit = phase.isGolden && course.weather
                ?.hidesSun(timeOf(start), timeOf(minute)) != true
            fill.alpha = if (lit) 255 else SOFT_ALPHA
            canvas.drawRect(x(start), rect.top, x(minute), rect.bottom, fill)
            start = minute
            phase = next
        }
        canvas.restore()

        fill.color = ContextCompat.getColor(context, R.color.white)
        fill.alpha = 255
        arrivals.forEach { minute ->
            canvas.drawCircle(x(minute), centerY, radius, fill)
            canvas.drawCircle(x(minute), centerY, radius, ring)
        }
    }

    private fun phaseAt(course: ShootingCourse, minute: Int): LightPhase =
        course.sun.phaseAt(timeOf(minute))

    private fun timeOf(minute: Int): LocalTime = LocalTime.of(minute / 60, minute % 60)

    private fun LocalTime.minute(): Int = hour * 60 + getMinute()

    private companion object {
        const val HEIGHT_DP = 24f
        const val BAR_DP = 10f
        const val DOT_DP = 6f
        const val MARGIN = 40
        const val LAST = 23 * 60 + 59
        const val SOFT_ALPHA = 120
    }
}
