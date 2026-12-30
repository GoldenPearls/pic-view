package com.youngs.picview.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectionsTest {

    @Test
    fun `이동 방법마다 네이버 지도 앱의 길찾기 종류가 맞는다`() {
        fun start(mode: TravelMode) =
            directionsAppUrl("35.5", "126.8", "내장산", mode).substringBefore("&dname")

        assertEquals("nmap://route/car?dlat=35.5&dlng=126.8", start(TravelMode.CAR))
        assertEquals("nmap://route/walk?dlat=35.5&dlng=126.8", start(TravelMode.WALK))
        assertEquals("nmap://route/public?dlat=35.5&dlng=126.8", start(TravelMode.TRANSIT))
    }

    @Test
    fun `웹 지도는 경도가 먼저이고 대중교통은 transit 이다`() {
        val url = directionsWebUrl("35.5", "126.8", "A", TravelMode.TRANSIT)
        assertEquals("https://map.naver.com/v5/directions/-/126.8,35.5,A,,,/transit", url)
    }

    @Test
    fun `장소 이름의 빈칸과 기호가 주소를 깨지 않는다`() {
        val url = directionsAppUrl("35.5", "126.8", "A B&C/D", TravelMode.CAR)
        assertTrue(url.contains("&dname=A%20B%26C%2FD&appname="))
    }
}
