package com.youngs.picview.ui.course

import com.youngs.picview.util.applyTopSystemBarInset
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.youngs.picview.MainActivity
import com.youngs.picview.R
import com.youngs.picview.data.repository.CourseRepository
import com.youngs.picview.data.repository.planDate
import com.youngs.picview.data.repository.toShootingCourse
import com.youngs.picview.databinding.FragmentCourseResultBinding
import com.youngs.picview.domain.course.ShootingCourse
import com.youngs.picview.domain.course.shareText
import com.youngs.picview.domain.spot.SpotFactsTable
import com.youngs.picview.ui.detail.DetailFragment
import com.youngs.picview.ui.main.MainViewModel
import com.youngs.picview.util.TravelMode
import com.youngs.picview.util.openDirections
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * 빛 스케줄 타임라인.
 *
 * 두 가지 경로로 열립니다.
 *  - 방금 만든 코스 : [CourseViewModel] 이 들고 있는 결과를 그립니다.
 *  - 저장한 코스    : [ARG_COURSE_ID] 로 열면 Room 에서 불러와 같은 화면에 그립니다.
 *
 * 저장한 코스를 볼 때는 '저장' 버튼을 숨깁니다(이미 저장돼 있으니까).
 */
class CourseResultFragment : Fragment(R.layout.fragment_course_result) {

    private var _binding: FragmentCourseResultBinding? = null
    private val binding get() = _binding!!

    private val courseViewModel: CourseViewModel by activityViewModels()

    /** 천문 조회가 실패했을 때 쓸 오늘의 일출·일몰. */
    private val mainViewModel: MainViewModel by activityViewModels()

    private val savedCourseId: Long?
        get() = arguments?.getLong(ARG_COURSE_ID, -1L)?.takeIf { it >= 0L }

    private lateinit var adapter: CourseStopAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCourseResultBinding.bind(view)

        applyTopInset()

        adapter = CourseStopAdapter(
            CourseStopActions(
                open = { stop ->
                    (activity as? MainActivity)?.pushScreen(DetailFragment.newInstance(stop.spot))
                },
                directions = { stop ->
                    openDirections(
                        requireContext(), stop.spot,
                        courseViewModel.course.value?.travelMode ?: TravelMode.CAR
                    )
                },
                swap = { stop ->
                    val swapped = courseViewModel.swapStop(
                        stop, mainViewModel.spotData.value.orEmpty()
                    )
                    if (!swapped) {
                        Toast.makeText(
                            requireContext(), R.string.course_swap_none, Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                remove = { courseViewModel.removeStop(it) }
            )
        )
        binding.rvCourseStops.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCourseStops.adapter = adapter

        binding.btnResultBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.btnResultShare.setOnClickListener { share() }

        mainViewModel.forecast.observe(viewLifecycleOwner) {
            courseViewModel.forecast = it
            // 저장한 코스를 아직 읽는 중이면 앞서 보던 코스가 잠깐 비칩니다.
            if (observing) courseViewModel.course.value?.let { course ->
                render(course, courseViewModel.planDate)
            }
        }

        val courseId = savedCourseId
        if (courseId != null) showSavedCourse(courseId) else showGeneratedCourse()
    }

    private fun share() {
        val course = courseViewModel.course.value?.takeIf { !it.isEmpty } ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, course.shareText(courseViewModel.planDate))
        }
        startActivity(Intent.createChooser(intent, getString(R.string.course_result_title)))
    }

    // ─────────────────── 방금 만든 코스 ───────────────────

    private fun showGeneratedCourse() {
        binding.layoutResultBottom.isVisible = true
        wireSaveButton()

        // 설명 문구는 규칙 요약 → LLM 문장 순으로 두 번 들어옵니다.
        // 타임라인은 이미 떠 있으므로 문구 생성 중에도 화면을 막지 않습니다.
        observeCourse(savedTitle = null)
    }

