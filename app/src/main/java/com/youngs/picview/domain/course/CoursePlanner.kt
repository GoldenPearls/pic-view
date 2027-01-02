package com.youngs.picview.domain.course

import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.domain.spot.Facing
import com.youngs.picview.domain.spot.SpotFacts
import com.youngs.picview.domain.spot.SpotFactsTable
import com.youngs.picview.domain.weather.SkyState
import com.youngs.picview.ui.model.SpotItem
import com.youngs.picview.util.LatLng
import com.youngs.picview.util.byBatchim
import com.youngs.picview.util.distanceKmTo
import com.youngs.picview.util.estimateTravelMinutes
import com.youngs.picview.util.roadDistanceKm
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * 출사 코스를 짭니다.
 *
 * 일반 여행 앱의 코스는 "영업시간 안에 몇 군데를 넣을까"의 문제지만,
 * 출사 코스는 **빛을 언제 어디서 받을까**의 문제입니다. 그래서 순서가 반대입니다.
 *
 *   1. 골든아워 슬롯을 먼저 예약한다  ← 하루에 두 번뿐이고 30분씩밖에 없음
 *   2. 그 슬롯에 방위가 맞는 스팟을 꽂는다 (일출↔동향, 일몰↔서향)
 *   3. 한낮에는 실내 스팟을 넣어 강한 빛을 피한다
 *   4. 남은 시간을 포토스코어·이동거리 기준으로 채운다
 *
 * 그날의 하늘 예보를 알면 규칙 셋이 바뀝니다. 해가 가리는 골든아워는 예약하지
 * 않고, 비가 오는 시간에는 실내를, 흐린 낮에는 숲과 물을 먼저 봅니다.
 * 예보는 **순서만** 바꿉니다. 직접 고른 곳을 날씨 때문에 빼지 않습니다.
 *
 * 전부 결정론적 계산입니다. LLM 은 여기서 나온 결과를 설명하는 문장만 씁니다.
 * 그래서 네트워크가 끊기거나 LLM 이 실패해도 코스 자체는 항상 나옵니다.
 */
object CoursePlanner {

    /** 후보로 검토할 상위 스팟 수. 너무 넓히면 이동거리가 터집니다. */
    private const val CANDIDATE_POOL = 40

    fun plan(
        spots: List<SpotItem>,
        sun: SunTimes,
        request: CourseRequest
    ): ShootingCourse {

        val candidates = toCandidates(spots, request)

        if (candidates.isEmpty()) {
            return ShootingCourse(emptyList(), sun, request.travelMode, 0.0)
        }

        val used = mutableSetOf<String>()
        val anchors = pickGoldenAnchors(candidates, sun, request, used)
        val stops = buildTimeline(candidates, anchors, sun, request, used)

        val totalKm = stops.sumOf { it.travelKm }
        return ShootingCourse(stops, sun, request.travelMode, totalKm)
            .withWeather(request.weather)
    }

    private fun toCandidates(spots: List<SpotItem>, request: CourseRequest): List<Candidate> {
        val all = spots
            .mapNotNull { spot ->
                val coords = LatLng.parseOrNull(spot.mapy, spot.mapx) ?: return@mapNotNull null
                Candidate(spot = spot, coords = coords, facts = SpotFactsTable.of(spot))
            }
        val (matching, others) = all.partition { matchesSubjects(it, request.subjects) }

        // "풍경"만 고르면 후보에 실내가 하나도 없어 비를 피할 곳이 없습니다.
        // 비 오는 시간에만 쓸 전시관을 따로 얹어 둡니다. 맛집은 얹지 않습니다.
        val shelters = if (request.weather == null || matching.isEmpty()) emptyList() else others
            .filter { it.spot.contentTypeId == TYPE_CULTURE && it.facts.indoorOption }
            .take(SHELTER_POOL)
            .map { it.copy(shelterOnly = true) }
        return matching.take(CANDIDATE_POOL) + shelters
    }

    // ───────────────────── 1. 골든아워 앵커 ─────────────────────

