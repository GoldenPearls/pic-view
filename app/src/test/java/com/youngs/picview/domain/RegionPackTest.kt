package com.youngs.picview.domain

import com.google.gson.JsonParser
import com.youngs.picview.data.local.LEGACY_REGION_KEY
import com.youngs.picview.domain.frame.FrameThemes
import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.mission.Missions
import com.youngs.picview.domain.palette.ColorPalettes
import com.youngs.picview.domain.region.PlaceRegion
import com.youngs.picview.domain.region.Region
import com.youngs.picview.domain.region.placeRegion
import com.youngs.picview.domain.season.Season
import com.youngs.picview.domain.season.SeasonPicks
import com.youngs.picview.domain.spot.Facing
import com.youngs.picview.domain.spot.ShotPurpose
import com.youngs.picview.domain.spot.SpotFactsTable
import com.youngs.picview.domain.spot.SpotStory
import com.youngs.picview.ui.guide.GuideOverlayView
import com.youngs.picview.ui.model.SpotItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** 지역 팩의 형식과, 팩의 내용이 그 지역 장소에만 쓰이는지 확인합니다. */
class RegionPackTest {

    @Before
    fun loadPacks() = TestPacks.install()

    private fun spot(
        title: String, code: String = "", region: String? = null, addr: String = "",
        id: String = title, image: String = "x"
    ) = SpotItem(
        id, "12", title, addr, "", image, mapx = "", mapy = "",
        classCode = code, regionKey = region
    )

    // ───────── 모든 팩 — 새 지역을 더하면 저절로 검사됩니다 ─────────

    @Test
    fun `모든 팩은 형식이 맞고 그림 파일이 있다`() {
        TestPacks.folders.forEach { folder ->
            val pack = TestPacks.parse(folder)
            assertEquals("폴더 이름과 key 가 같아야 한다", folder.name, pack.key)

            val images = listOfNotNull(pack.cover?.photo?.asset) +
                pack.highlights.mapNotNull { it.photo?.asset } +
                pack.missions.mapNotNull { it.stamp.asset } +
                pack.frames.flatMap { listOfNotNull(it.single?.asset, it.fourCut?.asset) }
            images.forEach { assertTrue("$it 없음", File(TestPacks.assets, it).isFile) }

            pack.frames.forEach {
                assertEquals(it.id, 3, it.swatches.size)
                it.single?.let { a -> assertEquals(it.id, 1, a.windows.size) }
                it.fourCut?.let { a -> assertEquals(it.id, 4, a.windows.size) }
            }
            assertEquals(pack.highlights.size, pack.highlights.distinctBy { it.id }.size)
        }
    }

    @Test
    fun `프레임과 미션의 id 는 팩끼리도 겹치지 않는다`() {
        val packs = TestPacks.folders.map(TestPacks::parse)
        val frames = FrameThemes.COMMON.map { it.id } + packs.flatMap { p -> p.frames.map { it.id } }
        assertEquals(frames.size, frames.toSet().size)
        val missions = Missions.COMMON.map { it.id } + packs.flatMap { p -> p.missions.map { it.id } }
        assertEquals(missions.size, missions.toSet().size)
    }

    // ───────── 정읍은 줄지 않았다 ─────────

    @Test
    fun `정읍 팩에 옮긴 내용이 그대로 있다`() {
        val pack = TestPacks.jeongeup
        assertEquals(Region.JEONGEUP.key, pack.key)
        assertEquals(LEGACY_REGION_KEY, pack.key)
        assertEquals(8, pack.spots.size)
        assertEquals(8, pack.highlights.size)
        // 예전에 꾸민 프레임은 이 이름으로 저장돼 있습니다
        assertEquals(listOf("MAPLE", "SEOWON", "GUJEOLCHO", "SSANGHWA"), pack.frames.map { it.id })
        assertEquals("MAPLE", FrameThemes.forRegion(pack.key).first().id)
        assertEquals("MAPLE", ColorPalettes.forRegion(pack.key).first().id)
        assertNotNull(FrameThemes.find("SSANGHWA"))
        assertEquals(0xFFF6EBDC.toInt(), pack.frames.first().paperColor)
    }

