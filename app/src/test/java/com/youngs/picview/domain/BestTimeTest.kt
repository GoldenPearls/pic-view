package com.youngs.picview.domain

import com.youngs.picview.domain.light.BestDay
import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.light.PhaseWindow
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.domain.light.nextBestTime
import com.youngs.picview.domain.light.windowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class BestTimeTest {

    private val winter = SunTimes(
        sunrise = LocalTime.of(7, 40), sunset = LocalTime.of(17, 26),
        civilDawn = LocalTime.of(7, 12), civilDusk = LocalTime.of(17, 54)
    )

    @Test
    fun `모든 구간의 한가운데는 phaseAt 도 같은 구간으로 봅니다`() {
        LightPhase.entries.forEach { phase ->
            val w = winter.windowOf(phase)!!
            val middle = w.start.plusSeconds(java.time.Duration.between(w.start, w.end).seconds / 2)
            assertEquals(phase, winter.phaseAt(middle))
        }
    }

    @Test
    fun `일몰 황금시간은 해 지기 한 시간 전부터입니다`() {
        assertEquals(
            PhaseWindow(LocalTime.of(16, 26), LocalTime.of(17, 26)), winter.windowOf(LightPhase.SUNSET)
        )
    }

    @Test
    fun `남았으면 오늘, 한창이면 지금, 끝났으면 내일입니다`() {
        val before = winter.nextBestTime(LightPhase.SUNSET, LocalTime.of(15, 26))!!
        assertEquals(BestDay.TODAY, before.day)
        assertEquals(60L, before.minutesAway)

        val during = winter.nextBestTime(LightPhase.SUNSET, LocalTime.of(17, 0))!!
        assertEquals(BestDay.NOW, during.day)
        assertEquals(0L, during.minutesAway)

        val after = winter.nextBestTime(LightPhase.SUNSET, LocalTime.of(17, 26))!!
        assertEquals(BestDay.TOMORROW, after.day)
        assertEquals(23 * 60L, after.minutesAway)
    }

    @Test
    fun `해 시각을 모르면 시각을 지어내지 않습니다`() {
        assertNull(SunTimes.EMPTY.nextBestTime(LightPhase.MIDDAY, LocalTime.NOON))
    }
}