    /**
     * 골든아워 구간마다 가장 어울리는 스팟을 하나씩 잡아 둡니다.
     * 이 스팟들은 시각이 고정되고, 나머지는 그 사이를 채우게 됩니다.
     */
    private fun pickGoldenAnchors(
        candidates: List<Candidate>,
        sun: SunTimes,
        request: CourseRequest,
        used: MutableSet<String>
    ): List<Anchor> {
        val anchors = mutableListOf<Anchor>()

        sun.upcomingGoldenWindows(request.startTime)
            .filter { it.peak >= request.startTime && it.peak <= request.endTime }
            // 해가 구름에 가린다는 예보면 자리를 떼어 두지 않습니다.
            .filter { request.weather?.hidesSun(it.start, it.end) != true }
            .forEach { window ->
                val preferred = when (window.phase) {
                    LightPhase.SUNRISE -> Facing.EAST
                    else -> Facing.WEST
                }

                val pick = candidates
                    .filter { it.spot.contentId !in used && !it.shelterOnly }
                    // 방위가 맞는 곳 → 그 시간대가 최적인 곳 → 점수 높은 곳 순
                    .sortedWith(
                        compareByDescending<Candidate> { it.facts.facing == preferred }
                            .thenByDescending { it.facts.bestPhase == window.phase }
                            .thenByDescending { it.spot.score }
                    )
                    .firstOrNull { it.facts.facing != Facing.INDOOR }
                    ?: return@forEach

                used += pick.spot.contentId
                anchors += Anchor(
                    candidate = pick,
                    arriveAt = window.start,
                    windowEnd = window.end,
                    phase = window.phase,
                    reason = goldenReason(pick.facts, window.phase)
                )
            }

        return anchors.sortedBy { it.arriveAt }
    }

    // ───────────────────── 2. 타임라인 채우기 ─────────────────────

    /**
     * 시각은 자정부터 센 **분**으로 셉니다. LocalTime 은 자정을 넘기면
     * 되감겨서, 밤 코스에서 "끝나는 시각보다 이르다"가 참이 됩니다.
     */
    private fun buildTimeline(
        candidates: List<Candidate>,
        anchors: List<Anchor>,
        sun: SunTimes,
        request: CourseRequest,
        used: MutableSet<String>
    ): List<CourseStop> {

        val stops = mutableListOf<CourseStop>()
        val end = request.endTime.minuteOfDay()
        var cursor = request.startTime.minuteOfDay()
        var previous: Candidate? = null
        val anchorQueue = ArrayDeque(anchors)

        // 골든아워 자리는 먼저 떼어 둡니다.
        // 이렇게 하지 않으면 채우기 스팟이 maxStops 를 다 써버려서
        // 정작 하루의 하이라이트인 일몰 스팟이 코스에서 빠집니다.
        var fillerBudget = (request.maxStops - anchors.size).coerceAtLeast(0)

        while (stops.size < request.maxStops && cursor < end) {
            val anchor = anchorQueue.firstOrNull()

            val filler = if (fillerBudget > 0) {
                pickFiller(candidates, used, previous, sun, request, cursor, end, anchor)
            } else null

            if (filler != null) {
                val travel = travelBetween(previous, filler, request)
                val arriveAt = cursor + travel.minutes
                val phase = sun.phaseAt(arriveAt.toTime())
                used += filler.spot.contentId
                fillerBudget--
                stops += toStop(
                    filler, arriveAt, phase, travel,
                    reasonFor(filler.facts, phase), isHighlight = false, request
                )
                previous = filler
                cursor = arriveAt + stayOf(filler, request)
                continue
            }

            // 앵커 앞에 더 들어갈 곳이 없으면 앵커로 갑니다.
            if (anchor == null) break
            anchorQueue.removeFirst()

            // 늦게 닿으면 늦은 시각을 그대로 적습니다. 예전에는 출발보다 이른
            // 도착 시각이나, 이동 시간으로는 닿을 수 없는 시각이 나왔습니다.
            val travel = travelBetween(previous, anchor.candidate, request)
            val arriveAt = maxOf(anchor.arriveAt.minuteOfDay(), cursor + travel.minutes)
            if (arriveAt > anchor.windowEnd.minuteOfDay() - MIN_GOLDEN_MINUTES) {
                // 빛이 다 간 뒤에 닿는 곳은 넣지 않고, 자리는 다른 곳에 돌려줍니다.
                used -= anchor.candidate.spot.contentId
                fillerBudget++
                continue
            }
            stops += toStop(
                anchor.candidate, arriveAt, anchor.phase, travel,
                anchor.reason, isHighlight = true, request
            )
            previous = anchor.candidate
            cursor = arriveAt + stayOf(anchor.candidate, request)
        }

        return stops
    }

