package com.youngs.picview.domain.score

import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.spot.Facing
import com.youngs.picview.domain.spot.SpotFactsTable
import com.youngs.picview.ui.model.SpotScoreContext
import com.youngs.picview.util.byBatchim
import kotlin.math.roundToInt

/**
 * 촬영지의 "지금 찍기 좋은 정도"를 0~100 으로 환산합니다.
 *
 * ## 왜 다시 짰나
 *
 * 이전 배점은 100점 중 사진과 직결된 항목이 빛 20점뿐이었습니다. 나머지는
 * 관광공사 정보 갱신일(10점), API 에 대표 사진이 있는지(4점), 사용자와의
 * 거리(10점) 처럼 **사진이 잘 나오는지와 무관한 값**이었습니다. 그래서
 * "정보가 최근에 갱신됐어요" 같은 문장이 점수 근거로 올라왔습니다.
 *
 * 앱은 이미 스팟마다 촬영 특성(방위·최적 시간대·구도)과 계절 절정기를
 * 갖고 있는데 점수 엔진만 그걸 쓰지 않았습니다. 그 정보를 점수의 중심으로
 * 옮겼습니다.
 *
 * ## 배점 (합계 100 기준)
 *
 * | 항목 | 배점 | 사진과의 관계 |
 * |---|---|---|
 * | 빛 구간 적합 | 6 ~ 26 | 지금 빛이 이 장소에 맞는가 |
 * | 방위 적합 | 0 ~ 8 | 해가 있는 쪽과 장소가 바라보는 쪽 |
 * | 계절 적합 | 0 ~ 18 | 단풍·구절초 같은 피사체의 절정기인가 |
 * | 날씨 | -18 ~ +10 | 비는 감점, 눈은 가점. 실내는 비가 오히려 유리 |
 * | 소재 폭 | 0 ~ 30 | 세부 분류별로 담을 수 있는 것의 넓이 |
 * | 머무는 여건 | 0 ~ 6 | 기온. 오래 못 있으면 기다릴 수 없음 |
 * | 접근성 | 1 ~ 4 | 거리. 사진 품질이 아니라 실행 가능성 |
 *
 * 곱셈이 아니라 덧셈입니다. 곱하면 골든아워에 전부 만점 근처로 몰려
 * 상위권 변별력이 사라집니다.
 *
 * [evaluate] 는 항목별 근거까지 돌려줍니다. 추천을 신뢰하려면 "왜 이 점수인지"를
 * 볼 수 있어야 합니다.
 */
object PhotoScoreEngine {

    /** 총점만 필요할 때. */
    fun calculateScore(context: SpotScoreContext): Int = evaluate(context).total

    fun evaluate(context: SpotScoreContext): PhotoScore {
        val factors = listOf(
            subjectFactor(context),
            lightFactor(context),
            facingFactor(context),
            seasonFactor(context),
            weatherFactor(context),
            comfortFactor(context),
            distanceFactor(context)
        )
        val total = factors.sumOf { it.earned }.roundToInt().coerceIn(0, 100)
        return PhotoScore(total, factors)
    }

    // ─────────────────────────── 항목별 ───────────────────────────

    /**
     * 소재 폭 — 이곳에서 담을 수 있는 그림의 넓이. 기준은 [PhotoSubject].
     *
     * 다른 항목은 대부분 "지금"을 보는 값이라 같은 시각에는 비슷비슷합니다.
     * 장소끼리의 차이는 여기서 나므로 배점이 가장 큽니다.
     */
    private fun subjectFactor(c: SpotScoreContext): ScoreFactor {
        val value = PhotoSubject.of(c.spot.classCode, c.spot.contentTypeId)
        return ScoreFactor(
            FactorKind.SUBJECT, value.score, PhotoSubject.MIN, PhotoSubject.MAX, value.reason
        )
    }