    /** 저장 버튼과 저장 결과 토스트. 방금 만든 코스와 다시 짠 저장 코스가 함께 씁니다. */
    private var saveWired = false

    /** 이 화면의 코스가 ViewModel 에 올라와 있는지. */
    private var observing = false

    private fun wireSaveButton() {
        if (saveWired) return
        saveWired = true
        binding.btnResultSave.setOnClickListener { courseViewModel.saveCurrent() }

        courseViewModel.saved.observe(viewLifecycleOwner) { state ->
            // 저장이 끝났으면 버튼이 그렇게 말합니다. 고치면 다시 눌립니다.
            if (state == SaveState.SUCCESS) markSaved(true)
            val message = when (state) {
                SaveState.SUCCESS -> R.string.course_saved
                SaveState.FAILED -> R.string.course_save_failed
                SaveState.IDLE -> return@observe
            }
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            courseViewModel.consumeSaved()
        }
    }

    private fun markSaved(saved: Boolean) {
        binding.btnResultSave.isEnabled = !saved
        binding.btnResultSave.alpha = if (saved) 0.5f else 1f
        binding.btnResultSave.setText(if (saved) R.string.course_save_done else R.string.course_save)
    }

    // ─────────────────── 저장한 코스 ───────────────────

    private fun showSavedCourse(courseId: Long) {
        binding.layoutResultBottom.isVisible = false
        binding.progressResult.isVisible = true

        viewLifecycleOwner.lifecycleScope.launch {
            val saved = runCatching {
                CourseRepository(requireContext()).get(courseId)
            }.getOrNull()

            val view = _binding ?: return@launch
            view.progressResult.isVisible = false

            if (saved == null) {
                view.tvResultNarration.text = getString(R.string.course_saved_missing)
                return@launch
            }

            view.tvResultTitle.text = saved.course.title

            // 저장한 코스도 날짜·출발 시각을 고칠 수 있게 재료를 되살립니다.
            // 되살린 뒤로는 방금 만든 코스와 같은 길을 탑니다 — 화면은
            // 언제나 ViewModel 이 들고 있는 코스를 그립니다.
            courseViewModel.adoptSaved(
                course = saved.toShootingCourse(),
                date = saved.course.planDate(),
                summary = saved.course.summary,
                spots = mainViewModel.spotData.value.orEmpty()
            )
            observeCourse(savedTitle = saved.course.title)
        }
    }

    /**
     * ViewModel 의 코스를 화면에 겁니다.
     *
     * 저장한 코스로 들어왔더라도 날짜를 고치면 **새 코스**가 되므로,
     * 그때부터는 저장 버튼이 나타나야 합니다. 첫 방출은 저장본 그대로라
     * 세지 않고, 그 뒤의 방출부터 "다시 짠 것"으로 봅니다.
     */
    private fun observeCourse(savedTitle: String?) {
        var emissions = 0
        observing = true

        courseViewModel.course.observe(viewLifecycleOwner) { course ->
            course ?: return@observe
            emissions++

            val rescheduled = savedTitle != null && emissions > 1
            if (rescheduled) {
                // 다시 짠 코스는 아직 저장 전입니다. 제목도 새 코스의 것으로.
                // 저장 버튼은 보이기만 하고 눌러도 아무 일이 없었습니다 —
                // 방금 만든 코스와 같은 저장 경로를 여기서도 잇습니다.
                binding.layoutResultBottom.isVisible = true
                binding.tvResultTitle.setText(R.string.course_result_title)
                wireSaveButton()
            }

            renderDate(courseViewModel.planDate, editable = courseViewModel.canReschedule)
            markSaved(false)
            render(course, courseViewModel.planDate)
        }

        courseViewModel.narration.observe(viewLifecycleOwner) {
            binding.tvResultNarration.text = it
        }
        courseViewModel.narrating.observe(viewLifecycleOwner) { generating ->
            binding.tvResultNarration.alpha = if (generating) 0.7f else 1f
        }

        // 날짜를 바꾸면 그 날짜의 일출·일몰을 새로 받아오는 동안 잠깐 뜹니다.
        courseViewModel.rescheduling.observe(viewLifecycleOwner) { busy ->
            binding.progressResult.isVisible = busy
        }

        courseViewModel.droppedPicks.observe(viewLifecycleOwner) { renderDropped(it) }
    }

