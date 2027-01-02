package com.youngs.picview.domain.season

import androidx.annotation.DrawableRes
import com.youngs.picview.R
import com.youngs.picview.domain.region.ContentImage
import com.youngs.picview.domain.region.Region
import com.youngs.picview.domain.region.RegionPacks
import java.time.LocalDate
import java.time.MonthDay
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** 사계절 구분. */
enum class Season(
    val label: String,
    val emoji: String,
    val months: Set<Int>,
    @DrawableRes val photoRes: Int
) {
    SPRING("봄", "🌸", setOf(3, 4, 5), R.drawable.season_spring),
    SUMMER("여름", "🌿", setOf(6, 7, 8), R.drawable.season_summer),
    AUTUMN("가을", "🍁", setOf(9, 10, 11), R.drawable.season_autumn),
    WINTER("겨울", "❄️", setOf(12, 1, 2), R.drawable.season_winter);

    /**
     * 이 계절을 골랐을 때 달력이 펴야 하는 달.
     *
     * 다른 계절이면 **다가오는 그 계절의 첫 달**로 넘어가되, 지금이 그
     * 계절 안이면 이번 달을 폅니다. 8월에 여름을 열었는데 6월이 나오면
     * 절정 점을 보러 두 번을 더 넘겨야 합니다.
     */
    fun monthToShow(now: YearMonth): YearMonth {
        if (now.monthValue in months) return now
        // 다가오는 쪽으로 넘깁니다. 9월에 겨울을 고르면 지난 1월이 아니라
        // 오는 12월이어야 히어로의 D-day(쌍화차 거리 D-78)와 달력이 같은
        // 달을 가리킵니다. 같은 해 1월로 가면 열 달 전 달력이 펴집니다.
        var month = now
        repeat(12) {
            month = month.plusMonths(1)
            if (month.monthValue in months) return month
        }
        return YearMonth.of(now.year, months.min())
    }

    companion object {
        fun of(date: LocalDate): Season =
            entries.first { date.monthValue in it.months }

        fun now(): Season = of(LocalDate.now())
    }
}

/**
 * 촬영 적기 하나. 내용은 지역 팩에 있습니다.
 *
 * 원래 이 화면은 관광공사 행사정보(searchFestival2)로 만들 계획이었습니다.
 * 그런데 실제로 조회해 보니 **정읍의 2026년 등록 축제가 0건**이고
 * (전북 전체도 0건), 2025년에도 정읍사문화제 하나뿐이었습니다.
 * 축제 목록으로는 화면이 비어 버립니다.
 *
 * 그래서 축제 대신 **피사체의 절정 시기**를 기준으로 바꿨습니다.
 * 출사에서는 "축제가 언제인가"보다 "단풍이 언제 절정인가"가 훨씬 중요하고,
 * 이쪽이 이 앱의 정체성에도 맞습니다. (스펙 §13 아이디어 A)
 *
 * 절정 시기는 해마다 기후로 며칠씩 밀리므로 범위로 잡고,
 * 화면에서는 D-day 와 함께 "평년 기준"임을 밝힙니다.
 */
data class SeasonHighlight(
    val id: String,
    /** 관광공사 목록에서 이 스팟을 찾을 때 쓰는 이름 조각. */
    val spotKeyword: String,
    val title: String,
    val subject: String,
    /** 절정 시작·종료 (연도 무관) */
    val peakStart: MonthDay,
    val peakEnd: MonthDay,
    val emoji: String,
    /** 그 시기에 어떻게 찍는지. */
    val tip: String,
    /**
     * 그 절정을 보여 주는 관광공사 실사진.
     *
     * 전용 사진이 없는 절정(벚꽃·설경)은 같은 계절의 사진으로 대신합니다.
     * 그림으로 흉내 내지 않습니다 — 언제 가야 이 장면인지를 말하는 카드라
     * 실제로 그렇게 보이는 사진이라야 약속이 됩니다.
     */
    val photo: ContentImage? = null
) {
    val season: Season get() = Season.entries.first { peakStart.monthValue in it.months }

    /** 전용 사진이 없으면 계절 사진. */
    val photoOrSeason: ContentImage get() = photo ?: ContentImage(season.photoRes)

    /** 올해(또는 내년) 기준 절정 시작일. 이미 지났으면 내년 날짜를 돌려줍니다. */
    fun nextPeakStart(today: LocalDate = LocalDate.now()): LocalDate {
        val thisYear = peakStart.atYear(today.year)
        val end = peakEndDate(today.year)
        return if (end >= today) thisYear else peakStart.atYear(today.year + 1)
    }

    private fun peakEndDate(year: Int): LocalDate {
        val start = peakStart.atYear(year)
        val end = peakEnd.atYear(year)
        // 12월 → 2월처럼 해를 넘기는 구간 처리
        return if (end < start) peakEnd.atYear(year + 1) else end
    }

    /** 지금 절정 기간 안인지. */
    fun isPeakNow(today: LocalDate = LocalDate.now()): Boolean {
        val year = today.year
        val start = peakStart.atYear(year)
        val end = peakEndDate(year)
        if (today in start..end) return true
        // 해를 넘긴 구간(겨울)은 작년 시작분도 확인
        val prevStart = peakStart.atYear(year - 1)
        val prevEnd = peakEndDate(year - 1)
        return today in prevStart..prevEnd
    }

    /** 절정까지 남은 일수. 이미 절정이면 0. */
    fun daysUntilPeak(today: LocalDate = LocalDate.now()): Long =
        if (isPeakNow(today)) 0
        else ChronoUnit.DAYS.between(today, nextPeakStart(today))
}

object SeasonHighlights {

    /**
     * 이 지역의 절정 시기.
     *
     * 지역 팩에 직접 정리한 지역만 있습니다. 벚꽃·단풍은 남북으로 몇 주씩
     * 차이 나므로 정읍의 날짜를 다른 지역에 빌려주지 않습니다.
     */
    fun forRegion(region: Region): List<SeasonHighlight> =
        RegionPacks.of(region)?.highlights.orEmpty()

    fun of(season: Season, from: List<SeasonHighlight>): List<SeasonHighlight> =
        from.filter { it.season == season }.sortedBy { it.peakStart }

    /** 지금 절정이거나 가장 가까운 것. 홈·캘린더 헤드라인에 씁니다. */
    fun upcoming(
        today: LocalDate = LocalDate.now(),
        limit: Int = 3,
        from: List<SeasonHighlight>
    ): List<SeasonHighlight> =
        from.sortedWith(
            compareByDescending<SeasonHighlight> { it.isPeakNow(today) }
                .thenBy { it.daysUntilPeak(today) }
        ).take(limit)
}
