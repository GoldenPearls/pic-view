package com.youngs.picview.domain

import com.youngs.picview.data.model.WeatherItem
import com.youngs.picview.domain.course.CoursePlanner
import com.youngs.picview.domain.course.CourseRequest
import com.youngs.picview.domain.course.ShootingCourse
import com.youngs.picview.domain.course.Subject
import com.youngs.picview.domain.course.TemplateNarrator
import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.domain.weather.DayForecast
import com.youngs.picview.domain.weather.Forecast
import com.youngs.picview.domain.weather.HourSky
import com.youngs.picview.domain.weather.SkyState
import com.youngs.picview.ui.model.SpotItem
import com.youngs.picview.util.TravelMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** 하늘 예보를 읽고, 그 하늘에 맞춰 코스를 짜는지. */
class WeatherCourseTest {

    @Before
    fun loadPacks() = TestPacks.install()

    private fun time(hour: Int, minute: Int = 0) = LocalTime.of(hour, minute)

    private fun day(vararg spans: Pair<IntRange, SkyState>) = DayForecast(
        spans.flatMap { (hours, sky) -> hours.map { it to HourSky(sky, if (sky.falls) 60 else 0) } }
            .toMap()
    )

    // 겨울 정읍. 골든아워 16:27~17:27
    private val sun = SunTimes(time(7, 40), time(17, 27), time(12, 34))

    private fun spot(id: String, title: String, type: String, code: String, step: Int, score: Int) =
        SpotItem(
            contentId = id, contentTypeId = type, title = title, addr1 = "강원특별자치도 어딘가",
            tip = "", imageUrl = "https://example.com/a.jpg", mapx = (127.0 + step * 0.01).toString(), mapy = "37.0",
            classCode = code, regionKey = "51-1"
        ).apply { this.score = score }

    private val spots = listOf(
        spot("w1", "바람언덕", "12", "NA050000", 0, 95),
        spot("w2", "너른들", "12", "NA050000", 1, 94),
        spot("w3", "별빛마루", "12", "NA050000", 2, 93),
        spot("v1", "물안골계곡", "12", "NA010400", 8, 60),
        spot("v2", "안개폭포", "12", "NA010300", 9, 59),
        spot("m1", "고을박물관", "14", "VE070000", 3, 50),
        spot("m2", "빛미술관", "14", "VE070000", 4, 49),
        spot("f1", "국밥집", "39", "FD010000", 1, 99)
    )

    private fun request(
        weather: DayForecast?, from: LocalTime = time(9), to: LocalTime = time(18),
        subjects: Set<Subject> = setOf(Subject.LANDSCAPE), max: Int = 5
    ) = CourseRequest(from, to, TravelMode.CAR, subjects, max, weather = weather)

    private fun plan(request: CourseRequest, from: List<SpotItem> = spots) =
        CoursePlanner.plan(from, sun, request)

    private fun ShootingCourse.ids() = stops.map { it.spot.contentId }

    // ─────────────── 예보 읽기 ───────────────

    private fun item(date: String, hour: Int, category: String, value: String) = WeatherItem(
        category = category, fcstDate = date, fcstTime = "%02d00".format(hour), fcstValue = value
    )

    @Test
    fun `날짜와 시각별로 하늘과 강수확률을 읽는다`() {
        val forecast = Forecast.parse(
            "52-180",
            listOf(
                item("20261231", 9, "SKY", "4"), item("20261231", 9, "PTY", "0"),
                item("20261231", 9, "POP", "30"), item("20261231", 9, "TMP", "3"),
                item("20261231", 15, "SKY", "4"), item("20261231", 15, "PTY", "1"),
                item("20261231", 15, "POP", "60")
            )
        )
        val day = forecast.on(LocalDate.of(2026, 12, 31), "52-180")!!
        assertEquals(HourSky(SkyState.CLOUDY, 30), day.at(time(9, 40)))
        assertEquals(HourSky(SkyState.RAIN, 60), day.at(time(15)))
        assertNull(forecast.on(LocalDate.of(2027, 1, 5), "52-180"))
        assertNull("다른 지역에는 붙이지 않는다", forecast.on(LocalDate.of(2026, 12, 31), "51-1"))
    }