    /**
     * 담았는데 못 들어간 곳을 밝힙니다.
     *
     * 코스는 시간 안에 들어가는 곳만 세웁니다. 세 곳을 담았는데 두 곳만
     * 나오면 말해 주지 않는 한 버그로 보입니다. 빠진 곳 이름과 그 장소가
     * 기다리는 빛을 함께 적어, 왜 이번엔 안 맞았는지가 보이게 합니다.
     */
    private fun renderDropped(dropped: List<com.youngs.picview.ui.model.SpotItem>) {
        val view = _binding ?: return
        view.cardDropped.isVisible = dropped.isNotEmpty()
        if (dropped.isEmpty()) return

        val picked = courseViewModel.promisedCount
        view.tvDroppedTitle.text = getString(
            R.string.course_dropped_title, picked, picked - dropped.size
        )
        view.tvDroppedNames.text = dropped.joinToString("\n") { spot ->
            val facts = SpotFactsTable.of(spot)
            "${spot.title} · ${facts.bestPhase.label}에 좋은 곳"
        }
    }

    // ─────────────────── 공통 렌더 ───────────────────

    private fun render(planned: ShootingCourse, date: java.time.LocalDate) {
        // 저장한 코스에는 예보가 없습니다. 열 때마다 그날의 새 예보를 붙입니다.
        val course = planned.withWeather(
            courseViewModel.weatherOn(date, planned.stops.map { it.spot })
        )
        val weather = weatherLine(
            requireContext(), course, date, courseViewModel.forecast,
            saved = savedCourseId != null
        )
        binding.tvResultWeather.isVisible = weather != null
        binding.tvResultWeather.text = weather

        // 하루를 넘기는 코스만 날짜 줄을 둡니다. "둘째 날 06시"와 "첫날 06시"가
        // 같은 줄로 보이지 않게요. 하루짜리는 맨 위 날짜 알약이 이미 말합니다.
        val rows = CourseStopAdapter.rowsOf(course.stops, date).let { all ->
            if (all.count { it is CourseRow.Day } > 1) all else all.filter { it is CourseRow.Stop }
        }
        adapter.editable = courseViewModel.canReschedule
        adapter.submitList(rows) {
            // 정거장이 빠지면 남은 줄의 선과 빼기 버튼도 달라져 다시 그립니다.
            if (_binding != null) adapter.notifyItemRangeChanged(0, adapter.itemCount)
        }
        binding.viewResultLight.show(course)
        binding.viewResultLight.isVisible = course.sun.hasData

        val fmt = DateTimeFormatter.ofPattern("HH:mm")
        val sun = course.sun
        if (sun.hasData) {
            binding.tvResultSunrise.text =
                getString(R.string.course_sunrise_at, sun.sunrise!!.format(fmt))
            binding.tvResultSunset.text =
                getString(R.string.course_sunset_at, sun.sunset!!.format(fmt))
        } else {
            binding.tvResultSunrise.text = getString(R.string.course_sun_unknown)
            binding.tvResultSunset.text = ""
        }

        renderStats(course)
    }

