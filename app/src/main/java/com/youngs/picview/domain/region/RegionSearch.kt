package com.youngs.picview.domain.region

import com.youngs.picview.util.startsWithTyped

/**
 * 이름으로 지역 찾기.
 *
 * 글자를 완성하기 전에도 찾습니다. "강릉"을 치는 동안 "강ㄹ", "강르"를 거치는데,
 * 완성된 글자로만 견주면 그때마다 "지역이 없어요"가 깜빡입니다.
 */
object RegionSearch {

    /** 시군구 이름이 맞는 곳이 먼저, 시도 이름만 맞는 곳이 맨 나중입니다. */
    fun find(regions: List<Region>, typed: String): List<Region> {
        val query = typed.withoutSpaces()
        if (query.isEmpty()) return regions
        return regions
            .mapNotNull { region -> rank(region, query)?.let { region to it } }
            .sortedBy { it.second }
            .map { it.first }
    }

    private fun rank(region: Region, query: String): Int? {
        val name = region.name.withoutSpaces()
        return when {
            name.startsWithTyped(query) -> 0
            name.containsTyped(query) -> 1
            // "광주 동구"처럼 화면에 쓰는 이름. 합쳐진 시도의 다른 시군보다 앞에 둡니다.
            region.shortName.withoutSpaces().containsTyped(query) -> 2
            region.fullName.withoutSpaces().containsTyped(query) -> 3
            else -> null
        }
    }

    private fun String.containsTyped(query: String) =
        indices.any { substring(it).startsWithTyped(query) }

    private fun String.withoutSpaces() = filterNot { it.isWhitespace() }
}
