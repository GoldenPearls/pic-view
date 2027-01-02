package com.youngs.picview.ui.course

import android.os.Bundle
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.youngs.picview.MainActivity
import com.youngs.picview.R
import com.youngs.picview.data.local.SavedCourseWithStops
import com.youngs.picview.data.repository.arriveTime
import com.youngs.picview.data.repository.planDate
import com.youngs.picview.ui.my.SavedCourseAdapter
import com.youngs.picview.ui.my.SavedCoursesFragment
import com.youngs.picview.ui.my.MyViewModel
import com.youngs.picview.databinding.FragmentCourseInputBinding
import com.youngs.picview.databinding.ItemCourseConditionBinding
import com.youngs.picview.domain.course.CoursePlanner
import com.youngs.picview.domain.course.CourseRequest
import com.youngs.picview.domain.course.ShootingCourse
import com.youngs.picview.domain.course.Subject
import com.youngs.picview.domain.light.LightPhase
import com.youngs.picview.domain.light.SunCalculator
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.ui.detail.DetailFragment
import com.youngs.picview.ui.main.MainViewModel
import com.youngs.picview.ui.model.SpotItem
import com.youngs.picview.util.CurrentRegion
import com.youngs.picview.util.TravelMode
import com.youngs.picview.ui.region.bindRegionTitle
import com.youngs.picview.util.applyTopSystemBarInset
import com.youngs.picview.util.LatLng
import com.youngs.picview.util.UserLocation
import com.youngs.picview.util.byBatchim
import com.youngs.picview.util.distanceKmTo
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 코스 탭 — 조건을 고르면 바로 아래에 코스가 짜여 나옵니다.
 *
 * 조건을 바꾸는 즉시 미리보기 코스가 다시 계산되므로, 버튼을 누르기 전에
 * 오늘의 빛에 맞는 동선이 어떤 모양인지 먼저 보입니다.
 */
