package com.youngs.picview.domain

import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.light.SunCalculator
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.domain.region.Region
import com.youngs.picview.domain.score.FactorKind
import com.youngs.picview.domain.score.PhotoScoreEngine
import com.youngs.picview.domain.season.SeasonHighlights
import com.youngs.picview.domain.weather.SkyState
import com.youngs.picview.domain.weather.WeatherGrid
import com.youngs.picview.ui.model.SpotItem
import com.youngs.picview.ui.model.SpotScoreContext
import com.youngs.picview.util.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/** 지역이 바뀌어도 날씨·해·점수가 그 지역의 값인지 확인합니다. */
class RegionTest {

    @Before
    fun loadPacks() = TestPacks.install()

    private val jeongeup = Region.JEONGEUP.center!!
    private fun region(sido: String, name: String) = Region("1", "2", sido, name)

    // ───────── 날씨 격자 ─────────

    @Test
    fun `좌표를 기상청 격자로 바꾼다`() {
        assertEquals(WeatherGrid(60, 127), WeatherGrid.of(LatLng(37.5665, 126.9780))) // 서울시청
        assertEquals(WeatherGrid(58, 83), WeatherGrid.of(jeongeup))
    }

    // ───────── 일출·일몰 ─────────

    private fun assertNear(expected: String, actual: LocalTime?) {
        val gap = Duration.between(LocalTime.parse(expected), actual!!).abs().toMinutes()
        assertTrue("$expected 이어야 하는데 $actual", gap <= 2)
    }

    @Test
    fun `해 계산이 앱에 남아 있는 천문연 값과 맞는다`() {
        val winter = SunCalculator.at(jeongeup, LocalDate.of(2026, 12, 16))
        assertNear("07:35", winter.sunrise)
        assertNear("17:21", winter.sunset)

        val summer = SunCalculator.at(jeongeup, LocalDate.of(2026, 8, 27))
        assertNear("06:01", summer.sunrise)
        assertNear("19:07", summer.sunset)

        // 시민박명 실값 05:25, 일출 05:52 (8월 16일)
        val dawn = SunCalculator.at(jeongeup, LocalDate.of(2026, 8, 16))
        assertNear("05:25", dawn.civilDawn)
        assertNear("05:52", dawn.sunrise)
    }

    @Test
    fun `한겨울 해가 진 뒤는 오후가 아니다`() {
        val sun = SunCalculator.at(jeongeup, LocalDate.of(2026, 12, 26))
        assertEquals(LightPhase.BLUE_DUSK, sun.phaseAt(LocalTime.of(17, 51)))
    }

    @Test
    fun `좌표를 몰라도 시계만 보고 나누지 않는다`() {
        assertEquals(LightPhase.NIGHT, SunTimes.EMPTY.phaseAt(LocalTime.of(0, 30)))
        assertEquals(LightPhase.MIDDAY, SunTimes.EMPTY.phaseAt(LocalTime.of(12, 30)))
        // 시각을 지어내지는 않습니다
        assertNull(SunTimes.EMPTY.nextGolden(LocalTime.NOON))
    }

    // ───────── 이름·저장 ─────────

    @Test
    fun `제목용 짧은 이름`() {
        assertEquals("정읍", Region.JEONGEUP.shortName)
        assertEquals("양양", region("강원특별자치도", "양양군").shortName)
        assertEquals("종로구", region("서울특별시", "종로구").shortName)
        assertEquals("서울 중구", region("서울특별시", "중구").shortName)
        assertEquals("청주 상당구", region("충청북도", "청주시 상당구").shortName)
        assertEquals("세종", region("세종특별자치시", "세종특별자치시").shortName)
        assertEquals("경남", region("경상남도", "창원시").sidoShort)
    }

    @Test
    fun `합쳐진 광주 전남`() {
        val sido = "전남광주통합특별시"
        assertEquals("광주·전남", region(sido, "목포시").sidoShort)
        assertEquals("광주 동구", region(sido, "동구").shortName)
        assertEquals("여수", region(sido, "여수시").shortName)
    }

    @Test
    fun `구가 있는 시는 구만 남긴다`() {
        val names = listOf("수원시", "수원시 장안구", "수원시 팔달구", "과천시")
            .map { region("경기도", it) }
        assertEquals(
            listOf("수원시 장안구", "수원시 팔달구", "과천시"),
            Region.withoutParentCities(names).map { it.name }
        )
    }

    @Test
    fun `저장했다 읽어도 같다`() {
        val noCenter = region("강원특별자치도", "강릉시")
        assertEquals(noCenter, Region.decode(noCenter.encode()))
        assertEquals(Region.JEONGEUP, Region.decode(Region.JEONGEUP.encode()))
        assertNull(Region.decode(null))
        assertNull(Region.decode("깨진 값"))
    }

    @Test
    fun `중심은 엉뚱한 좌표 하나에 끌려가지 않는다`() {
        val points = listOf(
            LatLng(37.75, 128.88), LatLng(37.76, 128.90), LatLng(37.77, 128.89), LatLng(33.0, 124.0),
            LatLng(37.74, 128.87)
        )
        assertEquals(LatLng(37.75, 128.88), Region.centerOf(points))
        assertNull(Region.centerOf(emptyList()))
    }

    // ───────── 모르는 것은 모른다고 한다 ─────────

    @Test
    fun `날씨를 못 받으면 맑음이 아니다`() {
        assertNull(SkyState.of(null, null))
        assertNull(SkyState.of("0", null))
        assertEquals(SkyState.CLEAR, SkyState.of("0", "1"))
        assertEquals(SkyState.RAIN, SkyState.of("1", null))
        assertEquals(SkyState.SNOW, SkyState.of("7", "4")) // 눈날림
    }

    private fun context(title: String, temp: Double?, raining: Boolean?, region: Region) =
        SpotScoreContext(
            spot = SpotItem("1", "12", title, "", "", "", mapx = "", mapy = ""),
            currentTemp = temp, isGoldenHour = false, isRaining = raining,
            userDistance = 0.0, direction = "WEST", phase = LightPhase.AFTERNOON,
            seasonHighlights = SeasonHighlights.forRegion(region)
        )

    @Test
    fun `기온과 비를 모르면 좋은 날씨로 치지 않는다`() {
        fun factor(temp: Double?, raining: Boolean?, kind: FactorKind) =
            PhotoScoreEngine.evaluate(context("어느 산", temp, raining, Region.JEONGEUP))
                .factors.first { it.kind == kind }

        val comfort = factor(null, null, FactorKind.COMFORT)
        assertTrue(comfort.earned < factor(20.0, false, FactorKind.COMFORT).earned)
        assertTrue(comfort.reason.contains("받지 못"))

        val weather = factor(null, null, FactorKind.WEATHER)
        assertTrue(weather.earned < factor(20.0, false, FactorKind.WEATHER).earned)
        assertTrue(weather.reason.contains("받지 못"))
    }

    @Test
    fun `정읍의 절정 시기를 다른 지역에 쓰지 않는다`() {
        assertTrue(SeasonHighlights.forRegion(Region.JEONGEUP).isNotEmpty())
        assertTrue(SeasonHighlights.forRegion(region("강원특별자치도", "강릉시")).isEmpty())
        assertNotNull(SeasonHighlights.upcoming(from = TestPacks.jeongeup.highlights).firstOrNull())
    }
}