    /**
     * 빈 슬롯에 넣을 스팟 선정.
     * 지금 빛 구간에 어울리는지 + 가까운지 + 점수 순으로 고릅니다.
     *
     * 다 찍고 다음 앵커까지 가는 시간까지 셈해, 골든아워에 늦게 만드는 곳은
     * 처음부터 후보에서 뺍니다.
     */
    private fun pickFiller(
        candidates: List<Candidate>,
        used: Set<String>,
        previous: Candidate?,
        sun: SunTimes,
        request: CourseRequest,
        cursor: Int,
        end: Int,
        anchor: Anchor?
    ): Candidate? {
        val slotEnd = anchor?.arriveAt?.minuteOfDay() ?: end
        if (slotEnd - cursor < MIN_SLOT_MINUTES) return null
        val phase = sun.phaseAt(cursor.toTime())

        return candidates
            .asSequence()
            .filter { it.spot.contentId !in used }
            .filter { candidate ->
                val arriveAt = cursor + travelBetween(previous, candidate, request).minutes
                val leaveAt = arriveAt + stayOf(candidate, request)
                val onward = anchor
                    ?.let { travelBetween(candidate, it.candidate, request).minutes } ?: 0
                arriveAt < end && leaveAt + onward <= slotEnd + STAY_TOLERANCE &&
                    (!candidate.shelterOnly || isShelterAt(candidate, arriveAt, request))
            }
            .sortedWith(
                // 1) 지금 빛과 하늘에 맞는가 (한낮엔 실내, 그 외엔 야외, 비 오면 실내)
                compareByDescending<Candidate> {
                    val travel = travelBetween(previous, it, request).minutes
                    fitness(it, cursor + travel, travel, phase, request)
                }
                    // 2) 직전과 같은 카테고리는 뒤로 미룹니다.
                    //    이게 없으면 한낮에 음식점·찻집만 세 곳 연속으로 붙어서
                    //    출사 코스가 아니라 카페 투어가 됩니다.
                    .thenBy { it.spot.contentTypeId == previous?.spot?.contentTypeId }
                    // 3) 비슷하게 가까우면(10분 단위) 점수가 높은 쪽입니다.
                    .thenBy { travelBetween(previous, it, request).minutes / NEAR_STEP_MINUTES }
                    .thenByDescending { it.spot.score }
            )
            .firstOrNull()
    }

    // ───────────────────── 3. 완성된 코스 손보기 ─────────────────────