class CourseInputFragment : Fragment(R.layout.fragment_course_input),
    MainActivity.TabRoot {

    private var _binding: FragmentCourseInputBinding? = null
    private val binding get() = _binding!!

    private val mainViewModel: MainViewModel by activityViewModels()
    private val courseViewModel: CourseViewModel by activityViewModels()
    private val myViewModel: MyViewModel by viewModels()

    private lateinit var savedAdapter: SavedCourseAdapter

    // ─────────────── 선택 상태 ───────────────

    /** 다녀올 날짜. 기본은 오늘입니다. */
    private var tripDate: LocalDate = LocalDate.now()

    /**
     * 출발 시각. null 이면 날짜가 정합니다 — 오늘이면 지금, 다른 날이면 오전 9시.
     *
     * 예전에는 이 값을 고를 수 없어 "오늘 지금부터 네 시간"만 돌렸고,
     * 저녁 열면 세 칸이 전부 야간으로 채워졌습니다. 내일 새벽에
     * 나가려는 사람은 그 코스를 오늘 밤에 짜 수 없었습니다.
     */
    private var startAt: LocalTime? = null

    private var partyIndex = 0
    private var durationIndex = 1
    private var travelIndex = 0

    /** 담고 싶은 피사체. 기본은 풍경 — 이 앱의 첫 손님이 풍경 사진가입니다. */
    private val subjects = linkedSetOf(Subject.LANDSCAPE)

    private lateinit var previewAdapter: CoursePreviewAdapter
    private val conditionValues = mutableListOf<() -> String>()
    private val conditionBindings = mutableListOf<ItemCourseConditionBinding>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCourseInputBinding.bind(view)

        binding.scrollCourseInput.applyTopSystemBarInset()
        binding.tvCourseBrand.bindRegionTitle(this)

        setupPreviewList()
        setupSavedCourses()
        buildConditionCards()
        renderDate()
        renderHero()

        binding.cardPickSpots.setOnClickListener {
            (activity as? MainActivity)?.pushScreen(SpotPickerFragment())
        }

        // 담은 곳이 바뀌면 요약 줄과 미리보기가 함께 따라옵니다.
        courseViewModel.pickedIds.observe(viewLifecycleOwner) {
            renderPickSummary()
            renderConditionValues()
            resetPreview()
        }
        binding.btnMakeCourse.setOnClickListener { generate() }
        binding.tvOtherCourse.setOnClickListener {
            variantIndex++
            regeneratePreview()
        }

        // 촬영지·천문 정보가 도착하면 히어로와 미리보기를 갱신합니다.
        mainViewModel.goldenHourData.observe(viewLifecycleOwner) {
            renderHero()
            resetPreview()
        }
        mainViewModel.spotData.observe(viewLifecycleOwner) { resetPreview() }

        // 예보는 촬영지보다 늦게 옵니다. 도착하면 그 하늘에 맞춰 다시 짭니다.
        mainViewModel.forecast.observe(viewLifecycleOwner) {
            courseViewModel.forecast = it
            resetPreview()
        }

        // 위치가 뒤늦게 잡히면 첫 곳까지 가는 시간을 넣어 다시 짭니다.
        // 지도가 위치를 자주 갱신하므로 크게 움직였을 때만 합니다.
        UserLocation.latLng.observe(viewLifecycleOwner) { here ->
            here ?: return@observe
            if (plannedFrom?.let { it.distanceKmTo(here) < MOVED_KM } == true) return@observe
            plannedFrom = here
            regeneratePreview()
        }

        // 지역이 바뀌면 제목과, 골라 둔 날짜의 해도 그 지역 것으로 바꿉니다.
        CurrentRegion.live.observe(viewLifecycleOwner) { region ->
            binding.tvHeroEyebrow.text =
                getString(R.string.course_hero_eyebrow, region.shortName)
            loadSunTimesFor(tripDate)
        }
    }

    // ─────────────────────── 저장한 코스 ───────────────────────

    /**
     * 다가오는 코스 하나는 히어로 아래에, 나머지는 화면 끝에 최근 것 몇 개만
     * 보여 줍니다. 전체 열람·삭제는 저장한 코스 화면이 전담합니다.
     */
    private fun setupSavedCourses() {
        savedAdapter = SavedCourseAdapter(onClick = { openSaved(it) })
        binding.rvSavedCourses.adapter = savedAdapter
        binding.btnSavedAll.setOnClickListener {
            (activity as? MainActivity)?.pushScreen(SavedCoursesFragment())
        }
        myViewModel.courses.observe(viewLifecycleOwner) { renderSavedCourses(it) }
    }

    private fun renderSavedCourses(courses: List<SavedCourseWithStops>) {
        val today = LocalDate.now()
        // 오늘 것, 없으면 가장 가까운 날의 것 하나를 위에 둡니다.
        val next = courses
            .filter { it.course.planDate() >= today }
            .sortedWith(
                compareBy<SavedCourseWithStops> { it.course.planDate() }
                    .thenByDescending { it.course.createdAt }
            )
            .firstOrNull()

        binding.cardTodayPlan.isVisible = next != null
        next?.let { item ->
            val day = item.course.planDate()
            binding.tvTodayLabel.text = if (day == today) {
                getString(R.string.course_today_plan)
            } else {
                getString(R.string.course_upcoming_plan, day.format(PLAN_DAY))
            }
            binding.tvTodayTitle.text = item.course.title
            val first = item.orderedStops.firstOrNull()
            binding.tvTodayLine.text = listOfNotNull(
                first?.let { "${it.arriveTime().format(SAVED_TIME)} ${it.title}부터" },
                "${item.orderedStops.size}곳"
            ).joinToString(" · ")
            binding.cardTodayPlan.setOnClickListener { openSaved(item) }
        }

        val rest = courses.filterNot { it.course.id == next?.course?.id }
        binding.rowSavedHeader.isVisible = rest.isNotEmpty()
        binding.rvSavedCourses.isVisible = rest.isNotEmpty()
        savedAdapter.submitList(rest.take(SAVED_PREVIEW))
    }

    private fun openSaved(item: SavedCourseWithStops) {
        (activity as? MainActivity)?.pushScreen(
            CourseResultFragment.forSaved(item.course.id)
        )
    }

    // ─────────────────────── 여행 날짜 ───────────────────────

    private fun renderDate() {
        renderConditionValues()
    }

    private fun pickDate() {
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.course_date)
            .setSelection(tripDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            .setCalendarConstraints(
                // 지난 날짜의 코스는 짤 이유가 없습니다.
                CalendarConstraints.Builder()
                    .setValidator(DateValidatorPointForward.now())
                    .build()
            )
            .build()

        picker.addOnPositiveButtonClickListener { millis ->
            changeDate(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
        }
        picker.show(parentFragmentManager, "course_date")
    }

    private fun changeDate(date: LocalDate) {
        tripDate = date
        dropPastStart()
        renderDate()
        loadSunTimesFor(date)
    }

    /** 오늘인데 이미 지난 출발 시각이면 "지금"으로 되돌리고 그렇게 말합니다. */
    private fun dropPastStart() {
        val picked = startAt ?: return
        if (tripDate != LocalDate.now() || picked >= LocalTime.now()) return
        startAt = null
        Toast.makeText(requireContext(), R.string.course_start_past, Toast.LENGTH_SHORT).show()
    }

    /**
     * 고른 지역·날짜의 일출·일몰을 계산합니다.
     *
     * 오늘 값을 그대로 쓰면 안 됩니다. 정읍의 일몰은 8월 19:34, 12월 17:25 로
     * 두 시간 넘게 차이가 나서, 몇 주 뒤 코스를 오늘 기준으로 짜면 골든아워
     * 슬롯이 통째로 어긋납니다.
     */
    private fun loadSunTimesFor(date: LocalDate) {
        if (date == LocalDate.now()) {
            dateSunTimes = null
            resetPreview()
            return
        }

        dateSunTimes = CurrentRegion.value.center?.let { SunCalculator.at(it, date) }
        resetPreview()
    }

    /** 오늘이 아닌 날짜를 골랐을 때의 일출·일몰. 오늘이면 null 입니다. */
    private var dateSunTimes: SunTimes? = null

    /** 코스 계산에 쓸 일출·일몰. 고른 날짜 기준입니다. */
    private val activeSunTimes: SunTimes
        get() = dateSunTimes ?: mainViewModel.sunTimes

    // ─────────────────────── 히어로 : 지금, 정읍의 빛 ───────────────────────

    /**
     * 히어로의 그림·글자를 지금 빛 구간에 맞춥니다.
     *
     * 배경은 구간별로 그린 장면(일출·낮·석양·블루아워·밤)입니다.
     * 블루아워·밤은 배경이 어두워 글자도 밝은 쪽으로 함께 바꿔야 읽힙니다.
     */
    private fun renderHero() {
        val sun = mainViewModel.sunTimes
        val now = LocalTime.now()
        val phase = sun.phaseAt(now)

        val heroRes = when (phase) {
            LightPhase.SUNRISE -> R.drawable.bg_hero_sunrise
            LightPhase.MORNING, LightPhase.MIDDAY, LightPhase.AFTERNOON -> R.drawable.bg_hero_day
            LightPhase.SUNSET -> R.drawable.bg_hero_sunset
            LightPhase.BLUE_DAWN, LightPhase.BLUE_DUSK -> R.drawable.bg_hero_blue
            LightPhase.NIGHT -> R.drawable.bg_hero_night
        }
        binding.ivHero.setImageResource(heroRes)

        val dark = phase == LightPhase.NIGHT ||
            phase == LightPhase.BLUE_DAWN || phase == LightPhase.BLUE_DUSK
        val base = color(if (dark) R.color.white else R.color.text_primary)
        val muted = if (dark) 0xB3FFFFFF.toInt() else color(R.color.text_secondary)
        val accent = color(if (dark) R.color.hero_accent else R.color.maple_500)

        binding.tvHeroDot.setTextColor(accent)
        binding.tvHeroEyebrow.setTextColor(muted)
        binding.tvHeroGolden.setTextColor(muted)
        binding.tvHeroHeadline.setTextColor(base)
        binding.tvHeroHeadline.text = heroHeadline(sun, now, phase, accent)
        binding.tvHeroGolden.text = heroGoldenLine(sun, now)
    }

    /** "석양까지 58분" — 남은 시간만 강조색으로 띄웁니다. */
    private fun heroHeadline(
        sun: SunTimes,
        now: LocalTime,
        phase: LightPhase,
        accentColor: Int
    ): CharSequence {
        if (!sun.hasData) return phase.label
        if (phase.isGolden) return getString(R.string.course_hero_golden_now)

        val sunrise = sun.sunrise!!
        val sunset = sun.sunset!!
        val (template, minutes) = when {
            now < sunrise ->
                R.string.course_hero_until_sunrise to minutesBetween(now, sunrise)
            now < sunset ->
                R.string.course_hero_until_sunset to minutesBetween(now, sunset)
            else -> return getString(R.string.course_hero_sun_down)
        }

        val duration = durationText(minutes)
        val text = getString(template, duration)
        val start = text.indexOf(duration)
        if (start < 0) return text
        return SpannableString(text).apply {
            setSpan(
                ForegroundColorSpan(accentColor),
                start, start + duration.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    /** "오늘 골든아워 18:40 ~ 19:20 ⓘ" — 해가 진 뒤에는 내일 일출로 넘깁니다. */
    private fun heroGoldenLine(sun: SunTimes, now: LocalTime): String {
        if (!sun.hasData) return getString(R.string.course_hero_golden_unknown)

        val evening = sun.upcomingGoldenWindows(LocalTime.MIN)
            .lastOrNull { it.phase == LightPhase.SUNSET }
        if (evening != null && now <= evening.end) {
            return getString(
                R.string.course_hero_golden,
                evening.start.format(HOUR_MINUTE),
                evening.end.format(HOUR_MINUTE)
            )
        }

        val next = sun.nextGolden(now)
            ?: return getString(R.string.course_hero_golden_unknown)
        return getString(R.string.course_hero_golden_tomorrow, next.start.format(HOUR_MINUTE))
    }

    private fun minutesBetween(from: LocalTime, to: LocalTime): Long =
        java.time.Duration.between(from, to).toMinutes()

    /** 한 시간이 안 되면 "분"만 씁니다. "0시간 58분"은 읽는 데 방해가 됩니다. */
    private fun durationText(minutes: Long): String = if (minutes >= 60 && minutes % 60 == 0L) {
        getString(R.string.course_stat_hours, (minutes / 60).toInt())
    } else if (minutes >= 60) {
        getString(R.string.home_duration_hm, minutes / 60, minutes % 60)
    } else {
        getString(R.string.home_duration_m, minutes)
    }

    private fun color(resId: Int) = ContextCompat.getColor(requireContext(), resId)

    /**
     * "3곳을 담았어요 · 순서는 빛이 정합니다".
     *
     * 담은 곳이 없으면 그 사실을 나무라지 않고 무엇을 할 수 있는지만
     * 말합니다 — 안 담아도 전체에서 코스가 나오기 때문입니다.
     */
    private fun renderPickSummary() {
        val view = _binding ?: return
        val count = courseViewModel.pickedCount
        view.tvPickSummary.text = if (count == 0) {
            getString(R.string.picker_entry_none)
        } else {
            getString(R.string.picker_entry_count, count)
        }
    }

    // ─────────────────────── 조건 카드 ───────────────────────

    private fun buildConditionCards() {
        val container = binding.layoutConditions
        container.removeAllViews()
        conditionValues.clear()
        conditionBindings.clear()

        data class Condition(
            val labelRes: Int,
            val iconRes: Int,
            val value: () -> String,
            val onClick: () -> Unit
        )

        val conditions = listOf(
            Condition(R.string.course_cond_date, R.drawable.ic_calendar, {
                tripDate.format(
                    DateTimeFormatter.ofPattern(
                        getString(R.string.course_cond_date_format), Locale.KOREAN
                    )
                )
            }) { pickDate() },
            Condition(R.string.course_cond_party, R.drawable.ic_people, {
                partyLabels()[partyIndex]
            }) { pickSingle(R.string.course_cond_party, partyLabels(), partyIndex) { partyIndex = it } },
            Condition(R.string.course_cond_start, R.drawable.ic_sun, {
                val time = startTime().format(HOUR_MINUTE)
                if (startAt == null && tripDate == LocalDate.now()) {
                    getString(R.string.course_start_now, time)
                } else {
                    time
                }
            }) { pickStartTime() },
            Condition(R.string.course_cond_duration, R.drawable.ic_clock, {
                durationLabels()[durationIndex]
            }) { pickSingle(R.string.course_cond_duration, durationLabels(), durationIndex) { durationIndex = it } },
            Condition(R.string.course_cond_travel, R.drawable.ic_car, {
                travelLabels()[travelIndex]
            }) { pickSingle(R.string.course_cond_travel, travelLabels(), travelIndex) { travelIndex = it } },
            Condition(R.string.course_cond_subject, R.drawable.baseline_camera_alt_24, {
                subjectValueLabel()
            }) { pickSubjects() }
        )

        val gap = resources.getDimensionPixelSize(R.dimen.space_s)
        conditions.chunked(2).forEachIndexed { rowIndex, pair ->
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
            }
            pair.forEachIndexed { column, condition ->
                val item = ItemCourseConditionBinding.inflate(layoutInflater, row, false)
                item.tvCondLabel.setText(condition.labelRes)
                item.ivCondIcon.setImageResource(condition.iconRes)
                item.tvCondValue.text = condition.value()
                item.cardCond.setOnClickListener { condition.onClick() }
                conditionValues.add(condition.value)
                conditionBindings.add(item)
                row.addView(item.root)
                if (column > 0) {
                    item.root.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginStart = gap }
                }
            }
            container.addView(row)
            if (rowIndex > 0) {
                row.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = gap }
            }
        }
    }

    private fun renderConditionValues() {
        conditionBindings.forEachIndexed { index, item ->
            item.tvCondValue.text = conditionValues[index]()
        }
    }

    private fun partyLabels() = listOf(
        getString(R.string.course_party_solo),
        getString(R.string.course_party_couple),
        getString(R.string.course_party_family),
        getString(R.string.course_party_friends)
    )

    private fun durationLabels() = listOf(
        getString(R.string.course_duration_short),
        getString(R.string.course_duration_med),
        getString(R.string.course_duration_half),
        getString(R.string.course_duration_full)
    )

    private fun travelLabels() = listOf(
        getString(R.string.course_travel_car),
        getString(R.string.course_travel_transit),
        getString(R.string.course_travel_walk),
        getString(R.string.course_travel_rail)
    )

    private fun subjectValueLabel(): String {
        if (courseViewModel.pickedCount > 0) return getString(R.string.course_subject_picked)
        val picked = subjects.toList()
        return when {
            picked.isEmpty() -> getString(R.string.course_subject_all)
            picked.size == 1 -> picked.first().label
            else -> getString(R.string.course_subject_more, picked.first().label, picked.size - 1)
        }
    }

    private fun pickSingle(
        titleRes: Int,
        labels: List<String>,
        current: Int,
        onPicked: (Int) -> Unit
    ) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(titleRes)
            .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, index ->
                onPicked(index)
                renderConditionValues()
                resetPreview()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun pickSubjects() {
        val all = Subject.values().toList()
        val checked = all.map { it in subjects }.toBooleanArray()

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.course_cond_subject)
            .setMultiChoiceItems(
                all.map { it.label }.toTypedArray(), checked
            ) { _, index, isChecked -> checked[index] = isChecked }
            .setPositiveButton(R.string.confirm) { _, _ ->
                subjects.clear()
                all.forEachIndexed { index, subject ->
                    if (checked[index]) subjects.add(subject)
                }
                renderConditionValues()
                resetPreview()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ─────────────────────── 코스 미리보기 ───────────────────────

    private fun setupPreviewList() {
        previewAdapter = CoursePreviewAdapter { stop ->
            (activity as? MainActivity)?.pushScreen(DetailFragment.newInstance(stop.spot))
        }
        binding.rvCoursePreview.adapter = previewAdapter
    }

    /** "다른 코스 보기"가 올리는 변형 번호. 조건이 바뀌면 0으로 돌아갑니다. */
    private var variantIndex = 0

    /** 마지막으로 코스를 짤 때의 내 위치. */
    private var plannedFrom: LatLng? = null

    /** 지금 변형이 쓰는 촬영지 풀. 만들기·저장이 미리보기와 같은 코스를 쓰게 합니다. */
    private var variantPool: List<SpotItem> = emptyList()

    /**
     * 변형 코스 계산 — 앞 변형이 쓴 촬영지를 빼고 다시 짭니다.
     *
     * [CoursePlanner] 는 결정론이라 같은 입력으로는 늘 같은 코스가 나옵니다.
     * "다른 코스 보기"는 정말 다른 코스를 기대하는 자리라, 이미 보여 준
     * 코스의 촬영지를 빼서 입력 자체를 바꿔 줍니다. 더 짤 촬영지가 없으면
     * 첫 번째 코스로 되돌아갑니다(순환).
     */
    private fun planVariant(all: List<SpotItem>): ShootingCourse? {
        if (all.isEmpty()) {
            variantPool = emptyList()
            return null
        }
        var pool = all
        var course = CoursePlanner.plan(pool, activeSunTimes, buildRequest())
        var step = 0
        while (step < variantIndex) {
            val used = course.stops.map { it.spot.contentId }.toSet()
            val nextPool = pool.filterNot { it.contentId in used }
            val next = if (nextPool.isEmpty()) null
            else CoursePlanner.plan(nextPool, activeSunTimes, buildRequest())
            if (next == null || next.isEmpty) {
                variantIndex = 0
                pool = all
                course = CoursePlanner.plan(all, activeSunTimes, buildRequest())
                break
            }
            pool = nextPool
            course = next
            step++
        }
        variantPool = pool
        return course
    }

    /** 조건이 바뀌면 변형을 처음으로 되돌리고 다시 계산합니다. */
    private fun resetPreview() {
        variantIndex = 0
        regeneratePreview()
    }

    /**
     * 지금 조건으로 코스를 즉시 계산해 미리보기에 올립니다.
     *
     * [CoursePlanner] 는 순수 계산이라 버튼을 누르기 전에 미리 돌려도
     * 비용이 없습니다. 조건이 바뀔 때마다 다시 부릅니다.
     */
    private fun regeneratePreview() {
        val view = _binding ?: return
        val spots = mainViewModel.spotData.value.orEmpty()

        // 직접 고른 곳이 있으면 그것만으로 짭니다("장소는 내가, 순서는 빛이").
        val pool = courseViewModel.poolFor(spots)
        val course = if (pool.isEmpty()) null else planVariant(pool)

        val stops = course?.stops.orEmpty()
        previewAdapter.submitList(stops)
        view.rvCoursePreview.isVisible = stops.isNotEmpty()
        view.tvCourseEmpty.isVisible = stops.isEmpty()
        view.tvCourseEmpty.setText(
            if (spots.isEmpty()) R.string.course_preview_loading else R.string.course_preview_empty
        )
        view.btnMakeCourse.isEnabled = stops.isNotEmpty()
        view.tvPreviewSummary.isVisible = stops.isNotEmpty()
        course?.let { view.tvPreviewSummary.text = previewSummary(it) }
        // 담은 곳으로만 짤 때 "다른 코스"는 남은 한두 곳짜리 조각이 됩니다.
        view.tvOtherCourse.isInvisible = courseViewModel.pickedCount > 0 || stops.isEmpty()
        renderWeather(course)
        renderGoldenHint(course)
    }

    /** 가려는 날, 코스를 도는 시간의 하늘 한 줄. */
    private fun renderWeather(course: ShootingCourse?) {
        val line = course?.takeIf { !it.isEmpty }?.let {
            weatherLine(requireContext(), it, tripDate, courseViewModel.forecast, saved = false)
        }
        binding.tvPreviewWeather.isVisible = line != null
        binding.tvPreviewWeather.text = line
    }

    /**
     * "3곳 · 3시간 50분 · 골든아워 16:26~17:26".
     *
     * 골든아워는 이 코스가 실제로 서는 쪽(일출·일몰)의 것입니다. 서는 곳이
     * 없으면 적지 않습니다. 적으면 담기는 줄 알게 됩니다.
     */
    private fun previewSummary(course: ShootingCourse): String {
        val phase = course.goldenStops.lastOrNull()?.phase
        val golden = activeSunTimes.upcomingGoldenWindows(LocalTime.MIN)
            .firstOrNull { it.phase == phase }
        return listOfNotNull(
            courseViewModel.pickedCount.takeIf { it > course.stops.size }
                ?.let { getString(R.string.course_preview_picked, it, course.stops.size) }
                ?: getString(R.string.course_stat_count, course.stops.size),
            durationText(course.totalMinutes.toLong()),
            golden?.let {
                getString(
                    R.string.course_golden_range,
                    it.start.format(HOUR_MINUTE), it.end.format(HOUR_MINUTE)
                )
            }
        ).joinToString(" · ")
    }

    /**
     * 골든아워가 빠진 코스면, 무엇을 바꾸면 담기는지 말하고 바로 바꿔 줍니다.
     *
     * 해가 이미 진 오늘이면 내일 일출로, 시간이 모자라면 둘러볼 시간을 늘리는 쪽으로
     * 권합니다. 어느 쪽도 아니면(하루를 다 써도 안 닿음) 아무 말도 하지 않습니다.
     */
    private fun renderGoldenHint(course: ShootingCourse?) {
        val view = _binding ?: return
        val sun = activeSunTimes
        val sunset = sun.sunset
        val start = startTime()
        view.rowGoldenHint.isVisible = false
        if (course == null || course.goldenStops.isNotEmpty() || sunset == null) return
        // 구름에 가릴 노을을 위해 시간을 늘리라고 하지 않습니다.
        val hidden = sun.upcomingGoldenWindows(LocalTime.MIN).lastOrNull()
            ?.let { course.weather?.hidesSun(it.start, it.end) } == true
        if (hidden && start <= sunset) return

        if (start > sunset) {
            if (tripDate != LocalDate.now()) return
            val tomorrow = LocalDate.now().plusDays(1)
            val sunrise = CurrentRegion.value.center
                ?.let { SunCalculator.at(it, tomorrow) }?.sunrise ?: return
            val sky = courseViewModel.weatherOn(tomorrow, course.stops.map { it.spot })
                ?.takeIf { it.hidesSun(sunrise, sunrise.plusMinutes(59)) }?.at(sunrise)?.sky
            showGoldenHint(
                if (sky == null) {
                    getString(R.string.course_golden_tomorrow, sunrise.format(HOUR_MINUTE))
                } else {
                    getString(
                        R.string.course_golden_tomorrow_hidden,
                        if (sky.falls) sky.fallName else sky.label
                    )
                },
                R.string.course_golden_tomorrow_action
            ) {
                // 해 뜨는 순간이 골든아워의 시작이라 조금 앞서 닿게 합니다.
                val leave = if (departurePoint() != null) sunrise.minusMinutes(30) else sunrise
                startAt = leave.minusMinutes(leave.minute % 10L).withSecond(0).withNano(0)
                changeDate(tomorrow)
            }
            return
        }

        val needed = java.time.Duration.between(start, sunset).toMinutes()
        val longer = DURATION_HOURS.indices
            .firstOrNull { it > durationIndex && DURATION_HOURS[it] * 60 >= needed } ?: return
        showGoldenHint(
            getString(
                R.string.course_golden_extend,
                durationLabels()[longer].let { it + it.byBatchim("이면", "면") },
                sunset.format(HOUR_MINUTE)
            ),
            R.string.course_golden_extend_action
        ) {
            durationIndex = longer
            renderConditionValues()
            resetPreview()
        }
    }

    private fun showGoldenHint(message: String, actionRes: Int, onClick: () -> Unit) {
        binding.tvGoldenHint.text = message
        binding.tvGoldenAction.setText(actionRes)
        binding.rowGoldenHint.setOnClickListener { onClick() }
        binding.rowGoldenHint.isVisible = true
    }

    // ─────────────────────── 코스 생성 ───────────────────────

    private fun generate() {
        val spots = mainViewModel.spotData.value.orEmpty()
        if (spots.isEmpty()) {
            showError(getString(R.string.course_need_spots))
            return
        }

        // 미리보기에 떠 있는 변형과 같은 코스가 결과 화면에 나오도록
        // 그 변형의 촬영지 풀을 그대로 넘깁니다.
        courseViewModel.generate(
            variantPool.ifEmpty { courseViewModel.poolFor(spots) },
            activeSunTimes, buildRequest(), tripDate
        )

        val course = courseViewModel.course.value
        if (course == null || course.isEmpty) {
            showError(getString(R.string.course_no_result))
            return
        }

        binding.tvCourseError.isVisible = false
        (activity as? MainActivity)?.pushScreen(CourseResultFragment())
    }

    private fun showError(message: String) {
        binding.tvCourseError.text = message
        binding.tvCourseError.isVisible = true
    }

    private fun buildRequest(): CourseRequest {
        val start = startTime()
        val hours = durationHours()

        return CourseRequest(
            startTime = start,
            // 자정을 넘기면 LocalTime 이 되감기므로 23:30 에서 끊습니다.
            endTime = start.plusHours(hours.toLong())
                .takeIf { it > start } ?: LocalTime.of(23, 30),
            travelMode = travelMode(),
            // 직접 고른 곳은 "찍고 싶은 것"으로 거르지 않습니다. 풍경이 기본이라
            // 담아 둔 맛집이 말없이 빠졌습니다.
            subjects = if (courseViewModel.pickedCount > 0) emptySet() else subjects.toSet(),
            // 체류 시간이 정하는 상한. 다만 **직접 고른 곳은 상한이 되지
            // 않게** 합니다 — 여덟 곳을 골라 놓고 셋만 나오면 고른 뜻이
            // 사라집니다. 시간 안에 안 들어가는 곳은 배치 단계에서
            // 자연히 빠지므로, 여기서 미리 자를 이유가 없습니다.
            maxStops = maxOf(
                if (hours >= 8) 6 else if (hours >= 5) 5 else 3,
                courseViewModel.pickedCount
            ),
            stayFactor = stayFactor(),
            origin = departurePoint(),
            weather = courseViewModel.weatherOn(
                tripDate, courseViewModel.poolFor(mainViewModel.spotData.value.orEmpty())
            )
        )
    }

    /**
     * 코스 시작 시각.
     *
     * 오늘이면 지금부터 — 이미 지난 시각으로 코스를 짤 수 없습니다. 10분 단위로
     * 올립니다. "11:52 출발"은 지킬 수 없는 약속이고, 미리보기와 결과 화면을
     * 여는 사이에 1분이 지나 두 화면의 시각이 달라지기도 했습니다.
     * 다른 날짜면 오전 9시부터 하루를 계획합니다.
     */
    private fun startTime(): LocalTime = startAt
        ?: if (tripDate == LocalDate.now()) nowRoundedUp() else LocalTime.of(9, 0)

    /** 첫 곳까지 가는 시간을 셀 출발지. 이 지역 가까이에 있을 때만 씁니다. */
    private fun departurePoint(): LatLng? =
        CurrentRegion.value.center?.let { UserLocation.startNear(it, travelMode()) }

    private fun nowRoundedUp(): LocalTime {
        val now = LocalTime.now().withSecond(0).withNano(0)
        val rounded = now.plusMinutes((10 - now.minute % 10) % 10L)
        return if (rounded < now) now else rounded
    }

    /**
     * 출발 시각 고르기.
     *
     * 지역을 넓히면 하루짜리 코스가 아니게 됩니다. 그때
     * "몇 시에 시작하느냐"는 날짜만큼 큰 조건이라, 지금부터
     * 고를 수 있게 둘니다.
     */
    private fun pickStartTime() {
        val current = startTime()
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour(current.hour)
            .setMinute(current.minute)
            .setTitleText(R.string.course_cond_start)
            .build()

        picker.addOnPositiveButtonClickListener {
            startAt = LocalTime.of(picker.hour, picker.minute)
            dropPastStart()
            renderConditionValues()
            resetPreview()
        }
        picker.show(parentFragmentManager, "course_start_time")
    }

    private fun durationHours(): Int = DURATION_HOURS[durationIndex]

    private fun travelMode(): TravelMode = when (travelIndex) {
        1 -> TravelMode.TRANSIT
        2 -> TravelMode.WALK
        // KTX 로 정읍역까지 온 뒤 렌트하므로, 시내 이동은 자가용과 같습니다.
        else -> TravelMode.CAR
    }

    /**
     * 인원 구성에 따른 체류 시간 배수. 여럿이 움직이면 한 곳에 머무는
     * 시간이 길어져 같은 시간에 도는 곳이 줄어듭니다.
     */
    private fun stayFactor(): Double = when (partyIndex) {
        1 -> 1.1
        2 -> 1.35
        3 -> 1.25
        else -> 1.0
    }

    override fun scrollToTop() {
        _binding?.scrollCourseInput?.smoothScrollTo(0, 0)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private val HOUR_MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        private val SAVED_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        private val PLAN_DAY: DateTimeFormatter =
            DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)

        private const val MOVED_KM = 1.0

        /** 둘러볼 시간 선택지의 실제 시간. [durationLabels] 와 순서가 같습니다. */
        private val DURATION_HOURS = listOf(2, 4, 6, 10)

        /** 코스 탭에 미리 보여 주는 저장 코스 수. 나머지는 전체보기로. */
        private const val SAVED_PREVIEW = 3
    }
}
