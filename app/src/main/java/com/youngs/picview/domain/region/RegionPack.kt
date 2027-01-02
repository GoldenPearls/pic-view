package com.youngs.picview.domain.region

import android.content.Context
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.youngs.picview.domain.frame.ArtworkSpec
import com.youngs.picview.domain.frame.FrameTheme
import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.mission.Mission
import com.youngs.picview.domain.mission.PlaceRule
import com.youngs.picview.domain.palette.ColorPalette
import com.youngs.picview.domain.season.SeasonHighlight
import com.youngs.picview.domain.spot.Facing
import com.youngs.picview.domain.spot.SpotFacts
import com.youngs.picview.domain.spot.SpotStory
import com.youngs.picview.ui.guide.GuideOverlayView
import java.time.MonthDay

/**
 * 한 지역을 직접 정리한 내용 — 촬영지별 촬영 지식, 절정 시기, 이야기, 미션, 프레임, 색감.
 *
 * `assets/regions/<지역 키>/pack.json` 하나가 지역 하나입니다. 폴더를 더하면
 * 코드를 고치지 않아도 그 지역의 화면이 채워집니다. 쓰는 법은 docs/REGION_PACK.md.
 *
 * 팩이 없는 지역도 앱은 그대로 돌아갑니다. 다만 모르는 것(절정 날짜 등)은
 * 다른 지역 것을 빌려 채우지 않습니다.
 */
class RegionPack(
    val key: String,
    /** 화면에 붙는 짧은 이름. "정읍" */
    val name: String,
    /** 주소에서 이 지역을 알아보는 시군구 이름. "정읍시" */
    val addresses: List<String>,
    /** 촬영지 목록을 받기 전에 보여 줄 대표 장면. */
    val cover: Cover?,
    val touristInfo: TouristInfo?,
    /** 제목에 이 낱말이 들어가면 적용할 촬영 특성. 앞에 있는 것이 우선입니다. */
    val spots: List<Pair<String, SpotFacts>>,
    val stories: Map<SpotStory, List<String>>,
    /** 이름에 물이 드러나지 않지만 반영을 담는 곳. */
    val reflectPlaces: List<String>,
    /** 이름에 물이 드러나지 않지만 물가인 곳. */
    val waterPlaces: List<String>,
    val highlights: List<SeasonHighlight>,
    val missions: List<Mission>,
    val frames: List<FrameTheme>,
    val palettes: List<ColorPalette>
) {
    data class Cover(val title: String, val photo: ContentImage)
    data class TouristInfo(val name: String, val phone: String)

    companion object {
        /** @param dir assets 안에서 이 팩이 있는 폴더. 그림 경로의 앞부분이 됩니다. */
        fun parse(json: String, dir: String): RegionPack {
            val root = JsonParser.parseString(json).asJsonObject
            val key = root.text("key")
            fun image(path: String) = ContentImage(asset = "$dir/$path")

            return RegionPack(
                key = key,
                name = root.text("name"),
                addresses = root.texts("addresses"),
                cover = root.objectOrNull("cover")?.let {
                    Cover(it.text("title"), image(it.text("photo")))
                },
                touristInfo = root.objectOrNull("touristInfo")?.let {
                    TouristInfo(it.text("name"), it.text("phone"))
                },
                spots = root.objects("spots").map {
                    it.text("match") to SpotFacts(
                        facing = Facing.valueOf(it.text("facing")),
                        bestPhase = LightPhase.valueOf(it.text("bestPhase")),
                        guide = GuideOverlayView.GuideType.valueOf(it.text("guide")),
                        stayMinutes = it["stayMinutes"].asInt,
                        note = it.text("note"),
                        indoorOption = it["indoor"]?.asBoolean ?: false
                    )
                },
                stories = root.objectOrNull("stories")?.entrySet().orEmpty()
                    .associate { (story, words) ->
                        SpotStory.valueOf(story) to words.asJsonArray.texts()
                    },
                reflectPlaces = root.texts("reflectPlaces"),
                waterPlaces = root.texts("waterPlaces"),
                highlights = root.objects("highlights").map {
                    val start = monthDay(it.text("from"))
                    SeasonHighlight(
                        id = it.text("id"),
                        spotKeyword = it.text("match"),
                        title = it.text("title"),
                        subject = it.text("subject"),
                        peakStart = start,
                        peakEnd = monthDay(it.text("to")),
                        emoji = it.text("emoji"),
                        tip = it.text("tip"),
                        photo = it.textOrNull("photo")?.let(::image)
                    )
                },
                missions = root.objects("missions").map {
                    Mission.ofPlace(
                        regionKey = key,
                        id = it.text("id"),
                        replaces = it.text("replaces"),
                        title = it.text("title"),
                        requirement = it.text("requirement"),
                        nextHint = it.text("nextHint"),
                        badge = it.text("badge"),
                        tags = it.texts("tags"),
                        stamp = it.textOrNull("stamp")?.let(::image),
                        target = it["target"].asInt,
                        rule = PlaceRule.valueOf(it.text("rule")),
                        places = it.texts("places")
                    )
                },
                frames = root.objects("frames").map {
                    FrameTheme(
                        id = it.text("id"),
                        label = it.text("label"),
                        paperColor = color(it.text("paper")),
                        titleColor = color(it.text("title")),
                        captionColor = color(it.text("caption")),
                        accentColor = color(it.text("accent")),
                        motif = it.text("motif"),
                        tagline = it.text("tagline"),
                        fourCutTitle = it.text("fourCutTitle"),
                        fourCutTagline = it.text("fourCutTagline"),
                        swatches = it.texts("swatches").map(::color),
                        single = it.objectOrNull("single")?.let { a -> artwork(a, dir) },
                        fourCut = it.objectOrNull("fourCut")?.let { a -> artwork(a, dir) }
                    )
                },
                palettes = root.objects("palettes").map {
                    ColorPalette(
                        id = it.text("id"),
                        label = it.text("label"),
                        note = it.text("note"),
                        shadow = color(it.text("shadow")),
                        mid = color(it.text("mid")),
                        highlight = color(it.text("highlight"))
                    )
                }
            )
        }

        private fun artwork(json: JsonObject, dir: String) = ArtworkSpec(
            asset = "$dir/${json.text("image")}",
            windows = json.getAsJsonArray("windows").map { window ->
                window.asJsonArray.map { it.asFloat }.also { require(it.size == 4) }
            }
        )

        private fun monthDay(text: String): MonthDay = MonthDay.parse("--$text")

        private fun color(text: String): Int {
            require(text.length == 7 && text[0] == '#') { "색은 #RRGGBB 로 적습니다: $text" }
            return (0xFF000000L or text.drop(1).toLong(16)).toInt()
        }

        private fun JsonObject.textOrNull(name: String): String? = get(name)?.asString
        private fun JsonObject.text(name: String): String =
            requireNotNull(textOrNull(name)) { "'$name' 이 없습니다" }
        private fun JsonArray.texts(): List<String> = map { it.asString }
        private fun JsonObject.texts(name: String) = getAsJsonArray(name)?.texts().orEmpty()
        private fun JsonObject.objectOrNull(name: String) = getAsJsonObject(name)
        private fun JsonObject.objects(name: String) =
            getAsJsonArray(name)?.map { it.asJsonObject }.orEmpty()
    }
}