    /**
     * 빛 구간 적합 — 지금의 빛이 이 장소가 가장 좋은 시간대와 맞는가.
     *
     * 예전에는 관광지를 "일몰", 나머지를 모두 "오후"로 고정해, 골프장이
     * 아침에도 밤에도 "지금 시간대의 빛과 맞아요"로 관광지를 앞섰습니다.
     * 지금 구간과 [SpotFactsTable] 의 최적 구간을 견줍니다.
     */
    private fun lightFactor(c: SpotScoreContext): ScoreFactor {
        val facts = SpotFactsTable.of(c.spot.title, c.spot.contentTypeId)
        val indoor = facts.facing == Facing.INDOOR
        val matches = c.phase == facts.bestPhase

        val (score, reason) = when {
            indoor && c.isGoldenHour ->
                10.0 to "실내라 골든아워의 덕은 덜 봐요"
            indoor ->
                12.0 to "실내라 시간대를 크게 타지 않아요"
            c.isGoldenHour && matches ->
                26.0 to "지금 골든아워이고 이곳이 가장 좋은 시간대예요"
            c.isGoldenHour ->
                21.0 to "지금 골든아워라 빛이 부드러워요"
            matches ->
                16.0 to "지금 시간대의 빛과 맞아요"
            c.phase == LightPhase.NIGHT ->
                6.0 to "해가 져서 빛이 부족해요"
            facts.bestPhase == LightPhase.SUNSET ->
                11.0 to "해질 무렵에 다시 오면 훨씬 좋아요"
            else ->
                11.0 to "빛 조건은 보통이에요"
        }
        return ScoreFactor(FactorKind.LIGHT, score, 6.0, 26.0, reason)
    }

    /**
     * 방위 적합 — 해가 있는 쪽과 장소가 바라보는 쪽의 관계.
     *
     * 일출에는 동향, 일몰에는 서향이 역광·실루엣이 살아납니다.
     * 이 정보는 API 가 주지 않아 [SpotFactsTable] 에 직접 정리해 둔 값입니다.
     * 대표 촬영지 말고는 분류로 어림한 방위라 배점을 낮게 둡니다.
     */
    private fun facingFactor(c: SpotScoreContext): ScoreFactor {
        val facing = SpotFactsTable.of(c.spot.title, c.spot.contentTypeId).facing

        val (score, reason) = when {
            facing == Facing.INDOOR ->
                3.0 to "실내라 방위를 타지 않아요"
            c.isGoldenHour && facing.name == c.direction ->
                8.0 to "${facing.label}이라 지금 해를 정면으로 받아요"
            facing.name == c.direction ->
                6.0 to "${facing.label}이라 해가 드는 방향이에요"
            facing == Facing.ANY ->
                4.0 to "어느 방향에서든 담을 수 있어요"
            else ->
                3.0 to "${facing.label}이라 지금은 빛이 비껴들어요"
        }
        return ScoreFactor(FactorKind.FACING, score, 0.0, 8.0, reason)
    }

    /**
     * 계절 적합 — 이 장소의 피사체가 지금 절정인가.
     *
     * 내장산 단풍을 한여름에 가면 사진은 평범합니다. 절정기 정보는
     * SeasonHighlights 에 있는데 점수 엔진이 쓰지 않고 있었습니다.
     */
    private fun seasonFactor(c: SpotScoreContext): ScoreFactor {
        // 내장산처럼 신록·계곡·단풍·설경 넷이 같은 이름을 쓰는 곳은 **가장
        // 가까운 절정**으로 봅니다. 목록 첫 항목(신록)만 보면 11월의 내장산이
        // "연둣빛 계곡은 철이 아니에요"로 깎입니다.
        val highlight = c.seasonHighlights
            .filter { c.spot.title.contains(it.spotKeyword) }
            .minByOrNull { it.daysUntilPeak() } ?: return ScoreFactor(
            FactorKind.SEASON, 9.0, 0.0, 18.0, "계절을 크게 타지 않는 곳이에요"
        )

        val days = highlight.daysUntilPeak()
        val (score, reason) = when {
            highlight.isPeakNow() -> 18.0 to "지금이 ${highlight.subject} 절정이에요"
            days <= 14 -> 13.0 to "${days}일 뒤면 ${highlight.subject} 절정이에요"
            days <= 45 -> 7.0 to "${highlight.subject} 철까지는 아직 남았어요"
            else -> 3.0 to "${highlight.subject}${highlight.subject.byBatchim("은", "는")} 지금 철이 아니에요"
        }
        return ScoreFactor(FactorKind.SEASON, score, 0.0, 18.0, reason)
    }