    /**
     * [index] 번째 정거장만 다른 곳으로 바꿉니다. 나머지의 시각은 그대로 둡니다.
     *
     * @param skip 이미 보여 줘서 다시 권하지 않을 곳
     * @return 그 시간에 갈 만한 다른 곳이 없으면 null
     */
    fun replaceStop(
        course: ShootingCourse,
        index: Int,
        spots: List<SpotItem>,
        request: CourseRequest,
        skip: Set<String> = emptySet()
    ): ShootingCourse? {
        val old = course.stops.getOrNull(index) ?: return null
        val before = course.stops.getOrNull(index - 1)
        val after = course.stops.getOrNull(index + 1)
        val from = before?.toCandidate()
        val to = after?.toCandidate()
        val taken = course.stops.map { it.spot.contentId }.toSet() + skip

        // 앞 정거장을 떠난 뒤부터 다음 정거장에 닿을 때까지가 이 자리의 몫입니다.
        val limit = after?.arriveAt?.minuteOfDay()
            ?: maxOf(request.endTime.minuteOfDay(), old.leaveAt.minuteOfDay())

        data class Option(
            val candidate: Candidate, val travel: Travel, val onward: Int,
            val arriveAt: Int, val stay: Int
        )

        val pick = toCandidates(spots, request)
            .filter { it.spot.contentId !in taken }
            .filter { !old.isHighlight || (it.facts.facing != Facing.INDOOR && !it.shelterOnly) }
            .mapNotNull { candidate ->
                val travel = travelBetween(from, candidate, request)
                val departAt = (before?.leaveAt ?: request.startTime).minuteOfDay()
                val earliest = departAt + travel.minutes
                val arriveAt = maxOf(old.arriveAt.minuteOfDay(), earliest)
                val onward = to?.let { travelBetween(candidate, it, request).minutes } ?: 0
                val stay = minOf(stayOf(candidate, request), limit - onward - arriveAt)
                if (stay < MIN_SLOT_MINUTES) null else Option(candidate, travel, onward, arriveAt, stay)
            }
            .filter { !old.isHighlight || course.sun.phaseAt(it.arriveAt.toTime()) == old.phase }
            .filter { !it.candidate.shelterOnly || isShelterAt(it.candidate, it.arriveAt, request) }
            .sortedWith(
                compareByDescending<Option> {
                    if (old.isHighlight) {
                        if (it.candidate.facts.facing == old.facts.facing) 1 else 0
                    } else {
                        fitness(it.candidate, it.arriveAt, it.travel.minutes, old.phase, request)
                    }
                }
                    // 오는 길과 다음으로 가는 길을 함께 봅니다. 첫 정거장은 오는 길이 0 이라
                    // 이것만 보면 동선 밖 먼 곳을 권합니다.
                    .thenBy { (it.travel.minutes + it.onward) / NEAR_STEP_MINUTES }
                    .thenByDescending { it.candidate.spot.score }
            )
            .firstOrNull() ?: return null

        val phase = course.sun.phaseAt(pick.arriveAt.toTime())
        val replaced = CourseStop(
            spot = pick.candidate.spot,
            facts = pick.candidate.facts,
            arriveAt = pick.arriveAt.toTime(),
            leaveAt = (pick.arriveAt + pick.stay).toTime(),
            phase = phase,
            travelMinutes = pick.travel.minutes,
            travelKm = pick.travel.km,
            reason = if (old.isHighlight) goldenReason(pick.candidate.facts, phase)
            else reasonFor(pick.candidate.facts, phase),
            isHighlight = old.isHighlight
        )
        return course.withStops(
            course.stops.toMutableList().also { it[index] = replaced }, request
        )
    }

    /** [index] 번째 정거장을 뺍니다. 남은 곳의 시각은 그대로입니다. */
    fun removeStop(course: ShootingCourse, index: Int, request: CourseRequest): ShootingCourse {
        if (index !in course.stops.indices) return course
        return course.withStops(course.stops.filterIndexed { i, _ -> i != index }, request)
    }

    /** 정거장이 바뀐 뒤 이동 시간과 거리를 새 이웃 기준으로 다시 맞춥니다. */
    private fun ShootingCourse.withStops(
        next: List<CourseStop>,
        request: CourseRequest
    ): ShootingCourse {
        val linked = next.mapIndexed { i, stop ->
            val travel = travelBetween(
                next.getOrNull(i - 1)?.toCandidate(), stop.toCandidate() ?: return@mapIndexed stop,
                request
            )
            stop.copy(travelMinutes = travel.minutes, travelKm = travel.km)
        }
        return copy(stops = linked, totalDistanceKm = linked.sumOf { it.travelKm })
            .withWeather(request.weather)
    }

    private fun CourseStop.toCandidate(): Candidate? =
        LatLng.parseOrNull(spot.mapy, spot.mapx)?.let { Candidate(spot, it, facts) }

