package com.youngs.picview.data.repository

import com.youngs.picview.BuildConfig
import com.youngs.picview.data.api.RetrofitClient
import com.youngs.picview.data.model.TourItem
import com.youngs.picview.domain.region.Region
import com.youngs.picview.util.ApiKeys
import com.youngs.picview.util.LatLng
import com.youngs.picview.util.retryOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * 지역 목록과 지역별 촬영지.
 *
 * 시군구 코드를 앱에 박아 두지 않고 관광공사에서 받습니다. 행정구역은
 * 합쳐지고 나뉘어서(전북·강원 코드가 최근 바뀌었습니다) 박아 둔 표는
 * 조용히 낡습니다.
 */
object RegionRepository {

    private const val REGION_ROWS = 1000
    private const val SPOT_ROWS = 100

    /** 전체를 그대로 받는 최대 쪽수. 이보다 많은 지역은 [BIG_REGION_PAGES] 로 나눠 받습니다. */
    private const val MAX_SPOT_PAGES = 5

    /**
     * 큰 지역에서 분류별로 받는 쪽수.
     *
     * 제주시는 1,530곳 가운데 최근 수정된 100곳 중 78곳이 음식점이었습니다.
     * 수정순으로만 자르면 명소가 밀려나므로 관광지를 먼저 넉넉히 받고
     * 숙박·쇼핑은 뺍니다. (12 관광지 · 14 문화시설 · 28 레포츠 · 39 음식점)
     */
    private val BIG_REGION_PAGES = mapOf("12" to 4, "14" to 2, "28" to 1, "39" to 1)

    /** 관광공사 반경 검색의 최댓값(m). */
    private const val NEAREST_RADIUS_M = 20_000
    private const val NEAREST_ROWS = 10

    private val service get() = RetrofitClient.tourApiService
    private val key get() = BuildConfig.TOUR_API_KEY

    /** 앱을 켜 둔 동안만 들고 있습니다. */
    private var cached: List<Region>? = null

    /** 전국 시군구. 받지 못하면 null. */
    suspend fun regions(): List<Region>? {
        cached?.let { return it }
        if (!ApiKeys.isUsable(key)) return null

        val rows = retryOrNull("REGION_API") {
            val first = service.getRegionCodes(key, REGION_ROWS, pageNo = 1).response?.body
            val items = first?.items?.item.orEmpty()
            val pages = pageCount(first?.totalCount, items.size)
            items + (2..pages).flatMap {
                service.getRegionCodes(key, REGION_ROWS, pageNo = it)
                    .response?.body?.items?.item.orEmpty()
            }
        } ?: return null

        val regions = rows.mapNotNull { row ->
            val regn = row.regnCode?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val sido = row.regnName?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Region(
                regnCode = regn,
                signguCode = row.signguCode.orEmpty(),
                sidoName = sido,
                name = row.signguName?.takeIf { it.isNotBlank() } ?: sido
            )
        }.distinctBy { it.key }.let(Region::withoutParentCities)

        return regions.takeIf { it.isNotEmpty() }?.also { cached = it }
    }

    /**
     * 이 좌표가 속한 지역.
     *
     * 가장 가까운 관광지의 지역 코드를 빌립니다. 시군 경계에서는 옆 지역이
     * 나올 수 있어, 고른 결과를 화면에 보이고 바꿀 수 있게 둡니다.
     */
    suspend fun nearest(point: LatLng): Region? {
        if (!ApiKeys.isUsable(key)) return null
        val item = retryOrNull("NEAREST_API", attempts = 2) {
            service.getSpotsNear(
                key, mapX = point.lng, mapY = point.lat,
                radius = NEAREST_RADIUS_M, numOfRows = NEAREST_ROWS
            )
        }?.response?.body?.items?.item.orEmpty()
            .firstOrNull { !it.regnCode.isNullOrBlank() } ?: return null

        return regions()?.firstOrNull {
            it.regnCode == item.regnCode && it.signguCode == item.signguCode.orEmpty()
        }
    }

    /** 이 지역의 촬영지(최근 수정순). 첫 쪽을 못 받으면 null, 뒤쪽만 실패하면 받은 만큼. */
    suspend fun spots(region: Region): List<TourItem>? = coroutineScope {
        val first = retryOrNull("TOUR_API") { page(region, 1) } ?: return@coroutineScope null
        val items = first.items?.item.orEmpty()
        val pages = pageCount(first.totalCount, items.size)

        val requests: List<Pair<String?, Int>> = if (pages <= MAX_SPOT_PAGES) {
            (2..pages).map { null to it }
        } else {
            BIG_REGION_PAGES.flatMap { (type, count) -> (1..count).map { type to it } }
        }
        val rest = requests.map { (type, no) ->
            async { retryOrNull("TOUR_API", attempts = 2) { page(region, no, type) } }
        }.awaitAll().flatMap { it?.items?.item.orEmpty() }

        // 분류별 요청이 모두 실패했으면 첫 쪽이라도 보여 줍니다.
        val merged = if (pages > MAX_SPOT_PAGES && rest.isNotEmpty()) rest else items + rest
        merged.distinctBy { it.contentid }.sortedByDescending { it.modifiedTime.orEmpty() }
    }

    private suspend fun page(region: Region, no: Int, type: String? = null) =
        service.getRegionSpots(
            serviceKey = key,
            regnCode = region.regnCode,
            signguCode = region.signguCode.takeIf { it.isNotBlank() },
            numOfRows = SPOT_ROWS,
            pageNo = no,
            contentTypeId = type
        ).response?.body

    /** 서버가 한 쪽 크기를 줄여 줄 수도 있어, 요청값이 아니라 실제 받은 수로 나눕니다. */
    private fun pageCount(total: Int?, pageSize: Int): Int =
        if (total == null || pageSize == 0) 1 else (total + pageSize - 1) / pageSize
}
