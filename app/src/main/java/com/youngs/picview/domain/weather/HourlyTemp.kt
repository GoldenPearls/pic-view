package com.youngs.picview.domain.weather

/** 단기예보의 시간대별 기온 한 점. */
data class HourlyTemp(val hour: Int, val tempC: Double)

/**
 * 하늘 상태.
 *
 * 출사에서 맑음·흐림은 취향이 아니라 조건입니다. 맑으면 대비가 세서
 * 한낮 하늘이 하얗게 날아가고, 흐리면 온 하늘이 소프트박스가 되어 인물과
 * 숲의 결이 살아납니다. 그래서 히어로의 빛 보고서 옆에 둡니다.
 *
 * 기상청은 비가 오는지(PTY)와 구름 양(SKY)을 따로 줍니다. 비가 오면 구름
 * 양은 볼 필요가 없으므로 PTY 를 먼저 봅니다.
 */
enum class SkyState(val label: String, val emoji: String) {
    CLEAR("맑음", "☀"),
    PARTLY("구름 조금", "🌤"),
    CLOUDY("흐림", "☁"),
    RAIN("비", "🌧"),
    SLEET("진눈깨비", "🌨"),
    SNOW("눈", "❄"),
    SHOWER("소나기", "🌦");

    /** 비나 눈이 오는지. */
    val falls: Boolean get() = this == RAIN || this == SLEET || this == SNOW || this == SHOWER

    /** 젖는 날인지. 눈은 그 자체가 찍을 거리라 실내로 피하게 하지 않습니다. */
    val isWet: Boolean get() = falls && this != SNOW

    /** 해가 구름에 가려 골든아워의 색이 나오지 않는지. */
    val hidesSun: Boolean get() = falls || this == CLOUDY

    /** 문장에 넣는 이름. "비나 눈 예보" */
    val fallName: String get() = if (this == SLEET) "비나 눈" else label

    companion object {
        /**
         * 모르면 null 입니다. 예전에는 값이 없어도 "맑음"이라고 했습니다.
         *
         * @param pty 강수형태 코드 (0 없음 / 1 비 / 2 비·눈 / 3 눈 / 4 소나기 /
         *            5 빗방울 / 6 빗방울·눈날림 / 7 눈날림)
         * @param sky 하늘상태 코드 (1 맑음 / 3 구름많음 / 4 흐림)
         */
        fun of(pty: String?, sky: String?): SkyState? = when (pty) {
            "1", "5" -> RAIN
            "2", "6" -> SLEET
            "3", "7" -> SNOW
            "4" -> SHOWER
            else -> when (sky) {
                "1" -> CLEAR
                "3" -> PARTLY
                "4" -> CLOUDY
                else -> null
            }
        }
    }
}