/** 앱에 든 지역 팩 전부. */
object RegionPacks {

    private const val ROOT = "regions"

    private var source: () -> List<RegionPack> = { emptyList() }

    @Volatile
    private var loaded: List<RegionPack>? = null

    /** 처음 쓰일 때 읽습니다. 앱을 켜는 순간에는 파일을 열지 않습니다. */
    val all: List<RegionPack>
        get() = loaded ?: synchronized(this) { loaded ?: source().also { loaded = it } }

    fun init(context: Context) {
        val assets = context.applicationContext.assets
        init {
            assets.list(ROOT).orEmpty().mapNotNull { folder ->
                val dir = "$ROOT/$folder"
                // 팩 하나가 잘못돼도 앱은 열려야 합니다. 형식은 단위 테스트가 미리 잡습니다.
                runCatching {
                    RegionPack.parse(
                        assets.open("$dir/pack.json").bufferedReader().use { it.readText() }, dir
                    )
                }.onFailure { Log.e("REGION_PACK", "$dir 를 읽지 못했습니다", it) }.getOrNull()
            }
        }
    }

    fun init(source: () -> List<RegionPack>) = synchronized(this) {
        this.source = source
        loaded = null
    }

    fun of(region: Region): RegionPack? = of(region.key)

    fun of(key: String): RegionPack? = all.firstOrNull { it.key == key }

    /**
     * 장소가 속한 지역의 팩.
     *
     * 코드를 알면 코드만 믿습니다. 정읍시로 분류됐는데 주소는 순창군인 곳처럼
     * 둘이 어긋나는 항목이 실제로 있습니다. 코드가 없는 예전 저장본만 주소로 봅니다.
     */
    fun forPlace(regionKey: String?, addr: String?): RegionPack? {
        if (!regionKey.isNullOrBlank()) return of(regionKey)
        val words = addr?.split(" ")?.takeIf { addr.isNotBlank() } ?: return null
        return all.firstOrNull { pack -> pack.addresses.any { it in words } }
    }
}