    @Test
    fun `나중 발표가 앞 발표를 덮는다`() {
        val old = listOf(item("20261231", 15, "SKY", "4"), item("20261231", 15, "PTY", "1"))
        val new = listOf(item("20261231", 15, "SKY", "4"), item("20261231", 15, "PTY", "0"))
        val day = Forecast.parse("a", old + new).on(LocalDate.of(2026, 12, 31), "a")!!
        assertEquals(SkyState.CLOUDY, day.at(time(15))?.sky)
    }

    @Test
    fun `먼 날은 세 시간 간격이라 사이를 잇고 그 너머는 모른다`() {
        val day = DayForecast(mapOf(12 to HourSky(SkyState.CLEAR), 15 to HourSky(SkyState.RAIN)))
        assertEquals(SkyState.CLEAR, day.at(time(14, 59))?.sky)
        assertEquals(SkyState.RAIN, day.at(time(17))?.sky)
        assertNull(day.at(time(18)))
        assertNull(day.at(time(11)))
    }

    @Test
    fun `머무는 동안 눈이 비로 바뀌면 비로 본다`() {
        val day = day(11..11 to SkyState.SNOW, 12..12 to SkyState.SLEET)
        assertEquals(SkyState.SLEET, day.during(time(11, 30), time(12, 40))?.sky)
        assertEquals(SkyState.SNOW, day.during(time(11), time(12))?.sky)
    }

    @Test
    fun `가장 최근 발표 시각을 고른다`() {
        fun at(hour: Int, minute: Int) =
            Forecast.latestRelease(LocalDateTime.of(2027, 1, 1, hour, minute))
        assertEquals("20270101" to "0200", at(2, 15))
        assertEquals("20261231" to "2300", at(2, 14))
        assertEquals("20261231" to "2300", at(0, 5))
        assertEquals("20270101" to "1700", at(20, 5))
        assertEquals("20270101" to "2000", at(20, 15))
        assertEquals("20270101" to "2300", at(23, 59))
    }

    // ─────────────── 한 줄 ───────────────

    private fun line(day: DayForecast, from: Int = 9, to: Int = 18) =
        day.summary(time(from), time(to), sun)

    @Test
    fun `언제부터 비가 오는지와 노을을 말한다`() {
        assertEquals(
            "15시부터 비 예보(60%) · 노을은 기대하기 어려워요",
            line(day(0..14 to SkyState.CLOUDY, 15..23 to SkyState.RAIN))
        )
        assertEquals("16시부터 흐려요 · 노을은 기대하기 어려워요",
            line(day(0..15 to SkyState.CLEAR, 16..23 to SkyState.CLOUDY)))
        assertEquals("12시까지 비 예보(60%)",
            line(day(0..11 to SkyState.RAIN, 12..23 to SkyState.CLEAR)))
        assertEquals("내내 눈 예보(60%)", line(day(0..23 to SkyState.SNOW), 10, 15))
        assertEquals("맑은 날이에요", line(day(0..23 to SkyState.CLEAR)))
        assertEquals(
            "10~15시 사이 비나 눈 예보(60%)",
            line(day(0..9 to SkyState.CLEAR, 10..10 to SkyState.RAIN,
                11..13 to SkyState.CLEAR, 14..14 to SkyState.SNOW, 15..23 to SkyState.CLEAR))
        )
        assertNull("모르는 시간은 말하지 않는다", line(day(0..0 to SkyState.CLEAR)))
    }

    // ─────────────── 코스 ───────────────

    @Test
    fun `맑으면 예보가 없을 때와 같은 코스다`() {
        val plain = plan(request(null))
        val clear = plan(request(day(0..23 to SkyState.CLEAR)))
        assertEquals(plain.ids(), clear.ids())
        assertEquals(plain.stops.map { it.reason }, clear.stops.map { it.note })
        assertTrue(plain.goldenStops.isNotEmpty())
    }

    @Test
    fun `비 오는 시간에는 실내를 넣고 밖은 비가 오기 전에 간다`() {
        val course = plan(request(day(0..12 to SkyState.CLEAR, 13..23 to SkyState.RAIN)))
        val museums = course.stops.filter { it.spot.contentTypeId == "14" }
        assertTrue(museums.isNotEmpty())
        museums.forEach { assertTrue(it.sky!!.sky.isWet); assertTrue("실내" in it.note) }
        assertTrue(course.stops.first().spot.contentTypeId == "12")
        assertFalse("고르지 않은 맛집은 얹지 않는다", "f1" in course.ids())
        assertTrue(course.goldenStops.isEmpty())
        assertTrue(course.stops.none { it.isHighlight })
    }

