package com.youngs.picview.domain.weather

import com.youngs.picview.data.model.WeatherItem
import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.light.SunTimes
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 예보 한 시각의 하늘과 강수확률. */
data class HourSky(val sky: SkyState, val rainChance: Int? = null)

/**
 * 한 지역의 단기예보(오늘부터 사흘 뒤까지).
 *
 * 예보는 시·군 한가운데 한 점의 것입니다. 그래서 다른 지역의 코스에는
 * 붙이지 않습니다([on] 이 지역을 확인합니다).
 *
 * @param isLoaded 예보를 물어봤는지. 물어봤는데 비었으면 "못 불러왔다"고 말하고,
 *                 아직이면 아무 말도 하지 않습니다.
 */
class Forecast private constructor(
    val regionKey: String,
    private val days: Map<LocalDate, DayForecast>,
    val isLoaded: Boolean
) {
    val isEmpty: Boolean get() = days.isEmpty()

    /** [regionKey] 의 [date] 예보. 모르면 null 입니다. */
    fun on(date: LocalDate, regionKey: String?): DayForecast? =
        days[date]?.takeIf { regionKey == this.regionKey }

    companion object {
        /** 아직 물어보지 않은 상태. */
        val NONE = Forecast("", emptyMap(), isLoaded = false)

        private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd")

        /**
         * 지금 받을 수 있는 가장 최근 발표의 날짜와 시각.
         *
         * 02시부터 세 시간마다 발표하고, 십여 분 뒤에 올라옵니다.
         */
        fun latestRelease(now: LocalDateTime): Pair<String, String> {
            val ready = now.minusMinutes(RELEASE_DELAY)
            val at = ready.minusHours(((ready.hour + 1) % 3).toLong())
            return at.format(DATE) to "%02d00".format(at.hour)
        }

        private const val RELEASE_DELAY = 15L

        /**
         * @param items 단기예보 응답. 여러 발표를 이어 붙였으면 **뒤의 것이 이깁니다.**
         */
        fun parse(regionKey: String, items: List<WeatherItem>): Forecast {
            val values = mutableMapOf<Pair<LocalDate, Int>, MutableMap<String, String>>()
            items.forEach { item ->
                val date = item.fcstDate
                    ?.let { runCatching { LocalDate.parse(it, DATE) }.getOrNull() } ?: return@forEach
                val hour = item.fcstTime?.take(2)?.toIntOrNull()?.takeIf { it in 0..23 }
                    ?: return@forEach
                val value = item.fcstValue ?: return@forEach
                values.getOrPut(date to hour) { mutableMapOf() }[item.category.orEmpty()] = value
            }

            val days = mutableMapOf<LocalDate, MutableMap<Int, HourSky>>()
            values.forEach { (at, value) ->
                val sky = SkyState.of(value["PTY"], value["SKY"]) ?: return@forEach
                days.getOrPut(at.first) { mutableMapOf() }[at.second] =
                    HourSky(sky, value["POP"]?.toIntOrNull())
            }
            return Forecast(regionKey, days.mapValues { DayForecast(it.value) }, isLoaded = true)
        }
    }
}

/**
 * 하루의 시간별 하늘.
 *
 * 먼 날은 세 시간 간격으로만 옵니다. 그 사이는 앞 시각의 값을 이어 쓰고,
 * 그보다 멀면 모르는 것으로 둡니다.
 */
data class DayForecast(private val hours: Map<Int, HourSky>) {

    fun at(time: LocalTime): HourSky? = at(time.hour)

    private fun at(hour: Int): HourSky? =
        (0 until STEP_HOURS).firstNotNullOfOrNull { hours[hour - it] }

    /** 머무는 동안 한 번이라도 비가 오면 비를, 눈이 오면 눈을, 아니면 닿는 시각의 하늘을 봅니다. */
    fun during(from: LocalTime, to: LocalTime): HourSky? {
        val stay = known(from, to).map { it.second }
        return stay.firstOrNull { it.sky.isWet }
            ?: stay.firstOrNull { it.sky.falls }
            ?: stay.firstOrNull()
    }

