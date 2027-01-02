package com.youngs.picview.ui.course

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.youngs.picview.data.repository.CourseRepository
import com.youngs.picview.domain.course.CoursePlanner
import com.youngs.picview.domain.course.CourseRequest
import com.youngs.picview.domain.course.CourseStop
import com.youngs.picview.domain.course.Narrators
import com.youngs.picview.domain.course.ShootingCourse
import com.youngs.picview.domain.course.TemplateNarrator
import com.youngs.picview.domain.light.SunCalculator
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.domain.region.placeRegion
import com.youngs.picview.domain.weather.DayForecast
import com.youngs.picview.domain.weather.Forecast
import com.youngs.picview.ui.model.SpotItem
import com.youngs.picview.util.LatLng
import com.youngs.picview.util.UserLocation
import kotlinx.coroutines.launch

/** 코스 저장 진행 상태. */
enum class SaveState { IDLE, SUCCESS, FAILED }

/**
 * 출사 코스 생성·저장 상태.
 *
 * 코스는 [CoursePlanner] 가 즉시(동기) 만들고, 설명 문구만 나중에 붙습니다.
 * 그래서 LLM 응답을 기다리는 동안에도 타임라인은 이미 화면에 떠 있습니다.
 */
class CourseViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = CourseRepository(app)

    private val _course = MutableLiveData<ShootingCourse?>()
    val course: LiveData<ShootingCourse?> = _course

    private val _narration = MutableLiveData<String>()
    val narration: LiveData<String> = _narration

    /** 설명 문구를 생성하는 중인지. 타임라인 표시와는 무관합니다. */
    private val _narrating = MutableLiveData(false)
    val narrating: LiveData<Boolean> = _narrating

    /**
     * 저장 결과. 화면이 한 번 소비하고 [SaveState.IDLE] 로 되돌립니다.
     *
     * nullable LiveData(`MutableLiveData<Boolean?>`) 대신 열거형을 쓰는 이유:
     * lint 의 NullSafeMutableLiveData 가 nullable 타입 인자를 인식하지 못해
     * `value = null` 을 fatal 로 잡고 **릴리즈 빌드를 통째로 막습니다**.
     * 상태가 셋(대기·성공·실패)이라 열거형이 의미상으로도 더 정확합니다.
     */
    private val _saved = MutableLiveData(SaveState.IDLE)
    val saved: LiveData<SaveState> = _saved

    /**
     * 이 코스의 출사 예정일. [generate] 를 부른 화면이 넘겨 줍니다.
     *
     * 결과 화면도 이 값을 읽습니다 — 날짜가 안 보이면 내일 새벽 코스를
     * 오늘 밤에 짜 놓고도 언제 것인지 알 수 없습니다.
     */
    var planDate: java.time.LocalDate = java.time.LocalDate.now()
        private set

    /**
     * 마지막 생성에 쓴 재료.
     *
     * 결과 화면에서 날짜·시각만 바꿔 다시 짤 수 있어야 하는데, 그러려면
     * 촬영지 풀과 나머지 조건(동행·체류·이동·목적)을 그대로 들고 있어야
     * 합니다. 없으면 입력 화면까지 되돌아가 처음부터 고르게 됩니다.
     */
    private var lastSpots: List<SpotItem> = emptyList()
    private var lastRequest: CourseRequest? = null

    /**
     * 고른 지역의 예보. 화면이 받는 대로 넘겨 줍니다.
     *
     * 이미 짠 코스의 장소는 바꾸지 않습니다. 보고 있는 동안 정거장이 저절로
     * 바뀌면 안 됩니다. 다음에 바꾸거나 다시 짤 때부터 씁니다.
     */
    var forecast: Forecast = Forecast.NONE
        set(value) {
            field = value
            lastRequest = lastRequest?.copy(weather = weatherOn(planDate, lastSpots))
        }

    /** 이 장소들이 있는 지역의 그날 예보. 다른 지역이거나 먼 날이면 null 입니다. */
    fun weatherOn(date: java.time.LocalDate, spots: List<SpotItem>): DayForecast? =
        spots.firstOrNull()?.let { forecast.on(date, it.placeRegion().key) }

    /** 결과 화면에서 날짜·시각을 고칠 수 있는 상태인지. 저장된 코스는 불가. */
    val canReschedule: Boolean get() = lastRequest != null

    /**
     * 지금 코스의 출발 시각. 날짜를 바꿔도 시각은 그대로 이어 갑니다.
     *
     * 출발지를 알면 첫 도착에 맞춰 실제로 나서야 하는 시각입니다. 07:10 에
     * 나가도 된다고 했어도 일출까지 17분 거리면 07:24 라고 말합니다.
     */
    val startTime: java.time.LocalTime?
        get() = lastRequest?.let { request ->
            _course.value?.takeIf { request.origin != null }?.departAt() ?: request.startTime
        }

    /** 다시 짜는 중인지. 천문 조회가 끼어 있어 즉시 끝나지 않습니다. */
    private val _rescheduling = MutableLiveData(false)
    val rescheduling: LiveData<Boolean> = _rescheduling

    // ───────────────────── 직접 고른 촬영지 ─────────────────────

    /**
     * 사용자가 코스에 담은 촬영지의 contentId.
     *
     * **장소는 내가, 순서는 빛이.** 지금까지 코스는 전부 앱이 짜 줬습니다.
     * 조건만 고르고 결과를 받는 구조라 "나는 여기랑 여기만 갈래"가 안 됐고,
     * 찜을 해 둬도 그 찜한 곳으로 코스를 만들 수가 없었습니다.
     *
     * 그렇다고 순서까지 손으로 짜게 하면 이 앱의 전제가 무너집니다 —
     * 골든아워는 하루에 두 번, 30분씩뿐이라 그 자리를 사람이 정하면
     * 빛을 계산하는 뜻이 사라집니다. 그래서 **고르는 것은 사람, 세우는
     * 것은 빛**으로 나눴습니다. 여기 담긴 곳만 [CoursePlanner] 에 넘기면
     * 나머지 배치 규칙은 그대로 돕니다.
     *
     * 화면을 오가며 유지돼야 해서 ViewModel 이 들고 있습니다. 찜과는
     * 별개입니다 — 찜은 "언젠가 갈 곳", 이것은 "이번에 갈 곳"입니다.
     */
    private val _pickedIds = MutableLiveData<Set<String>>(emptySet())
    val pickedIds: LiveData<Set<String>> = _pickedIds

    /** 다른 지역에서 담은 곳은 새 지역의 코스에 섞지 않습니다. */
    fun clearForNewRegion() {
        _pickedIds.value = emptySet()
    }

    val pickedCount: Int get() = _pickedIds.value?.size ?: 0

    fun isPicked(contentId: String): Boolean =
        _pickedIds.value?.contains(contentId) == true

    /**
     * 담은 곳의 정보. 찜 목록에서 담은 곳은 홈 목록에 없을 수 있어, id 만
     * 들고 있으면 코스를 짤 때 조용히 사라졌습니다.
     */
    private val pickedSpots = mutableMapOf<String, SpotItem>()

    fun togglePicked(spot: SpotItem) {
        val contentId = spot.contentId
        pickedSpots[contentId] = spot
        val current = _pickedIds.value.orEmpty().toMutableSet()
        if (!current.remove(contentId)) current.add(contentId)
        _pickedIds.value = current
    }

    fun clearPicked() {
        _pickedIds.value = emptySet()
    }

    /**
     * 코스를 짤 촬영지 풀.
     *
     * 담은 곳이 있으면 그것만, 없으면 목록 전체입니다. 담은 곳이 하나뿐일
     * 때도 그대로 씁니다 — "이 한 곳만 제대로 보고 오겠다"도 코스입니다.
     */
    fun poolFor(all: List<SpotItem>): List<SpotItem> {
        val picked = _pickedIds.value.orEmpty()
        if (picked.isEmpty()) return all
        val known = all.filter { it.contentId in picked }
        val knownIds = known.map { it.contentId }.toSet()
        return known + picked.filter { it !in knownIds }.mapNotNull { pickedSpots[it] }
    }

    /**
     * 담았는데 코스에 못 들어간 곳.
     *
     * [CoursePlanner] 는 시간 안에 들어가는 곳만 세웁니다. 세 곳을 담았는데
     * 두 곳만 나오면 **말해 주지 않는 한 버그로 보입니다.** 빠진 곳과 그
     * 까닭을 화면이 직접 밝히게 하려고 남겨 둡니다.
     *
     * 담은 곳이 없으면(전체에서 짠 코스면) 빈 목록입니다 — 그때는 애초에
     * "다 넣어 달라"는 약속이 없었으니 빠졌다는 말도 성립하지 않습니다.
     */
    private val _droppedPicks = MutableLiveData<List<SpotItem>>(emptyList())
    val droppedPicks: LiveData<List<SpotItem>> = _droppedPicks

    /** 이 코스에 꼭 들어가야 하는 곳. 담은 곳이거나, 저장한 코스의 원래 정거장입니다. */
    private var promised: Set<String> = emptySet()
    val promisedCount: Int get() = promised.size

    private fun updateDroppedPicks(course: ShootingCourse) {
        val placed = course.stops.map { it.spot.contentId }.toSet()
        _droppedPicks.value = lastSpots.filter {
            it.contentId in promised && it.contentId !in placed
        }
    }

    fun generate(
        spots: List<SpotItem>,
        sun: SunTimes,
        request: CourseRequest,
        date: java.time.LocalDate = java.time.LocalDate.now()
    ) {
        promised = _pickedIds.value.orEmpty()
        plan(spots, sun, request, date)
    }

    private fun plan(
        spots: List<SpotItem>,
        sun: SunTimes,
        request: CourseRequest,
        date: java.time.LocalDate
    ) {
        planDate = date
        swappedOut.clear()
        lastSpots = spots
        lastRequest = request

        val result = CoursePlanner.plan(spots, sun, request)
        _course.value = result
        _saved.value = SaveState.IDLE
        updateDroppedPicks(result)

        if (result.isEmpty) {
            _narration.value = ""
            return
        }

        _narrating.value = true

        narrationJob?.cancel()
        narrationJob = viewModelScope.launch {
            // 규칙 기반 설명을 먼저 보여 주고, LLM 문구가 오면 갈아끼웁니다.
            // 이렇게 하면 LLM 이 느리거나 실패해도 화면이 비어 보이지 않습니다.
            //
            // 여기에 fallbackSummary() 를 쓰면 안 됩니다. 그 문구는 아래 통계 칩
            // ("5곳 · 5시간 29분 · 20km")에 이미 쓰이고 있어서, 같은 줄이
            // 카드에 두 번 겹쳐 보입니다.
            _narration.value = TemplateNarrator.narrate(result)
            // 널 가능성을 LiveData 대입 전에 끝내 둡니다.
            // 대입식에 nullable 값이 흘러 들어가면 lint 의 NullSafeMutableLiveData 가
            // 널 검사(`!= null`, `isNullOrBlank()`)를 따라가지 못해 오탐을 내고,
            // 그 오탐 하나로 릴리즈 빌드가 통째로 막힙니다.
            val text: String = runCatching { Narrators.default.narrate(result) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                .orEmpty()

            if (text.isNotEmpty()) _narration.value = text
            _narrating.value = false
        }
    }

    /**
     * 저장한 코스를 화면에 올리면서 **다시 짤 재료도 되살립니다.**
     *
     * 처음에는 저장한 코스의 날짜를 못 고치게 막았습니다. 조건(촬영지 풀 ·
     * 동행 · 체류)이 저장돼 있지 않아 다시 짤 수 없다고 봤기 때문입니다.
     * 그런데 "이건 내일 하자"가 가장 자주 생기는 자리가 바로 저장해 둔
     * 코스입니다. 막아 두면 정작 필요한 곳에서 못 쓰게 됩니다.
     *
     * 없는 것은 되살릴 수 있는 만큼만 되살립니다.
     *   · 촬영지 풀 — 지금 목록 전체로 갈음합니다
     *   · 출발·종료 시각 — 첫 정거장 도착과 마지막 정거장 출발에서 역산
     *   · 이동 수단 — 저장돼 있습니다
     *   · 곳 수 — 저장된 정거장 수를 그대로 상한으로 둡니다
     *   · 동행·촬영 목적 — 남아 있지 않아 기본값(전체)으로 둡니다
     *
     * 다시 짠 결과는 저장본을 덮어쓰지 않습니다. 새 코스로 화면에 뜨고,
     * 마음에 들면 사용자가 다시 저장합니다.
     */
    fun adoptSaved(
        course: ShootingCourse,
        date: java.time.LocalDate,
        summary: String,
        spots: List<SpotItem>
    ) {
        planDate = date
        // 다시 짤 때의 풀은 **저장한 코스의 그 장소들**입니다. 목록 전체로
        // 두면 "내일로" 한 번에 충무공원 코스가 구절초 정원 코스로 바뀌어
        // 저장한 계획과 아무 상관없는 코스가 됩니다. 목록에서 못 찾은 곳은
        // 저장본의 정거장 정보로 대신합니다.
        val savedIds = course.stops.map { it.spot.contentId }.toSet()
        val fromList = spots.filter { it.contentId in savedIds }
        val missing = course.stops.map { it.spot }
            .filter { stop -> fromList.none { it.contentId == stop.contentId } }
        lastSpots = fromList + missing
        // 이전에 '직접 고르기'로 담아 둔 것은 이 코스와 무관합니다. 지우지는
        // 않습니다. 저장한 코스를 열어 봤다고 고르던 것이 사라지면 안 됩니다.
        promised = savedIds
        swappedOut.clear()
        narrationJob?.cancel()
        _narrating.value = false

        // 저장할 때 출발지에서 걸린 시간이 있었으면, 지금 위치가 가까울 때만 이어 씁니다.
        val origin = course.stops.firstOrNull()?.takeIf { it.travelMinutes > 0 }
            ?.let { LatLng.parseOrNull(it.spot.mapy, it.spot.mapx) }
            ?.let { UserLocation.startNear(it, course.travelMode) }
        val start = if (origin != null) course.departAt() else course.startTime
        val end = course.endTime
        lastRequest = if (lastSpots.isEmpty() || start == null || end == null || end <= start) {
            // 되살릴 수 없으면 조용히 못 고치는 상태로 둡니다.
            // 반쯤 복원한 조건으로 엉뚱한 코스를 내놓는 것보다 낫습니다.
            null
        } else {
            CourseRequest(
                startTime = start,
                endTime = end,
                travelMode = course.travelMode,
                maxStops = course.stops.size.coerceAtLeast(1),
                origin = origin,
                weather = weatherOn(date, lastSpots)
            )
        }

        _course.value = course
        _narration.value = summary
        _saved.value = SaveState.IDLE
        _droppedPicks.value = emptyList()
    }

    /** 앞 코스의 설명이 늦게 도착해 새 코스에 붙지 않게, 새로 짤 때 끊습니다. */
    private var narrationJob: kotlinx.coroutines.Job? = null

    /** 바꾸기로 이미 내보낸 곳. 두 곳이 번갈아 나오지 않게 합니다. */
    private val swappedOut = mutableSetOf<String>()

    /**
     * 한 정거장만 다른 곳으로 바꿉니다.
     *
     * @return 그 시간에 갈 만한 곳이 없으면 false
     */
    fun swapStop(stop: CourseStop, all: List<SpotItem>): Boolean {
        val course = _course.value ?: return false
        val request = lastRequest ?: return false
        val index = course.indexOf(stop)
        val oldId = stop.spot.contentId

        val next = CoursePlanner.replaceStop(course, index, all, request, swappedOut + oldId)
            // 다 돌아봤으면 처음 것부터 다시 권합니다.
            ?: CoursePlanner.replaceStop(course, index, all, request, setOf(oldId))
            ?: return false
        swappedOut += oldId
        applyEdit(next, oldId)
        return true
    }

    /** 한 정거장을 뺍니다. 마지막 한 곳은 빼지 않습니다. */
    fun removeStop(stop: CourseStop) {
        val course = _course.value ?: return
        val request = lastRequest ?: return
        if (course.stops.size <= 1) return
        applyEdit(CoursePlanner.removeStop(course, course.indexOf(stop), request), stop.spot.contentId)
    }

    /** 집을 나서는 시각. 첫 도착에서 거기까지 가는 시간을 뺍니다. */
    private fun ShootingCourse.departAt(): java.time.LocalTime? = stops.firstOrNull()?.let {
        val depart = it.arriveAt.minusMinutes(it.travelMinutes.toLong())
        if (depart > it.arriveAt) it.arriveAt else depart
    }

    private fun ShootingCourse.indexOf(stop: CourseStop) =
        stops.indexOfFirst { it.spot.contentId == stop.spot.contentId }

    private fun applyEdit(next: ShootingCourse, leftId: String) {
        // 스스로 뺀 곳을 "못 들어갔어요"라고 말하지 않습니다.
        promised = promised - leftId
        // 날짜를 바꿔 다시 짤 때도 손본 구성이 이어지게 합니다.
        lastSpots = next.stops.map { it.spot }
        lastRequest = lastRequest?.let {
            it.copy(startTime = next.departAt() ?: it.startTime, maxStops = next.stops.size)
        }
        _saved.value = SaveState.IDLE

        narrationJob?.cancel()
        _narrating.value = false
        narrationJob = viewModelScope.launch {
            _narration.value = TemplateNarrator.narrate(next)
        }
        _course.value = next
    }

    /**
     * 날짜·출발 시각만 바꿔 같은 조건으로 다시 짭니다.
     *
     * 결과를 보고 나서야 "한 시간 늦게 나갈걸", "이건 내일 하자"가 생깁니다.
     * 그때마다 입력 화면으로 되돌아가 동행·체류·이동·목적을 다시 고르게
     * 하면 아무도 고치지 않습니다. 나머지 조건은 그대로 두고 둘만 바꿉니다.
     *
     * 고른 날짜의 일출·일몰을 새로 계산하는 것이 핵심입니다. 오늘 값을
     * 그대로 쓰면 몇 주 뒤 코스의 골든아워 슬롯이 통째로 어긋납니다
     * (정읍 일몰은 8월 19:34, 12월 17:25).
     *
     * @param fallbackSun 장소의 좌표를 몰라 계산하지 못할 때 쓸 값(대개 오늘 것).
     */
    fun reschedule(
        date: java.time.LocalDate,
        startAt: java.time.LocalTime,
        fallbackSun: SunTimes
    ) {
        val base = lastRequest ?: return
        val spots = lastSpots
        if (spots.isEmpty()) return

        _rescheduling.value = true

        viewModelScope.launch {
            val sun = sunTimesFor(spots, date) ?: fallbackSun

            // 체류 시간(끝 - 시작)은 유지한 채 시작만 옮깁니다.
            // 자정을 넘기면 LocalTime 이 되감기므로 23:30 에서 끊습니다.
            val span = java.time.Duration.between(base.startTime, base.endTime).toMinutes()
            val end = startAt.plusMinutes(span)
                .takeIf { it > startAt } ?: java.time.LocalTime.of(23, 30)

            _rescheduling.value = false
            val next = base.copy(
                startTime = startAt, endTime = end, weather = weatherOn(date, spots)
            )
            plan(spots, sun, next, date)
        }
    }

    /**
     * 그 날짜, 그 코스가 있는 곳의 일출·일몰.
     *
     * 고른 지역이 아니라 첫 정거장의 좌표로 계산합니다. 다른 지역에서 저장한
     * 코스를 다시 짤 때도 해가 맞아야 합니다. 좌표가 없으면 null 입니다.
     */
    private fun sunTimesFor(spots: List<SpotItem>, date: java.time.LocalDate): SunTimes? =
        spots.firstNotNullOfOrNull { LatLng.parseOrNull(it.mapy, it.mapx) }
            ?.let { SunCalculator.at(it, date) }

    /**
     * 지금 코스를 저장합니다.
     *
     * 같은 코스를 두 번 저장하지 않습니다. '저장'을 두 번 누르거나, 뒤로
     * 갔다 다시 들어와 또 누르면 **목록에 똑같은 카드가 둘** 생겼습니다.
     * 날짜와 정거장 구성이 같으면 같은 코스로 봅니다 — 그때는 저장한
     * 것으로 치고 조용히 성공으로 돌려줍니다. "이미 저장돼 있다"는 오류가
     * 아니라 사용자가 바라던 상태이기 때문입니다.
     */
    fun saveCurrent() {
        val course = _course.value ?: return
        if (course.isEmpty) return

        viewModelScope.launch {
            val ok = runCatching {
                if (!repository.hasSameCourse(course, planDate)) {
                    repository.save(course, _narration.value.orEmpty(), planDate)
                }
            }.isSuccess
            _saved.value = if (ok) SaveState.SUCCESS else SaveState.FAILED
        }
    }

    fun consumeSaved() {
        _saved.value = SaveState.IDLE
    }
}