    // ───────── 팩은 그 지역 장소에만 ─────────

    @Test
    fun `팩의 촬영 지식은 정읍 장소에만 쓴다`() {
        val here = spot("피향정", region = "52-180")
        val saved = spot("피향정", addr = "전북특별자치도 정읍시 태인면")
        val elsewhere = spot("피향정", region = "50-110")
        assertEquals(LightPhase.SUNRISE, SpotFactsTable.of(here).bestPhase)
        assertEquals("예전 저장본은 주소로", LightPhase.SUNRISE, SpotFactsTable.of(saved).bestPhase)
        assertEquals(LightPhase.SUNSET, SpotFactsTable.of(elsewhere).bestPhase)

        assertEquals(ShotPurpose.REFLECT, ShotPurpose.of(here))
        assertFalse(ShotPurpose.of(elsewhere) == ShotPurpose.REFLECT)
        assertTrue(SpotStory.LOVE in SpotStory.of(spot("정읍사공원", region = "52-180")))
        assertFalse(SpotStory.LOVE in SpotStory.of(spot("정읍사공원", region = "50-110")))
    }

    @Test
    fun `용두암은 절이 아니라 바위다`() {
        val rock = SpotFactsTable.of(spot("용두암", code = "NA020800"))
        assertEquals(GuideOverlayView.GuideType.THIRDS, rock.guide)
        assertEquals(Facing.WEST, rock.facing)
        val temple = SpotFactsTable.of(spot("백제사", code = "HS030100"))
        assertEquals(GuideOverlayView.GuideType.SYMMETRY, temple.guide)
    }

    @Test
    fun `장소의 지역은 코드가 먼저 그다음 주소`() {
        fun name(addr: String) = PlaceRegion.nameFromAddress(addr)
        assertEquals("제주", name("제주특별자치도 제주시 구좌읍 1"))
        assertEquals("제주", name("제주시 구좌읍 1"))
        assertEquals("부산 중구", name("부산광역시 중구 광복로 1"))
        assertEquals("수원 장안구", name("경기도 수원시 장안구 1"))
        assertEquals("세종", name("세종특별자치시 한솔동 1"))
        assertEquals("", name(""))

        // 정읍시로 분류됐는데 주소는 순창군인 곳이 실제로 있습니다
        val odd = spot("어느 산", region = "52-180", addr = "전북특별자치도 순창군 복흥면")
        assertEquals(PlaceRegion("52-180", "정읍"), odd.placeRegion())
        assertEquals(PlaceRegion.UNKNOWN, spot("모르는 곳").placeRegion())
    }

    // ───────── 절정 시기를 모르는 지역 ─────────

    @Test
    fun `계절 추천은 종류를 번갈아 고르고 겹치지 않는다`() {
        val spots = (1..5).map { spot("해변$it", "NA020900") } +
            listOf(spot("폭포", "NA010300"), spot("골프장", "LS010400"), spot("분류 없음"))
        val picks = SeasonPicks.of(Season.SUMMER, spots, limit = 4)
        assertEquals(listOf("해변1", "폭포", "해변2", "해변3"), picks.map { it.spot.title })
        assertTrue(SeasonPicks.of(Season.WINTER, listOf(spot("골프장", "LS010400"))).isEmpty())
    }

    // ───────── DB 7 ─────────

    @Test
    fun `새 스키마의 지역 열은 옛 기록을 정읍으로 채운다`() {
        val schema = File("schemas/com.youngs.picview.data.local.PicViewDatabase/7.json").readText()
        val entities = JsonParser.parseString(schema).asJsonObject
            .getAsJsonObject("database").getAsJsonArray("entities").map { it.asJsonObject }
        for (table in listOf("saved_course", "visit_log")) {
            val fields = entities.first { it["tableName"].asString == table }
                .getAsJsonArray("fields").map { it.asJsonObject }
                .associateBy { it["columnName"].asString }
            assertEquals("'52-180'", fields.getValue("regionKey")["defaultValue"].asString)
            assertEquals("'정읍'", fields.getValue("regionName")["defaultValue"].asString)
        }
    }
}