    private fun known(from: LocalTime, to: LocalTime): List<Pair<Int, HourSky>> =
        hoursBetween(from, to).mapNotNull { hour -> at(hour)?.let { hour to it } }

    /** 17:00 에 끝나면 16시대까지입니다. */
    private fun hoursBetween(from: LocalTime, to: LocalTime): IntRange {
        val last = if (to.minute == 0 && to.hour > from.hour) to.hour - 1 else to.hour
        return from.hour..maxOf(from.hour, last)
    }

    /**
     * 코스 시간의 하늘 한 줄. "15시부터 비 예보(60%) · 노을은 기대하기 어려워요"
     *
     * 비나 눈이 먼저고, 그다음이 흐림입니다. 하루를 평균 내지 않고 **언제부터
     * 언제까지**를 말합니다. 그래야 언제 나설지 정할 수 있습니다.
     *
     * @return 이 시간의 예보를 모르면 null
     */
    fun summary(from: LocalTime, to: LocalTime, sun: SunTimes): String? {
        val known = known(from, to)
        if (known.isEmpty()) return null

        val falling = known.filter { it.second.sky.falls }
        val cloudy = known.filter { it.second.sky == SkyState.CLOUDY }
        val sky = when {
            falling.isNotEmpty() -> {
                val kinds = falling.map { it.second.sky.fallName }.distinct()
                val name = kinds.singleOrNull() ?: "비나 눈"
                val chance = falling.mapNotNull { it.second.rainChance }.maxOrNull()
                    ?.takeIf { it > 0 }?.let { "($it%)" }.orEmpty()
                span(known, falling) + "$name 예보$chance"
            }
            cloudy.isNotEmpty() -> span(known, cloudy) + "흐려요"
            known.any { it.second.sky == SkyState.PARTLY } -> "구름 사이로 해가 드는 날이에요"
            else -> "맑은 날이에요"
        }
        return listOfNotNull(sky, goldenNote(from, to, sun)).joinToString(" · ")
    }

    /** "15시부터 " · "12시까지 " · "13~15시 " · "내내 ". */
    private fun span(
        all: List<Pair<Int, HourSky>>, part: List<Pair<Int, HourSky>>
    ): String {
        val first = part.first().first
        val last = part.last().first
        val fromStart = first == all.first().first
        val toEnd = last == all.last().first
        val broken = part.size < last - first + 1
        return when {
            broken -> "${first}~${last + 1}시 사이 "
            fromStart && toEnd -> "내내 "
            toEnd -> "${first}시부터 "
            fromStart -> "${last + 1}시까지 "
            else -> "${first}~${last + 1}시 "
        }
    }

    /** 코스 안에 든 골든아워가 가려지는지. 가려지지 않으면 말하지 않습니다. */
    private fun goldenNote(from: LocalTime, to: LocalTime, sun: SunTimes): String? {
        val hidden = sun.upcomingGoldenWindows(LocalTime.MIN)
            .filter { it.peak >= from && it.start < to }
            .filter { hidesSun(it.start, it.end) }
            .map { it.phase }
        return when {
            LightPhase.SUNSET in hidden && LightPhase.SUNRISE in hidden ->
                "해돋이와 노을은 기대하기 어려워요"
            LightPhase.SUNSET in hidden -> "노을은 기대하기 어려워요"
            LightPhase.SUNRISE in hidden -> "해돋이는 기대하기 어려워요"
            else -> null
        }
    }

    /** 이 시간대 내내 해가 가려지는지. 모르면 가려진다고 하지 않습니다. */
    fun hidesSun(from: LocalTime, to: LocalTime): Boolean =
        known(from, to).let { it.isNotEmpty() && it.all { hour -> hour.second.sky.hidesSun } }

    private companion object {
        const val STEP_HOURS = 3
    }
}