    /**
     * 숫자 세 칸 — 몇 곳 · 얼마나 걸리나 · 얼마나 머나.
     *
     * 예전에는 이 셋이 "3곳 · 2시간 54분 · 3km" 한 줄이라 값과 값 사이가
     * 가운뎃점 하나로만 갈렸습니다. 칸을 나누고 라벨을 아래에 붙이면
     * 훑어보는 것만으로 어느 숫자가 무엇인지 읽힙니다.
     */
    private fun renderStats(course: ShootingCourse) {
        binding.tvResultStatCount.text = getString(R.string.course_stat_count, course.stops.size)

        val hours = course.totalMinutes / 60
        val minutes = course.totalMinutes % 60
        binding.tvResultStatTime.text = when {
            hours <= 0 -> getString(R.string.home_duration_m, minutes.toLong())
            minutes == 0 -> getString(R.string.course_stat_hours, hours)
            else -> getString(R.string.home_duration_hm, hours.toLong(), minutes.toLong())
        }

        binding.tvResultStatDistance.text =
            getString(R.string.course_stat_km, course.totalDistanceKm)
    }

    /**
     * 이 코스가 어느 날 몇 시의 것인지. 저장한 코스는 저장된 날짜를 씁니다.
     *
     * @param editable 방금 만든 코스면 눌러서 고칠 수 있습니다. 저장된 코스는
     *                 조건(촬영지 풀·동행·체류)이 남아 있지 않아 다시 짤 수
     *                 없으므로 글자만 보여 줍니다 — 눌리는데 아무 일도
     *                 일어나지 않는 것이 가장 나쁩니다.
     */
    private fun renderDate(date: java.time.LocalDate, editable: Boolean) {
        val day = date.format(
            DateTimeFormatter.ofPattern(
                getString(R.string.course_date_format), java.util.Locale.KOREAN
            )
        )
        val start = courseViewModel.startTime

        binding.tvResultDate.text = if (editable && start != null) {
            getString(R.string.course_date_with_start, day, start.format(HOUR_MINUTE))
        } else {
            day
        }

        // 고칠 수 없으면 화살표를 걷어 눌리지 않는 글로 보이게 합니다.
        binding.tvResultDate.isClickable = editable
        binding.tvResultDate.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0, 0, if (editable) R.drawable.ic_expand_more else 0, 0
        )
        TextViewCompat.setCompoundDrawableTintList(
            binding.tvResultDate,
            android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), R.color.maple_700)
            )
        )

        binding.tvResultDate.setOnClickListener(
            if (editable) View.OnClickListener { pickDate(date) } else null
        )
    }

    // ─────────────────── 날짜 · 출발 시각 고치기 ───────────────────

    /**
     * 날짜 → 시각 순으로 묻고 그 자리에서 다시 짭니다.
     *
     * 둘을 한 번에 묻는 다이얼로그를 만들 수도 있지만, 안드로이드의 기본
     * 날짜·시각 선택기를 이어 붙이는 편이 배우지 않아도 쓸 수 있습니다.
     */
    private fun pickDate(current: java.time.LocalDate) {
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.course_cond_date)
            .setSelection(current.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            .setCalendarConstraints(
                // 지난 날짜의 코스는 짤 이유가 없습니다.
                CalendarConstraints.Builder()
                    .setValidator(DateValidatorPointForward.now())
                    .build()
            )
            .build()

        picker.addOnPositiveButtonClickListener { millis ->
            val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
            pickStartTime(date)
        }
        picker.show(parentFragmentManager, "result_date")
    }

    private fun pickStartTime(date: java.time.LocalDate) {
        val current = courseViewModel.startTime ?: java.time.LocalTime.of(9, 0)
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour(current.hour)
            .setMinute(current.minute)
            .setTitleText(R.string.course_cond_start)
            .build()

        picker.addOnPositiveButtonClickListener {
            courseViewModel.reschedule(
                date,
                java.time.LocalTime.of(picker.hour, picker.minute),
                mainViewModel.sunTimes
            )
        }
        picker.show(parentFragmentManager, "result_start_time")
    }

    private fun applyTopInset() {
        binding.layoutResultTop.applyTopSystemBarInset()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private val HOUR_MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        private const val ARG_COURSE_ID = "course_id"

        /** 저장한 코스를 여는 진입점. */
        fun forSaved(courseId: Long) = CourseResultFragment().apply {
            arguments = Bundle().apply { putLong(ARG_COURSE_ID, courseId) }
        }
    }
}
