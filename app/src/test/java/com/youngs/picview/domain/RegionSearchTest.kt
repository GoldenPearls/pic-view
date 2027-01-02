package com.youngs.picview.domain

import com.youngs.picview.domain.region.Region
import com.youngs.picview.domain.region.RegionSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionSearchTest {

    private val regions = listOf(
        Region("11", "140", "서울특별시", "중구"),
        Region("12", "110", "전남광주통합특별시", "목포시"),
        Region("12", "210", "전남광주통합특별시", "동구"),
        Region("41", "610", "경기도", "광주시"),
        Region("41", "820", "경기도", "가평군"),
        Region("41", "360", "경기도", "남양주시"),
        Region("51", "150", "강원특별자치도", "강릉시"),
        Region("52", "111", "전북특별자치도", "전주시 완산구"),
        Region("52", "190", "전북특별자치도", "남원시")
    )

    private fun find(typed: String) = RegionSearch.find(regions, typed).map { it.name }

    @Test
    fun `글자를 완성하는 동안에도 찾는 지역이 사라지지 않는다`() {
        val steps = mapOf(
            "강릉시" to listOf("ㄱ", "가", "강", "강ㄹ", "강르", "강릉"),
            "남원시" to listOf("ㄴ", "나", "남", "남ㅇ", "남우", "남워", "남원"),
            "가평군" to listOf("ㄱ", "가", "갚", "가펴", "가평")
        )
        steps.forEach { (name, typed) ->
            typed.forEach { assertTrue("$it → $name", name in find(it)) }
        }
    }

    @Test
    fun `다 친 이름은 그 지역만 남는다`() {
        assertEquals(listOf("강릉시"), find("강릉"))
        assertEquals(listOf("남원시"), find("남원"))
        assertEquals(listOf("남양주시"), find("양주"))
    }

    @Test
    fun `시군구 이름이 맞는 곳이 시도 이름만 맞는 곳보다 먼저 나온다`() {
        assertEquals(listOf("광주시", "동구", "목포시"), find("광주"))
        assertEquals("전주시 완산구", find("전북").first())
    }

    @Test
    fun `띄어쓰기는 가리지 않고 없는 이름은 비운다`() {
        assertEquals(listOf("중구"), find("중 구"))
        assertEquals(listOf("전주시 완산구"), find("전주시완산"))
        assertEquals(emptyList<String>(), find("가나다"))
    }
}