    // ───────────────────── 하늘 예보 ─────────────────────

    /** 그곳에 머무는 동안의 하늘. 모르면 null 입니다. */
    private fun skyDuring(candidate: Candidate, arriveAt: Int, request: CourseRequest): SkyState? =
        request.weather
            ?.during(arriveAt.toTime(), (arriveAt + stayOf(candidate, request)).toTime())?.sky

    /** 비를 피해 들어갈 만한 때인지. 전시관은 저녁이면 닫습니다. */
    private fun isShelterAt(candidate: Candidate, arriveAt: Int, request: CourseRequest): Boolean =
        candidate.facts.indoorOption &&
            skyDuring(candidate, arriveAt, request)?.isWet == true &&
            (candidate.spot.contentTypeId == TYPE_FOOD || arriveAt in SHELTER_HOURS)

    /**
     * 그 시각의 빛과 하늘에 얼마나 맞는지. 클수록 먼저 봅니다.
     *
     * 예보를 모르거나 하늘이 열려 있으면 빛만 봅니다.
     */
    private fun fitness(
        candidate: Candidate,
        arriveAt: Int,
        travelMinutes: Int,
        phase: LightPhase,
        request: CourseRequest
    ): Int {
        val byLight = if (fitsPhase(candidate.facts, phase)) 1 else 0
        val sky = skyDuring(candidate, arriveAt, request) ?: return byLight
        return when {
            sky.isWet -> if (isShelterAt(candidate, arriveAt, request)) 1 else 0
            !sky.hidesSun || !phase.isDaylight -> byLight
            candidate.facts.facing == Facing.INDOOR -> 0
            // 흐린 날 좋은 곳이라도 한참 돌아가게 하지는 않습니다. 사진이 없는 곳은
            // 어떤 곳인지 보여 줄 수 없어 앞세우지 않습니다.
            SpotFactsTable.overcastNote(candidate.spot) != null &&
                candidate.spot.imageUrl.isNotBlank() &&
                travelMinutes <= OVERCAST_DETOUR_MINUTES -> 2
            else -> 1
        }
    }

    /** 이 스팟이 지금 빛에 어울리는지. */
    private fun fitsPhase(facts: SpotFacts, phase: LightPhase): Boolean = when {
        // 한낮에는 '실내를 찍는 곳'뿐 아니라 '실내로 들어갈 수 있는 곳'까지 허용합니다.
        // INDOOR 만 허용하면 후보가 음식점밖에 안 남아서 카페 투어가 됩니다.
        phase == LightPhase.MIDDAY -> facts.indoorOption
        phase == LightPhase.NIGHT -> facts.bestPhase == LightPhase.BLUE_DUSK ||
                facts.bestPhase == LightPhase.NIGHT
        else -> facts.facing != Facing.INDOOR
    }

    /**
     * 코스 카드에 붙는 한 줄.
     *
     * 스팟의 고유 촬영 팁(facts.note)은 **그 스팟의 최적 시간대에 배치됐을 때만**
     * 씁니다. 그러지 않으면 오후에 넣어 놓고 "오전이 가장 깔끔해요" 같은
     * 앞뒤 안 맞는 문구가 나옵니다.
     *
     * 최적 시간이 아닐 때 예전에는 [LightPhase.hint] 를 그대로 썼습니다.
     * 그런데 그것은 "삼각대가 필요해요"처럼 **장비 조건**이라, 코스의 세
     * 칸이 나란히 "삼각대가 필요해요"로 채워지면 왜 여기를 가는지가
     * 사라집니다. 대신 그 빛에 **무엇이 찍히는지**([LightPhase.subject])를
     * 말합니다.
     */
    private fun reasonFor(facts: SpotFacts, phase: LightPhase): String = when {
        phase == facts.bestPhase -> facts.note
        !fitsPhase(facts, phase) ->
            "${phase.label}엔 ${phase.subject}" +
                phase.subject.byBatchim("을", "를") + " 노려보세요"
        else -> "${phase.subject}${phase.subject.byBatchim("을", "를")} 담기 좋아요"
    }

