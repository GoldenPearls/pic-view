package com.youngs.picview.ui.home

import android.content.Context
import com.youngs.picview.R
import com.youngs.picview.domain.weather.SkyState
import kotlin.math.roundToInt

/** "-7°". 모르면 줄표. */
fun degrees(value: Double?): String = value?.let { "${it.roundToInt()}°" } ?: "—"

/** "눈, 체감 -11°, 습도 62%" — 받은 것만 이어 붙입니다. */
fun weatherLine(context: Context, sky: SkyState?, feels: Double?, humidity: Double?): String =
    listOfNotNull(
        sky?.label,
        feels?.let { context.getString(R.string.weather_feels, degrees(it)) },
        humidity?.let { context.getString(R.string.home_humidity, it.roundToInt()) }
    ).joinToString(", ")
