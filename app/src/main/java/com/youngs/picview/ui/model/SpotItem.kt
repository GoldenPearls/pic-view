package com.youngs.picview.ui.model

import java.io.Serializable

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
    val classCode: String = ""
) : Serializable

/**
 * 추천순. 점수가 같으면 대표 사진이 있는 곳을 먼저 보여 줍니다.
 * 사진 유무는 촬영지의 질이 아니므로 점수에는 넣지 않습니다.
 */
fun List<SpotItem>.byRecommendation(): List<SpotItem> =
    sortedWith(compareByDescending<SpotItem> { it.score }.thenBy { it.imageUrl.isBlank() })