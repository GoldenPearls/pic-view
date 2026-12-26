package com.youngs.picview.domain.region

import com.youngs.picview.ui.model.SpotItem

/**
 * 장소가 속한 지역. 지금 고른 지역([com.youngs.picview.util.CurrentRegion])과 다를 수 있습니다 —
 * 정읍을 보면서 예전에 찜한 제주 촬영지를 열 수 있기 때문입니다.
 *
 * @param key  [Region.key]. 알 수 없으면 빈 문자열
 * @param name 화면에 붙는 짧은 이름. 알 수 없으면 빈 문자열
 */
data class PlaceRegion(val key: String, val name: String) {

    companion object {
        val UNKNOWN = PlaceRegion("", "")

        fun of(region: Region) = PlaceRegion(region.key, region.shortName)

        /** 코드가 있으면 코드로, 없으면 주소로 알아냅니다. 지어내지는 않습니다. */
        fun of(regionKey: String?, regionName: String?, addr: String?): PlaceRegion {
            val pack = RegionPacks.forPlace(regionKey, addr)
            return PlaceRegion(
                key = regionKey?.takeIf { it.isNotBlank() } ?: pack?.key.orEmpty(),
                name = regionName?.takeIf { it.isNotBlank() }
                    ?: pack?.name
                    ?: nameFromAddress(addr.orEmpty())
            )
        }

        /** "제주특별자치도 제주시 구좌읍 …" → "제주" */
        fun nameFromAddress(addr: String): String {
            val words = addr.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            val first = words.firstOrNull() ?: return ""
            // 시도를 빼고 "제주시 구좌읍"으로 시작하는 주소도 있습니다.
            if (isCity(first)) return Region("", "", "", first).shortName

            val second = words.getOrNull(1)
            val city = when {
                second == null || !(isCity(second) || second.endsWith("구")) -> first
                isCity(second) && words.getOrNull(2)?.endsWith("구") == true -> "$second ${words[2]}"
                else -> second
            }
            return Region("", "", first, city).shortName
        }

        private fun isCity(word: String) =
            (word.endsWith("시") || word.endsWith("군")) &&
                !word.endsWith("특별시") && !word.endsWith("광역시") && !word.endsWith("자치시")
    }
}

fun SpotItem.placeRegion(): PlaceRegion = PlaceRegion.of(regionKey, regionName, addr1)

/** 이 장소가 속한 지역의 팩. 정리하지 않은 지역이면 null. */
fun SpotItem.regionPack(): RegionPack? = RegionPacks.forPlace(regionKey, addr1)