    @Test
    fun `비 오는 저녁에 문 닫은 전시관으로 보내지 않는다`() {
        val course = plan(request(day(0..23 to SkyState.RAIN), time(17, 30), time(22)))
        assertTrue(course.stops.isNotEmpty())
        assertTrue(course.stops.none { it.spot.contentTypeId == "14" })
    }

    @Test
    fun `흐린 낮에는 숲과 물이 먼저다`() {
        val cloudy = plan(request(day(0..23 to SkyState.CLOUDY), max = 2))
        assertEquals(setOf("v1", "v2"), cloudy.ids().toSet())
        assertEquals("같은 설명이 되풀이되지 않는다", 2, plan(
            request(day(0..23 to SkyState.CLOUDY), max = 2),
            spots + spot("g1", "들꽃정원", "12", "NA040700", 0, 99)
        ).stops.map { it.note }.toSet().size)
        assertEquals("사진이 없으면 앞세우지 않는다", listOf("w1"), plan(
            request(day(0..23 to SkyState.CLOUDY), max = 1),
            spots.map { spot ->
                if (spot.contentId.startsWith("v")) spot.copy(imageUrl = "").apply { score = spot.score }
                else spot
            }
        ).ids())
        assertNotEquals(setOf("v1", "v2"), plan(request(null), spots).ids().take(2).toSet())
    }

    @Test
    fun `흐린 저녁을 골든아워라고 부르지 않는다`() = runBlocking {
        val course = plan(request(day(0..23 to SkyState.CLOUDY), time(14), time(19)))
        val dusk = course.stops.filter { it.phase == LightPhase.SUNSET }
        assertTrue(dusk.isNotEmpty())
        dusk.forEach { assertEquals("해 질 무렵", it.phaseLabel) }
        assertTrue("골든아워" !in TemplateNarrator.narrate(course))
        assertTrue(course.stops.none { "해질 무렵 색" in it.note })
    }

    @Test
    fun `직접 고른 곳은 비가 와도 빠지지 않는다`() {
        val picks = spots.filter { it.contentId in setOf("w1", "w2", "v1", "m1") }
        listOf(null, SkyState.RAIN, SkyState.CLOUDY, SkyState.SNOW).forEach { sky ->
            val weather = sky?.let { day(0..23 to it) }
            val course = plan(request(weather, subjects = emptySet()), picks)
            assertEquals("$sky", picks.map { it.contentId }.toSet(), course.ids().toSet())
        }
    }

    @Test
    fun `하늘 이야기는 저장되는 문구에 남지 않는다`() {
        SkyState.values().forEach { sky ->
            val course = plan(request(day(0..23 to sky)))
            assertTrue(course.stops.none { "예보" in it.reason || "흐린" in it.reason })
            // 예보가 바뀌면 설명도 따라 바뀝니다.
            assertEquals(course.stops.map { it.reason }, course.withWeather(null).stops.map { it.note })
        }
    }

    @Test
    fun `하늘이 어떻든 시각은 겹치지 않는다`() {
        SkyState.values().forEach { sky ->
            (6..20).forEach { hour ->
                val course = plan(request(day(0..23 to sky), time(hour), time(minOf(hour + 6, 23))))
                course.stops.zipWithNext { a, b ->
                    assertTrue("$sky $hour", !a.leaveAt.plusMinutes(b.travelMinutes.toLong()).isAfter(b.arriveAt))
                }
                assertEquals(course.ids().size, course.ids().toSet().size)
            }
        }
    }

    @Test
    fun `비 오는 시간의 한 곳을 바꾸면 다른 실내를 권한다`() {
        val req = request(day(0..23 to SkyState.RAIN), max = 1)
        val course = plan(req)
        val next = CoursePlanner.replaceStop(course, 0, spots, req)!!
        assertEquals(setOf("m1", "m2"), (course.ids() + next.ids()).toSet())
        assertTrue(next.stops.single().sky!!.sky.isWet)
    }
}