    /** 골든아워 정거장의 한 줄. 그 곳의 팁이 이 빛의 것이면 팁을 씁니다. */
    private fun goldenReason(facts: SpotFacts, phase: LightPhase): String =
        if (phase == facts.bestPhase) facts.note
        else "${phase.hint}. ${phase.subject}${phase.subject.byBatchim("을", "를")} 담아 보세요"

    private fun matchesSubjects(candidate: Candidate, subjects: Set<Subject>): Boolean {
        if (subjects.isEmpty()) return true
        val type = candidate.spot.contentTypeId ?: return false
        return subjects.any { type in it.contentTypeIds }
    }

    private fun travelBetween(
        from: Candidate?,
        to: Candidate,
        request: CourseRequest
    ): Travel {
        val start = from?.coords ?: request.origin ?: return Travel(0, 0.0)
        val straight = start.distanceKmTo(to.coords)
        // 표시 거리도 시간과 같은 기준(도로 환산)으로 맞춥니다.
        return Travel(
            minutes = estimateTravelMinutes(straight, request.travelMode),
            km = roadDistanceKm(straight)
        )
    }

    private fun toStop(
        candidate: Candidate,
        arriveAt: Int,
        phase: LightPhase,
        travel: Travel,
        reason: String,
        isHighlight: Boolean,
        request: CourseRequest
    ) = CourseStop(
        spot = candidate.spot,
        facts = candidate.facts,
        arriveAt = arriveAt.toTime(),
        leaveAt = (arriveAt + stayOf(candidate, request)).toTime(),
        phase = phase,
        travelMinutes = travel.minutes,
        travelKm = travel.km,
        reason = reason,
        isHighlight = isHighlight
    )

    /**
     * 이 장소에 머무는 시간(분).
     *
     * 스팟마다 정해 둔 기본 체류 시간에 인원 배수를 곱합니다. 가족이 함께면
     * 같은 곳이라도 더 오래 걸리므로, 같은 시간에 도는 곳이 자연스럽게 줄어듭니다.
     */
    private fun stayOf(candidate: Candidate, request: CourseRequest): Int =
        (candidate.facts.stayMinutes * request.stayFactor).roundToInt()

    private fun LocalTime.minuteOfDay(): Int = hour * 60 + minute

    private fun Int.toTime(): LocalTime =
        coerceIn(0, LAST_MINUTE).let { LocalTime.of(it / 60, it % 60) }

    private const val MIN_SLOT_MINUTES = 30

    /** 체류 시간이 슬롯보다 조금 길어도 허용하는 여유(분). */
    private const val STAY_TOLERANCE = 20

    /** 골든아워가 이만큼도 안 남았으면 골든아워 정거장으로 세우지 않습니다(분). */
    private const val MIN_GOLDEN_MINUTES = 10

    /** 이 단위 안의 이동 시간 차이는 같은 거리로 봅니다(분). */
    private const val NEAR_STEP_MINUTES = 10

    /** 흐린 날 숲과 물을 찾아 이만큼까지는 돌아갑니다(분). */
    private const val OVERCAST_DETOUR_MINUTES = 40

    /** 비를 피해 전시관에 닿아도 되는 시각. 대개 18시에 닫습니다. */
    private val SHELTER_HOURS = 9 * 60..16 * 60 + 30

    private const val SHELTER_POOL = 15
    private const val TYPE_CULTURE = "14"
    private const val TYPE_FOOD = "39"

    private const val LAST_MINUTE = 23 * 60 + 59

    private data class Candidate(
        val spot: SpotItem,
        val coords: LatLng,
        val facts: SpotFacts,
        /** 고른 피사체는 아니지만 비 오는 시간에만 넣을 수 있는 실내인지. */
        val shelterOnly: Boolean = false
    )

    private data class Anchor(
        val candidate: Candidate,
        val arriveAt: LocalTime,
        val windowEnd: LocalTime,
        val phase: LightPhase,
        val reason: String
    )

    private data class Travel(val minutes: Int, val km: Double)
}
