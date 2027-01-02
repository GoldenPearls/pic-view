package com.youngs.picview.domain.light

import java.time.Duration
import java.time.LocalTime

/** 어떤 빛 구간이 오늘 몇 시부터 몇 시까지인지. */
data class PhaseWindow(val start: LocalTime, val end: LocalTime)

/** 빛이 맞는 때가 지금인지, 오늘 남았는지, 내일로 넘어갔는지. */
enum class BestDay { NOW, TODAY, TOMORROW }

/** 그 장소에 갈 때. [minutesAway] 는 지금부터 시작까지, 지금이면 0 입니다. */
data class BestTime(val day: BestDay, val start: LocalTime, val end: LocalTime, val minutesAway: Long)

/**
 * [phase] 의 시작과 끝. 해가 뜨고 지는 시각을 모르면 null.
 *
 * 경계는 [SunTimes.phaseAt] 과 같습니다. 예전에는 홈·탐색이 저마다 어림한
 * 시각(일몰 40분 전)을, 상세는 황금시간(일몰 60분 전)을 써서 같은 장소가
 * 화면마다 다른 시각으로 나왔습니다. 이제 셋 다 이 함수만 봅니다.
 */
fun SunTimes.windowOf(phase: LightPhase): PhaseWindow? {
    val rise = sunrise ?: return null
    val set = sunset ?: return null
    val noon = solarNoon ?: return null
    val dawn = civilDawn ?: rise.minusMinutes(SunTimes.BLUE_MIN)
    val dusk = civilDusk ?: set.plusMinutes(SunTimes.BLUE_MIN)
    val morningGoldenEnd = rise.plusMinutes(SunTimes.GOLDEN_MORNING)
    val eveningGoldenStart = set.minusMinutes(SunTimes.GOLDEN_EVENING)
    val middayStart = noon.minusMinutes(SunTimes.MIDDAY_MIN)
    val middayEnd = noon.plusMinutes(SunTimes.MIDDAY_MIN)

    return when (phase) {
        LightPhase.BLUE_DAWN -> PhaseWindow(dawn, rise)
        LightPhase.SUNRISE -> PhaseWindow(rise, morningGoldenEnd)
        LightPhase.MORNING -> PhaseWindow(morningGoldenEnd, middayStart)
        LightPhase.MIDDAY -> PhaseWindow(middayStart, middayEnd)
        LightPhase.AFTERNOON -> PhaseWindow(middayEnd, eveningGoldenStart)
        LightPhase.SUNSET -> PhaseWindow(eveningGoldenStart, set)
        LightPhase.BLUE_DUSK -> PhaseWindow(set, dusk)
        // 밤은 새벽까지지만 "몇 시에 가나"에는 초저녁 두 시간이면 충분합니다.
        LightPhase.NIGHT -> PhaseWindow(dusk, dusk.plusMinutes(NIGHT_MIN))
    }
}

/** [phase] 가 맞는 다음 때. 오늘 것이 끝났으면 내일 같은 시각으로 넘깁니다. */
fun SunTimes.nextBestTime(phase: LightPhase, now: LocalTime = LocalTime.now()): BestTime? {
    val window = windowOf(phase) ?: return null
    val away = Duration.between(now, window.start).toMinutes()
    return when {
        now < window.start -> BestTime(BestDay.TODAY, window.start, window.end, away)
        now < window.end -> BestTime(BestDay.NOW, window.start, window.end, 0)
        else -> BestTime(BestDay.TOMORROW, window.start, window.end, away + 24 * 60)
    }
}

private const val NIGHT_MIN = 120L
