package com.youngs.picview.domain.course

import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.domain.spot.Facing
import com.youngs.picview.domain.spot.SpotFacts
import com.youngs.picview.domain.spot.SpotFactsTable
import com.youngs.picview.domain.weather.DayForecast
import com.youngs.picview.domain.weather.HourSky
import com.youngs.picview.domain.weather.SkyState
import com.youngs.picview.ui.guide.GuideOverlayView
import com.youngs.picview.ui.model.SpotItem
import com.youngs.picview.util.LatLng
import com.youngs.picview.util.TravelMode
import java.time.LocalTime

/** 코스 한 정거장. 언제 도착해 어떤 빛에서 무엇을 찍는지. */
data class CourseStop(
    val spot: SpotItem,
    val facts: SpotFacts,
    val arriveAt: LocalTime,
    val leaveAt: LocalTime,
    val phase: LightPhase,
    /** 직전 스팟에서 여기까지 이동 시간(분). 첫 스팟은 출발지에서 걸리는 시간이고, 모르면 0. */
    val travelMinutes: Int,
    val travelKm: Double,
    /** 왜 이 시각에 여기인지. 빛만 보고 쓴 말이라 저장해도 낡지 않습니다. */
    val reason: String,
    /** 골든아워 앵커로 잡힌 스팟인지. 타임라인에서 강조합니다. */
    val isHighlight: Boolean,
    /** 머무는 동안의 하늘 예보. 모르면 null 이고, 저장하지 않습니다. */
    val sky: HourSky? = null,
    /** 골든아워인데 구름에 가린다는 예보인지. */
    val isGoldenHidden: Boolean = false
) {
    /**
     * 화면에 적는 한 줄. 하늘이 빛을 바꾸는 날에는 하늘을 먼저 말합니다.
     * 비 오는 저녁에 "해질 무렵 색이 깊어져요"라고 할 수는 없습니다.
     */
    val note: String get() = sky?.sky?.let { skyNote(it) } ?: reason

    private fun skyNote(sky: SkyState): String? {
        val indoors = facts.facing == Facing.INDOOR
        return when {
            !sky.hidesSun -> null
            sky.isWet && (indoors || facts.indoorOption) ->
                "비가 와도 실내에서 담을 수 있어요. 여는 시간은 미리 확인해 주세요"
            indoors -> null
            sky.isWet -> "비 예보가 있어요. 젖은 바닥에 비친 모습을 낮게 담아 보세요"
            sky == SkyState.SNOW && facts.guide == GuideOverlayView.GuideType.THIRDS ->
                "눈 예보가 있어요. 짙은 나무나 산을 뒤에 두면 내리는 눈송이가 보여요"
            sky == SkyState.SNOW -> "눈 예보가 있어요. 노출을 한 칸 올리면 눈이 하얗게 담겨요"
            !phase.isDaylight -> null
            else -> SpotFactsTable.overcastNote(spot) ?: when (facts.guide) {
                GuideOverlayView.GuideType.SYMMETRY ->
                    "흐린 하늘 아래에선 그림자 없이 정면이 고르게 담겨요"
                GuideOverlayView.GuideType.THIRDS ->
                    "흐린 날은 하늘을 적게 넣고 가까운 것을 크게 담아 보세요"
                else -> "흐린 날의 부드러운 빛은 사람을 담기 좋아요"
            }
        }
    }

    /**
     * 화면에 적는 빛의 이름. 흐린 저녁을 "일몰 골든아워"라고 부르면
     * 없는 노을을 약속하는 셈이라, 그때는 시간만 말합니다.
     */
    val phaseLabel: String
        get() = when {
            !isGoldenHidden -> phase.label
            phase == LightPhase.SUNRISE -> "해 뜰 무렵"
            else -> "해 질 무렵"
        }
}

