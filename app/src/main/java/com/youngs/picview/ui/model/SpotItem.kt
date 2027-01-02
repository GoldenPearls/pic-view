package com.youngs.picview.ui.model

import com.youngs.picview.util.LatLng
import com.youngs.picview.util.distanceKmTo
import java.io.Serializable
import java.time.LocalDate

/**
 * 관광지 정보를 담는 데이터 클래스입니다.
 * @param title 관광지 이름
 * @param imageUrl 이미지를 불러올 URL 주소
 */
data class SpotItem(
    val contentId : String,
    val contentTypeId: String?,
    val title: String,
    val addr1: String,
    val tip: String,
    val imageUrl: String,
    var score: Int = 0,
    val mapx: String, // 경도
    val mapy: String, // 위도
    /** 관광공사 세부 분류(lclsSystm3). 저장본에서 되살린 항목은 비어 있습니다. */
    val classCode: String = "",
    /**
     * 이 장소가 속한 지역(Region.key)과 그 짧은 이름. 목록에서 받은 항목에만 있습니다.
     * 예전에 저장한 항목은 null 이라, 읽을 때는 placeRegion() 을 씁니다.
     */
    val regionKey: String? = null,
    val regionName: String? = null
) : Serializable

/**
 * 추천순. 점수가 같으면 철 지난 벚꽃길을 뒤로 하고, 대표 사진이 있는 곳,
 * [from] 에서 가까운 곳 순입니다. 뒤의 둘은 촬영지의 질이 아니므로 점수에는 넣지 않습니다.
 *
 * 점수는 분류와 지금의 빛으로 매겨, 같은 분류끼리는 같은 점수가 자주 나옵니다.
 * 그때 관광공사 목록 순서(정보 수정일)가 그대로 추천 순서가 되지 않게 합니다.
 */
fun List<SpotItem>.byRecommendation(
    from: LatLng? = null,
    month: Int = LocalDate.now().monthValue
): List<SpotItem> {
    val distances = if (from == null) emptyMap() else associate { spot ->
        spot.contentId to LatLng.parseOrNull(spot.mapy, spot.mapx)?.let { from.distanceKmTo(it) }
    }
    return sortedWith(
        compareByDescending<SpotItem> { it.score }
            .thenBy { month !in BLOSSOM_MONTHS && it.title.contains("벚꽃") }
            .thenBy { it.imageUrl.isBlank() }
            .thenBy { distances[it.contentId] ?: Double.MAX_VALUE }
    )
}

/** 전국 어디든 벚꽃이 피는 달. 지역별 절정 날짜가 아니라 한겨울을 거르는 넓은 범위입니다. */
private val BLOSSOM_MONTHS = 3..4
