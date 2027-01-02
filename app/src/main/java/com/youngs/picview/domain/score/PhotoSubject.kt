package com.youngs.picview.domain.score

/**
 * 관광공사 세부 분류로 본 "무엇을 담는 곳인가".
 *
 * 큰 분류(contentTypeId) 넷만 보면 골프장·캠핑장·둘레길이 모두 레포츠(28),
 * 도서관·미술관·공연장이 모두 문화시설(14)이라 구분되지 않습니다.
 * 제주 추천 1·2위가 골프장이던 까닭입니다.
 *
 * 관광공사가 항목마다 주는 분류체계 코드(lclsSystm3, 예: NA020900 해수욕장)를
 * 씁니다. 장소 이름으로 추측하지 않습니다.
 */
object PhotoSubject {

    const val MIN = 0.0
    const val MAX = 30.0

    data class Value(val score: Double, val reason: String)

    private const val NATURE = "자연 풍경이 넓게 펼쳐지는 곳이에요"
    private const val HERITAGE = "오래된 건축의 선과 결을 담기 좋아요"
    private const val STREET = "거리 풍경과 사람을 함께 담기 좋아요"
    private const val EXHIBIT = "전시와 공간을 담는 곳이에요"
    private const val RELIC = "작은 유적이라 담을 장면이 많지는 않아요"
    private const val ACTIVITY = "체험이 중심이라 풍경 사진은 제한적이에요"
    private const val FACILITY = "이용 시설이라 촬영지로는 아쉬워요"

    /** 코드 앞부분 → 값. 가장 길게 맞는 것을 씁니다. */
    private val byCode: Map<String, Value> = mapOf(
        // 자연
        "NA" to Value(30.0, NATURE),
        "NA010500" to Value(16.0, "작은 약수터·샘이에요"),
        "NA020700" to Value(27.0, "배와 바다를 함께 담기 좋아요"),
        "NA0302" to Value(24.0, "나무 한 그루의 형태를 담기 좋아요"),

        // 역사
        "HS" to Value(20.0, HERITAGE),
        "HS010100" to Value(29.0, HERITAGE), // 궁·관아
        "HS010200" to Value(28.0, HERITAGE), // 성곽
        "HS010300" to Value(28.0, HERITAGE), // 문
        "HS010400" to Value(26.0, HERITAGE), // 고택
        "HS010600" to Value(29.0, HERITAGE), // 한옥마을
        "HS010800" to Value(27.0, HERITAGE), // 종묘·사당
        "HS010700" to Value(16.0, RELIC),    // 터
        "HS011" to Value(16.0, RELIC),
        "HS02" to Value(16.0, RELIC),        // 탑·비·불상
        "HS0301" to Value(27.0, "절집의 처마와 마당을 담기 좋아요"),
        "HS0304" to Value(24.0, "성당 건축의 선을 담기 좋아요"),

        // 볼거리
        "VE01" to Value(20.0, "눈에 띄는 구조물을 담는 곳이에요"),
        "VE010200" to Value(29.0, "높은 곳에서 넓게 담을 수 있어요"), // 전망대
        "VE010300" to Value(27.0, "다리의 선과 물을 함께 담기 좋아요"),
        "VE010800" to Value(28.0, "등대와 바다를 함께 담기 좋아요"),
        "VE010500" to Value(15.0, RELIC),    // 동상
        "VE02" to Value(20.0, "꾸며 놓은 볼거리를 담기 좋아요"),
        "VE03" to Value(23.0, "산책하며 여러 장면을 담기 좋아요"), // 공원·광장
        "VE04" to Value(24.0, STREET),
        "VE05" to Value(20.0, STREET),
        "VE06" to Value(8.0, "공연을 보는 곳이라 촬영이 제한돼요"),
        "VE07" to Value(16.0, EXHIBIT),      // 박물관·기념관·전시관
        "VE070600" to Value(19.0, EXHIBIT),  // 미술관
        "VE070500" to Value(10.0, EXHIBIT),  // 과학관
        "VE09" to Value(8.0, FACILITY),      // 도서관·문화원·교육시설
        "VE10" to Value(3.0, FACILITY),      // 체육시설
        "VE11" to Value(22.0, STREET),       // 역
        "VE12" to Value(12.0, EXHIBIT),      // 책방·복합문화공간·안내소

        // 체험
        "EX" to Value(12.0, ACTIVITY),
        "EX0301" to Value(18.0, "마을 풍경을 함께 담을 수 있어요"),
        "EX0302" to Value(26.0, "초원과 동물을 함께 담기 좋아요"), // 목장
        "EX0303" to Value(18.0, "농원의 색과 결을 담기 좋아요"),
        "EX0701" to Value(18.0, "배 위에서 보는 풍경을 담을 수 있어요"),

        // 레포츠
        "LS" to Value(8.0, ACTIVITY),
        "LS010400" to Value(2.0, "골프장은 이용객이 아니면 들어가기 어려워요"),
        "LS010700" to Value(14.0, "말과 초원을 담을 수 있어요"),
        "LS011900" to Value(26.0, "걸으며 여러 풍경을 담기 좋아요"), // 둘레길
        "LS02" to Value(12.0, ACTIVITY),     // 수상

        // 숙박(캠핑) · 음식 · 쇼핑
        "AC" to Value(4.0, FACILITY),
        "FD" to Value(9.0, "접사 위주로 담게 되는 곳이에요"),
        "SH" to Value(8.0, STREET)
    )

    fun of(classCode: String?, contentTypeId: String?): Value {
        val code = classCode.orEmpty()
        for (length in code.length downTo 2) {
            byCode[code.take(length)]?.let { return it }
        }
        // 코드가 비어 있는 항목은 큰 분류로 어림합니다.
        return when (contentTypeId) {
            "12" -> Value(20.0, "풍경·인물·접사를 두루 담을 수 있어요")
            "14" -> Value(15.0, EXHIBIT)
            "28" -> Value(9.0, ACTIVITY)
            "39" -> Value(9.0, "접사 위주로 담게 되는 곳이에요")
            else -> Value(12.0, "일반 촬영지예요")
        }
    }
}