/** 완성된 출사 코스. */
data class ShootingCourse(
    val stops: List<CourseStop>,
    val sun: SunTimes,
    val travelMode: TravelMode,
    val totalDistanceKm: Double,
    /** 이 날의 하늘 예보. 모르면 null 입니다. */
    val weather: DayForecast? = null
) {
    val isEmpty: Boolean get() = stops.isEmpty()

    val startTime: LocalTime? get() = stops.firstOrNull()?.arriveAt
    val endTime: LocalTime? get() = stops.lastOrNull()?.leaveAt

    val totalMinutes: Int
        get() {
            val s = startTime ?: return 0
            val e = endTime ?: return 0
            return java.time.Duration.between(s, e).toMinutes().toInt()
        }

    /** 골든아워 빛을 받는 곳. 구름에 가린다는 예보면 세지 않습니다. */
    val goldenStops: List<CourseStop>
        get() = stops.filter { it.phase.isGolden && !it.isGoldenHidden }

    /** 정거장마다 그 시간의 하늘을 붙입니다. 순서와 시각은 바뀌지 않습니다. */
    fun withWeather(day: DayForecast?): ShootingCourse {
        val hidden = sun.upcomingGoldenWindows(LocalTime.MIN)
            .filter { day?.hidesSun(it.start, it.end) == true }
            .map { it.phase }
        return copy(
            weather = day,
            stops = stops.map {
                it.copy(
                    sky = day?.during(it.arriveAt, it.leaveAt),
                    isGoldenHidden = it.phase in hidden
                )
            }
        )
    }

    /**
     * 코스 요약 한 줄. LLM 이 붙기 전에도 화면이 완성돼 보이도록
     * 규칙만으로 만들어 두는 폴백 문구입니다.
     * LLM 이 연결되면 이 문장을 더 자연스러운 표현으로 교체합니다.
     */
    fun fallbackSummary(): String {
        if (isEmpty) return "조건에 맞는 촬영지를 찾지 못했어요"

        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        val duration = buildString {
            if (hours > 0) append("${hours}시간")
            if (minutes > 0) {
                if (hours > 0) append(" ")
                append("${minutes}분")
            }
        }

        val golden = goldenStops.firstOrNull()
        val goldenPart = golden?.let {
            " · ${it.spot.title}에서 ${it.phase.label}"
        }.orEmpty()

        return "${stops.size}곳 · $duration · ${"%.0f".format(totalDistanceKm)}km$goldenPart"
    }
}

/** 코스 생성 조건. 코스 입력 화면의 값이 그대로 들어옵니다. */
data class CourseRequest(
    val startTime: LocalTime,
    val endTime: LocalTime,
    val travelMode: TravelMode,
    /** 담고 싶은 피사체. 비어 있으면 전체. */
    val subjects: Set<Subject> = emptySet(),
    val maxStops: Int = 5,
    /**
     * 인원 구성에 따른 체류 시간 배수.
     *
     * 혼자면 1.0, 가족이면 1.35 처럼 늘어납니다. 여럿이 움직이면 한 곳에
     * 머무는 시간이 길어져 같은 시간에 도는 곳이 줄어듭니다. 배치 규칙 자체는
     * 건드리지 않고 체류 시간에만 곱해, 빛 슬롯 계산은 그대로 둡니다.
     */
    val stayFactor: Double = 1.0,
    /**
     * 출발하는 곳. 있으면 첫 정거장까지 가는 시간을 셉니다.
     * 없으면(위치를 모르거나 너무 멀면) 첫 정거장에서 시작하는 것으로 봅니다.
     */
    val origin: LatLng? = null,
    /** 그날의 하늘 예보. 모르면 null 이고, 그때는 빛만 보고 짭니다. */
    val weather: DayForecast? = null
) {
    companion object {
        /** "지금부터 일몰까지" 같은 기본 반나절 코스. */
        fun halfDayFrom(now: LocalTime, mode: TravelMode = TravelMode.CAR) = CourseRequest(
            startTime = now,
            endTime = now.plusHours(5).coerceAtMost(LocalTime.of(21, 0)),
            travelMode = mode,
            maxStops = 4
        )
    }
}

/**
 * 담고 싶은 피사체.
 * 일반 여행 앱의 "스타일 태그(#맛집 #카페)"를 출사 기준으로 바꾼 축입니다.
 */
enum class Subject(val label: String, val contentTypeIds: Set<String>) {
    LANDSCAPE("풍경", setOf("12", "28")),
    ARCHITECTURE("건축·문화재", setOf("14")),
    FOOD("맛집", setOf("39")),
    NIGHT("야경", setOf("12", "14")),

    // 시안의 스타일 태그를 맞춘 항목들.
    // 관광공사 분류가 12·14·28·39 넷뿐이라 유형이 겹치는 태그가 생기지만,
    // 고른 태그의 합집합으로 후보를 좁히므로 조합에 따라 결과는 달라집니다.
    NATURE("자연", setOf("12")),
    HEALING("힐링", setOf("12", "14")),
    HISTORY("역사", setOf("14")),
    ACTIVITY("체험", setOf("28"))
}
