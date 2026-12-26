package com.youngs.picview.domain.course

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 일행에게 보내는 코스 한 통.
 *
 * 받는 사람은 이 앱이 없을 수 있습니다. 앱 링크 대신, 읽기만 해도 언제 어디로
 * 가면 되는지 알 수 있게 씁니다.
 */
fun ShootingCourse.shareText(date: LocalDate): String {
    val time = DateTimeFormatter.ofPattern("HH:mm")
    return buildString {
        appendLine(date.format(DateTimeFormatter.ofPattern("M월 d일 (E) 출사 코스", Locale.KOREAN)))
        sun.sunset?.let { appendLine("일몰 ${it.format(time)}") }
        stops.forEach { stop ->
            appendLine()
            appendLine("${stop.arriveAt.format(time)} ${stop.spot.title}")
            if (stop.spot.addr1.isNotBlank()) appendLine(stop.spot.addr1)
        }
    }.trimEnd()
}
