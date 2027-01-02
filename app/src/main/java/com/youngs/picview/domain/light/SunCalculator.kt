package com.youngs.picview.domain.light

import com.youngs.picview.util.LatLng
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * 좌표와 날짜로 일출·일몰·남중·시민박명을 계산합니다(NOAA 근사식, 한국 표준시).
 *
 * 천문연 출몰시각 API 는 정해진 지역 이름으로만 물을 수 있어 전국 시군구를
 * 다 덮지 못하고, 실패하면 앱이 시계만 보고 어림잡아 한겨울 17:51 을
 * "오후"라고 했습니다. 해의 위치는 계산으로 나오는 값이라 네트워크가
 * 필요 없습니다. 천문연 값과의 차이는 1~2분입니다(테스트 참고).
 */
object SunCalculator {

    /** 일출·일몰의 천정각. 대기 굴절과 해의 반지름을 뺀 90.833도. */
    private const val ZENITH_SUNRISE = 90.833
    private const val ZENITH_CIVIL = 96.0
    private const val KST_OFFSET_MIN = 9 * 60

    fun at(point: LatLng, date: LocalDate): SunTimes {
        val g = 2 * PI / date.lengthOfYear() * (date.dayOfYear - 0.5)

        // 균시차(분)와 적위(라디안)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) -
            0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) -
            0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) -
            0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)

        val noon = 720 - 4 * point.lng - eqTime + KST_OFFSET_MIN

        /** 남중에서 해가 [zenith] 에 닿기까지의 분. 한국 위도에서는 언제나 값이 있습니다. */
        fun halfDay(zenith: Double): Double {
            val lat = Math.toRadians(point.lat)
            val cosHour = cos(Math.toRadians(zenith)) / (cos(lat) * cos(decl)) - tan(lat) * tan(decl)
            return 4 * Math.toDegrees(acos(cosHour.coerceIn(-1.0, 1.0)))
        }

        val day = halfDay(ZENITH_SUNRISE)
        val civil = halfDay(ZENITH_CIVIL)
        return SunTimes(
            sunrise = toTime(noon - day),
            sunset = toTime(noon + day),
            meridian = toTime(noon),
            civilDawn = toTime(noon - civil),
            civilDusk = toTime(noon + civil)
        )
    }

    private fun toTime(minutes: Double): LocalTime =
        LocalTime.MIDNIGHT.plusMinutes(minutes.roundToInt().toLong())
}
