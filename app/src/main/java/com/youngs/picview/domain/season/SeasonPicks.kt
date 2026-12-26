package com.youngs.picview.domain.season

import com.youngs.picview.ui.model.SpotItem

/** 계절에 어울리는 촬영지 하나. 날짜는 말하지 않습니다. */
data class SeasonPick(
    val spot: SpotItem,
    val season: Season,
    /** 무엇 때문에 이 계절인지. "해변" */
    val subject: String,
    val emoji: String,
    val tip: String
)

/**
 * 절정 시기를 정리하지 않은 지역의 계절 안내.
 *
 * 벚꽃·단풍의 절정은 지역마다 몇 주씩 다르고 관광공사도 알려 주지 않습니다.
 * 그래서 날짜 대신 **장소의 종류**로만 말합니다 — 여름의 계곡, 겨울의 전망대.
 * 종류는 관광공사 세부 분류 코드로 가릅니다. 이름으로 추측하지 않습니다.
 */
object SeasonPicks {

    private class Rule(
        val codes: List<String>, val subject: String, val emoji: String, val tip: String
    )

    private val RULES: Map<Season, List<Rule>> = mapOf(
        Season.SPRING to listOf(
            Rule(
                listOf("NA040700"), "정원", "🌷",
                "꽃은 구름 낀 날 색이 고릅니다. 한 송이에 다가가 배경을 비워 보세요."
            ),
            Rule(
                listOf("NA010200", "NA010400", "NA040600"), "숲과 계곡", "🌱",
                "새잎은 해를 마주 보고 찍으면 잎맥까지 비칩니다."
            ),
            Rule(
                listOf("VE03"), "공원", "🌸",
                "낮은 해가 드는 아침이나 늦은 오후에 산책하는 사람과 함께 담아보세요."
            ),
            Rule(
                listOf("HS0101", "HS0104", "HS0106"), "옛집", "🏡",
                "담장 너머 나무를 처마와 한 화면에 넣어 보세요."
            )
        ),
        Season.SUMMER to listOf(
            Rule(
                listOf("NA020900"), "해변", "🏖️",
                "한낮의 모래는 노출이 어긋나기 쉽습니다. 해가 낮아진 뒤가 편합니다."
            ),
            Rule(
                listOf("NA010300", "NA010400"), "폭포와 계곡", "💧",
                "그늘지거나 흐린 날, 셔터를 늦춰 물을 부드럽게 담아보세요."
            ),
            Rule(
                listOf("NA0202", "NA0203", "NA0204", "NA0304"), "호수와 습지", "🪷",
                "바람이 없는 이른 아침에 수면이 가장 잘 비칩니다."
            ),
            Rule(
                listOf("NA010200", "NA040600", "NA040700"), "숲", "🌿",
                "잎이 짙은 숲은 어둡습니다. 빛이 드는 틈을 찾아 그 자리를 담아보세요."
            )
        ),
        Season.AUTUMN to listOf(
            Rule(
                listOf("NA0101", "NA0401", "NA0402", "NA0403"), "산", "🍁",
                "물든 잎은 역광에서 색이 살아납니다. 늦은 오후에 해를 마주 보고 서 보세요."
            ),
            Rule(
                listOf("HS0301"), "절집", "🍂",
                "처마 아래 그늘에서 바깥의 밝은 잎을 액자처럼 담아보세요."
            ),
            Rule(
                listOf("NA0102", "NA0407", "VE03"), "숲과 공원", "🌾",
                "떨어진 잎이 쌓인 길은 카메라를 낮추면 더 깊어 보입니다."
            ),
            Rule(
                listOf("HS0102", "HS0104", "HS0106"), "성곽과 옛집", "🏯",
                "긴 그림자가 돌과 담의 결을 드러내는 오후가 좋습니다."
            )
        ),
        Season.WINTER to listOf(
            Rule(
                listOf("NA0208", "NA0209", "NA0207", "VE0108"), "겨울 바다", "🌊",
                "해가 낮게 지나 낮에도 파도의 결이 살아납니다. 바람이 세면 난간 안쪽에서 담으세요."
            ),
            Rule(
                listOf("VE0102", "VE0103"), "전망대", "🌆",
                "해가 일찍 져서 저녁 식사 전에 야경까지 담을 수 있습니다."
            ),
            Rule(
                listOf("HS0101", "HS0102", "HS0104", "HS0106", "HS0301"), "기와와 돌담", "🏯",
                "눈이 내린 다음 날 아침이면 지붕 선이 또렷합니다. 노출을 +1 정도 올려 보세요."
            ),
            Rule(
                listOf("NA0101", "NA0401", "NA0402"), "능선", "❄️",
                "잎이 진 산은 능선이 그대로 드러납니다. 하늘을 넓게 비워 보세요."
            )
        )
    )

    /**
     * 종류를 번갈아 가며 고릅니다. 해변이 많은 지역이라고 여름이 해변으로만
     * 채워지면 고를 것이 없습니다.
     *
     * @param spots 추천순. 같은 종류 안에서는 이 순서를 따르되 사진 있는 곳을 먼저 씁니다.
     */
    fun of(season: Season, spots: List<SpotItem>, limit: Int = 6): List<SeasonPick> {
        val withPhotoFirst = spots.sortedBy { it.imageUrl.isBlank() }
        val queues = RULES.getValue(season).map { rule ->
            rule to withPhotoFirst
                .filter { spot -> rule.codes.any { spot.classCode.startsWith(it) } }
                .iterator()
        }

        val picked = LinkedHashMap<String, SeasonPick>()
        while (picked.size < limit && queues.any { it.second.hasNext() }) {
            for ((rule, queue) in queues) {
                if (picked.size >= limit || !queue.hasNext()) continue
                val spot = queue.next()
                if (spot.contentId !in picked) {
                    picked[spot.contentId] =
                        SeasonPick(spot, season, rule.subject, rule.emoji, rule.tip)
                }
            }
        }
        return picked.values.toList()
    }
}
