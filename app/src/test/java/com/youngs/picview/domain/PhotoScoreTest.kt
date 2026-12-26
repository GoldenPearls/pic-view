package com.youngs.picview.domain

import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.score.FactorKind
import com.youngs.picview.domain.score.PhotoScoreEngine
import com.youngs.picview.domain.score.PhotoSubject
import com.youngs.picview.ui.model.SpotItem
import com.youngs.picview.ui.model.SpotScoreContext
import com.youngs.picview.ui.model.byRecommendation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 이용 시설이 풍경 명소를 앞서지 않는지 확인합니다. 분류 코드는 관광공사 실제 값입니다. */
class PhotoScoreTest {

    private fun spot(title: String, type: String, code: String, image: String = "") =
        SpotItem("1", type, title, "", "", image, mapx = "", mapy = "", classCode = code)

    private fun evaluate(spot: SpotItem, phase: LightPhase) = PhotoScoreEngine.evaluate(
        SpotScoreContext(
            spot = spot, currentTemp = 15.0,
            isGoldenHour = phase == LightPhase.SUNRISE || phase == LightPhase.SUNSET,
            isRaining = false, userDistance = 0.0, direction = "WEST", phase = phase
        )
    )

    private val beach = spot("협재해수욕장", "12", "NA020900")
    private val palace = spot("창덕궁", "12", "HS010100")
    private val golf = spot("라온골프클럽", "28", "LS010400")
    private val camping = spot("돌하르방캠핑장", "28", "AC050100")
    private val library = spot("정독도서관", "14", "VE090300")

    @Test
    fun `어느 시간대에도 골프장 캠핑장 도서관이 해변과 궁을 앞서지 않는다`() {
        for (phase in LightPhase.entries) {
            val worstSight = listOf(beach, palace).minOf { evaluate(it, phase).total }
            val bestFacility = listOf(golf, camping, library).maxOf { evaluate(it, phase).total }
            assertTrue("$phase: $worstSight <= $bestFacility", worstSight > bestFacility)
        }
    }

    @Test
    fun `빛 점수는 지금 시각을 본다`() {
        fun light(phase: LightPhase) =
            evaluate(golf, phase).factors.first { it.kind == FactorKind.LIGHT }.earned
        assertTrue(light(LightPhase.AFTERNOON) > light(LightPhase.MORNING))
        assertTrue(light(LightPhase.MORNING) > light(LightPhase.NIGHT))
    }

    @Test
    fun `눈은 비처럼 깎지 않는다`() {
        fun total(spot: SpotItem, snow: Boolean) = PhotoScoreEngine.evaluate(
            SpotScoreContext(
                spot = spot, currentTemp = -7.0, isGoldenHour = false,
                isRaining = true, isSnowing = snow, userDistance = 0.0,
                direction = "EAST", phase = LightPhase.MORNING
            )
        ).total
        val center = spot("내장산 탐방안내소", "14", "VE120300")
        val mountain = spot("내장산국립공원", "12", "NA040100")
        assertTrue(total(mountain, snow = true) > total(center, snow = true))
        assertTrue(total(mountain, snow = true) > total(mountain, snow = false))
    }

    @Test
    fun `세부 분류가 없으면 큰 분류로 어림한다`() {
        assertEquals(20.0, PhotoSubject.of("", "12").score, 0.0)
        assertEquals(20.0, PhotoSubject.of(null, "12").score, 0.0)
        assertEquals(30.0, PhotoSubject.of("NA999999", "12").score, 0.0)
    }

    @Test
    fun `동점이면 사진 있는 곳이 먼저`() {
        val plain = spot("가", "12", "NA010100")
        val photo = spot("나", "12", "NA010100", image = "http://x")
        assertEquals(listOf("나", "가"), listOf(plain, photo).byRecommendation().map { it.title })
    }
}
