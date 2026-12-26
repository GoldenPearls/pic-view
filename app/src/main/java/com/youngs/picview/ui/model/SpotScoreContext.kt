package com.youngs.picview.ui.model

import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.season.SeasonHighlight

data class SpotScoreContext(
    val spot: SpotItem,
    /** 관측 기온. 못 받았으면 null — 적당한 숫자를 지어내지 않습니다. */
    val currentTemp: Double?,
    val isGoldenHour: Boolean,
    val isRaining: Boolean?, // 현재 비가 오는지 여부. 모르면 null
    /** 눈만 오는지(진눈깨비 제외). [isRaining] 은 이때도 true 입니다. */
    val isSnowing: Boolean = false,
    val userDistance: Double, // 사용자로부터의 거리 (km). 0 이하면 미측정
    val direction: String, // "WEST", "EAST", "NONE"
    /** 지금의 빛 구간. */
    val phase: LightPhase,

    /**
     * 관광공사 목록(수정일순)에서의 순위를 0.0(최신) ~ 1.0(오래됨) 으로 환산한 값.
     * 정보가 최근에 갱신된 곳일수록 실제로 가 볼 만하다고 보고,
     * 같은 카테고리 안에서 점수를 벌어지게 하는 데 씁니다.
     */
    val freshnessRank: Double = 0.5,

    /** 대표 사진이 등록되어 있는지. 사진이 있는 곳이 촬영지로서 검증된 편입니다. */
    val hasPhoto: Boolean = false,

    /** 이 지역의 절정 시기. 정리한 것이 없는 지역은 빈 목록입니다. */
    val seasonHighlights: List<SeasonHighlight> = emptyList()
)