    /**
     * 강수 여부. 실내 위주 스팟은 비 올 때 오히려 유리합니다.
     *
     * 눈은 비와 다릅니다. 비로 묶어 두면 눈 오는 날 내장산 설경이 18점 깎이고
     * 탐방안내소가 1위로 올라옵니다.
     */
    private fun weatherFactor(c: SpotScoreContext): ScoreFactor {
        val type = c.spot.contentTypeId
        val (score, reason) = when {
            c.isRaining == null -> 0.0 to "날씨 정보를 받지 못했어요"
            c.isSnowing && (type == "14" || type == "39") -> 6.0 to "눈이 와도 실내라 편하게 담을 수 있어요"
            c.isSnowing -> 9.0 to "눈이 내려 설경을 담기 좋아요. 길은 미끄러우니 조심하세요"
            !c.isRaining -> 8.0 to "비 걱정이 없어요"
            type == "14" || type == "39" -> 10.0 to "비가 오지만 실내라 오히려 유리해요"
            type == "12" -> -18.0 to "비가 와서 야외 촬영에 불리해요"
            else -> -10.0 to "비가 와서 촬영이 어려워요"
        }
        return ScoreFactor(FactorKind.WEATHER, score, -18.0, 10.0, reason)
    }

    /**
     * 머무는 여건 — 기온.
     *
     * 사진 품질 자체는 아니지만, 빛을 기다릴 수 있느냐를 가릅니다.
     * 삼각대를 펴고 30분을 버텨야 나오는 그림이 있습니다. 배점은 낮게 둡니다.
     */
    private fun comfortFactor(c: SpotScoreContext): ScoreFactor {
        val (score, reason) = when (c.currentTemp) {
            null -> 2.0 to "기온 정보를 받지 못했어요"
            in 15.0..25.0 -> 6.0 to "빛을 기다리기 좋은 기온이에요"
            in 8.0..30.0 -> 3.0 to "조금 덥거나 쌀쌀해요"
            else -> 0.0 to "오래 서 있기 힘든 기온이에요"
        }
        return ScoreFactor(FactorKind.COMFORT, score, 0.0, 6.0, reason)
    }

    /**
     * 접근성. 사진 품질이 아니라 "지금 갈 수 있느냐"입니다.
     * 그래서 배점을 4점으로 낮췄습니다. 거리 단위는 km 입니다.
     */
    private fun distanceFactor(c: SpotScoreContext): ScoreFactor {
        val km = c.userDistance
        val (score, reason) = when {
            km <= 0.0 -> 2.0 to "위치 정보를 켜면 거리까지 반영돼요"
            km <= 2.0 -> 4.0 to "아주 가까워요 (${fmt(km)}km)"
            km <= 5.0 -> 3.5 to "가까워요 (${fmt(km)}km)"
            km <= 10.0 -> 2.5 to "조금 떨어져 있어요 (${fmt(km)}km)"
            km <= 20.0 -> 1.5 to "차로 이동이 필요해요 (${fmt(km)}km)"
            else -> 1.0 to "많이 떨어져 있어요 (${fmt(km)}km)"
        }
        return ScoreFactor(FactorKind.ACCESSIBILITY, score, 1.0, 4.0, reason)
    }

    private fun fmt(km: Double) = "%.1f".format(km)
}
