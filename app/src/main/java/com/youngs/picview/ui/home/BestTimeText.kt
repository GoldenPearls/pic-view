package com.youngs.picview.ui.home

import android.content.Context
import com.youngs.picview.R
import com.youngs.picview.domain.light.BestDay
import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.domain.light.nextBestTime
import java.time.LocalTime

/** "16:26부터 좋아요" — 홈의 다음 후보와 탐색 목록이 함께 씁니다. */
fun bestTimeText(context: Context, sun: SunTimes, phase: LightPhase): String =
    label(context, sun, phase, R.string.best_time_now, R.string.best_time_today, R.string.best_time_tomorrow)

/** "16:26 도착 추천" — 홈의 큰 사진에 붙는 알약. */
fun arriveText(context: Context, sun: SunTimes, phase: LightPhase): String =
    label(context, sun, phase, R.string.arrive_now, R.string.arrive_today, R.string.arrive_tomorrow)

private fun label(
    context: Context, sun: SunTimes, phase: LightPhase, now: Int, today: Int, tomorrow: Int
): String {
    val best = sun.nextBestTime(phase)
        ?: return context.getString(R.string.home_best_phase_format, phase.shortLabel)
    return when (best.day) {
        BestDay.NOW -> context.getString(now)
        BestDay.TODAY -> context.getString(today, best.start.hhmm())
        BestDay.TOMORROW -> context.getString(tomorrow, best.start.hhmm())
    }
}

fun LocalTime.hhmm(): String = "%02d:%02d".format(hour, minute)
