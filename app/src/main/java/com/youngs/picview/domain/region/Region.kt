package com.youngs.picview.domain.region

import com.youngs.picview.util.LatLng

/**
 * 앱이 한 번에 보여 주는 지역 하나(시·군·구).
 *
 * 전국을 한꺼번에 받지 않습니다. 호출량도 문제지만, "지금 어디로 갈까"라는
 * 답이 흐려집니다.
 *
 * @param regnCode   법정동 시도 코드(lDongRegnCd)
 * @param signguCode 법정동 시군구 코드(lDongSignguCd). 시군구가 없는 곳은 빈 문자열
 * @param center     날씨·해·거리의 기준점. 코드 조회 API 는 좌표를 주지 않으므로
 *                   처음에는 null 이고, 촬영지 목록을 받으면 [centerOf] 로 채웁니다.
 */
data class Region(
    val regnCode: String,
    val signguCode: String,
    val sidoName: String,
    val name: String,
    val center: LatLng? = null
) {
    /** 지역을 가르는 값. [center] 는 나중에 채워지므로 비교에 쓰지 않습니다. */
    val key: String get() = "$regnCode-$signguCode"

    val isJeongeup: Boolean get() = key == JEONGEUP.key

    val fullName: String get() = if (name == sidoName) name else "$sidoName $name"

    /**
     * 화면 제목에 쓰는 짧은 이름. "정읍시" → "정읍".
     *
     * "중구"·"동구"는 여러 도시에 있어 시도를 앞에 붙입니다.
     */
    val shortName: String
        get() {
            if (name == sidoName) return sidoShort
            if (name.length == 2 && name.endsWith("구")) {
                // 합쳐진 시도의 자치구는 모두 옛 광주광역시에 있습니다.
                val city = if (sidoName.startsWith(GWANGJU_JEONNAM)) "광주" else sidoShort
                return "$city $name"
            }
            return name.split(" ").joinToString(" ") { word ->
                if (word.length >= 3 && (word.endsWith("시") || word.endsWith("군"))) word.dropLast(1)
                else word
            }
        }

    /** "전북특별자치도" → "전북", "경상남도" → "경남" */
    val sidoShort: String
        get() = SIDO_SHORT.entries.firstOrNull { sidoName.startsWith(it.key) }?.value
            ?: sidoName.take(2)

    /** 설정에 저장하는 한 줄. */
    fun encode(): String = listOf(
        regnCode, signguCode, sidoName, name,
        center?.lat?.toString().orEmpty(), center?.lng?.toString().orEmpty()
    ).joinToString(SEPARATOR)

    companion object {
        private const val SEPARATOR = "|"

        private const val GWANGJU_JEONNAM = "전남광주"

        private val SIDO_SHORT = mapOf(
            GWANGJU_JEONNAM to "광주·전남",
            "충청북" to "충북", "충청남" to "충남",
            "전라북" to "전북", "전라남" to "전남",
            "경상북" to "경북", "경상남" to "경남"
        )

        /** 지역을 고르기 전의 기본값이자, 직접 정리한 촬영 지식이 있는 첫 지역. */
        val JEONGEUP = Region(
            regnCode = "52",
            signguCode = "180",
            sidoName = "전북특별자치도",
            name = "정읍시",
            center = LatLng(35.5699, 126.8559)
        )

        /**
         * "수원시 장안구"가 있으면 "수원시"를 뺍니다.
         *
         * 일반구가 있는 시는 촬영지가 전부 구에 달려 있어, 시를 고르면
         * 빈 목록이 나옵니다(수원·성남·안양 0곳, 부천 1곳).
         */
        fun withoutParentCities(regions: List<Region>): List<Region> = regions.filterNot { city ->
            regions.any { it.regnCode == city.regnCode && it.name.startsWith(city.name + " ") }
        }

        fun decode(raw: String?): Region? {
            val parts = raw?.split(SEPARATOR) ?: return null
            if (parts.size != 6 || parts[0].isBlank() || parts[3].isBlank()) return null
            return Region(
                parts[0], parts[1], parts[2], parts[3],
                LatLng.parseOrNull(mapy = parts[4], mapx = parts[5])
            )
        }

        /**
         * 촬영지 좌표들의 가운데.
         *
         * 평균이 아니라 중앙값입니다. 좌표가 엉뚱하게 등록된 곳이 하나만
         * 섞여도 평균은 바다 위로 끌려갑니다.
         */
        fun centerOf(points: List<LatLng>): LatLng? {
            if (points.isEmpty()) return null
            return LatLng(
                points.map { it.lat }.sorted()[points.size / 2],
                points.map { it.lng }.sorted()[points.size / 2]
            )
        }
    }
}
