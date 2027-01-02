package com.youngs.picview.ui.course

import android.content.Context
import com.youngs.picview.R
import com.youngs.picview.domain.course.ShootingCourse
import com.youngs.picview.domain.region.placeRegion
import com.youngs.picview.domain.weather.Forecast
import java.time.LocalDate

/**
 * 코스 옆에 붙는 하늘 한 줄. 코스 탭과 결과 화면이 함께 씁니다.
 *
 * 모르는 까닭이 셋이라 각각 다르게 말합니다 — 아직 먼 날이거나, 다른 지역의
 * 코스이거나, 불러오지 못했거나. 받는 중이거나 지난 코스면 말하지 않습니다.
 *
 * @param saved 저장해 둔 코스인지. 이미 짜 둔 것이라 "빛만 보고 짰다"고 하지 않습니다.
 */
fun weatherLine(
    context: Context,
    course: ShootingCourse,
    date: LocalDate,
    forecast: Forecast,
    saved: Boolean
): String? {
    val spot = course.stops.firstOrNull()?.spot ?: return null
    val from = course.startTime ?: return null
    val to = course.endTime ?: return null
    val region = spot.placeRegion()
    if (!forecast.isLoaded || date < LocalDate.now()) return null

    return when {
        region.key != forecast.regionKey ->
            region.name?.takeIf { it.isNotBlank() }
                ?.let { context.getString(R.string.course_weather_other_region, it) }
        forecast.isEmpty -> context.getString(
            if (saved) R.string.course_weather_failed_saved else R.string.course_weather_failed
        )
        else -> course.weather?.summary(from, to, course.sun)
            ?: context.getString(R.string.course_weather_far)
    }
}
