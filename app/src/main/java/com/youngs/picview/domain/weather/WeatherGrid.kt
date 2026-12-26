package com.youngs.picview.domain.weather

import com.youngs.picview.util.LatLng
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * 기상청 동네예보 격자(5km 간격, 람베르트 정각원추도법).
 *
 * 예전에는 57·71 이 박혀 있었는데 그 칸은 정읍에서 남쪽으로 약 63km 떨어진
 * 곳입니다. 정읍시청은 58·83 입니다. 숫자를 손으로 옮기지 않고 좌표에서
 * 계산합니다. 상수는 기상청 활용가이드의 변환식 그대로입니다.
 */
data class WeatherGrid(val nx: Int, val ny: Int) {

    companion object {
        private const val RAD = PI / 180.0
        private const val EARTH_KM = 6371.00877
        private const val GRID_KM = 5.0
        private const val STD_LAT_1 = 30.0 * RAD
        private const val STD_LAT_2 = 60.0 * RAD
        private const val ORIGIN_LNG = 126.0 * RAD
        private const val ORIGIN_LAT = 38.0 * RAD
        private const val ORIGIN_X = 43
        private const val ORIGIN_Y = 136

        private val sn = ln(cos(STD_LAT_1) / cos(STD_LAT_2)) /
            ln(tan(PI / 4 + STD_LAT_2 / 2) / tan(PI / 4 + STD_LAT_1 / 2))
        private val sf = tan(PI / 4 + STD_LAT_1 / 2).pow(sn) * cos(STD_LAT_1) / sn

        private fun radius(lat: Double) =
            EARTH_KM / GRID_KM * sf / tan(PI / 4 + lat / 2).pow(sn)

        fun of(point: LatLng): WeatherGrid {
            val ra = radius(point.lat * RAD)
            val theta = (point.lng * RAD - ORIGIN_LNG) * sn
            return WeatherGrid(
                nx = floor(ra * sin(theta) + ORIGIN_X + 0.5).toInt(),
                ny = floor(radius(ORIGIN_LAT) - ra * cos(theta) + ORIGIN_Y + 0.5).toInt()
            )
        }
    }
}
