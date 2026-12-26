package com.youngs.picview.ui.home

import android.graphics.Typeface
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.youngs.picview.MainActivity
import com.youngs.picview.R
import com.youngs.picview.databinding.FragmentHomeBinding
import com.youngs.picview.databinding.ItemQuickActionBinding
import com.youngs.picview.domain.guide.SiseonGuide
import com.youngs.picview.domain.light.SunTimes
import com.youngs.picview.domain.spot.SpotFactsTable
import com.youngs.picview.ui.calendar.CalendarFragment
import com.youngs.picview.ui.detail.DetailFragment
import com.youngs.picview.ui.guide.SiseonGuideActivity
import com.youngs.picview.ui.main.MainViewModel
import com.youngs.picview.ui.map.MapFragment
import com.youngs.picview.ui.mission.MissionFragment
import com.youngs.picview.ui.model.SpotItem
import com.youngs.picview.ui.region.bindRegionTitle
import com.youngs.picview.util.LatLng
import com.youngs.picview.util.SpotBookmark
import com.youngs.picview.util.UserLocation
import com.youngs.picview.util.applyTopSystemBarInset
import com.youngs.picview.util.byBatchim
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 홈 — "오늘 어디로 갈까"를 사진 한 장으로 답합니다.
 *
 * 첫 화면은 추천 1위 장소의 사진과 이유, 도착 시각이 채웁니다. 다른 후보,
 * 바로 가기, 오늘의 빛, 날씨는 그 아래에서 이어집니다.
 */
class HomeFragment : Fragment(R.layout.fragment_home), MainActivity.TabRoot {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MainViewModel by activityViewModels()

    private lateinit var nextAdapter: HomeSpotAdapter

    /** 추천 1위. 큰 사진의 주인공이고 시선 가이드도 이 장소의 말로 시작합니다. */
    private var topSpot: SpotItem? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentHomeBinding.bind(view)

        binding.scrollHome.applyTopSystemBarInset()
        binding.tvHomeBrand.bindRegionTitle(this)
        renderDate()
        setupActions()
        observe()
    }

    /** 시각과 찜은 다른 화면에 다녀오는 사이 달라집니다. */
    override fun onResume() {
        super.onResume()
        renderTimes()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) renderTimes()
    }

    private fun renderDate() {
        binding.tvHomeDate.text = LocalDate.now()
            .format(DateTimeFormatter.ofPattern(getString(R.string.home_date_format), Locale.KOREAN))
        binding.tvHomeDate.setOnClickListener {
            (activity as? MainActivity)?.pushScreen(CalendarFragment())
        }
    }

    private fun observe() {
        nextAdapter = HomeSpotAdapter(sunTimes = { viewModel.sunTimes }, onClick = ::openDetail)
        binding.rvHomeBest.adapter = nextAdapter

        viewModel.spotData.observe(viewLifecycleOwner) { spots ->
            // 홈은 사진으로 고르는 화면이라 사진 없는 곳은 탐색에만 둡니다.
            // 지역에 사진이 하나도 없을 때만 그대로 보여 줍니다.
            val all = spots.orEmpty()
            val best = all.filter { it.imageUrl.isNotBlank() }.ifEmpty { all }.take(1 + NEXT_COUNT)
            topSpot = best.firstOrNull()
            // 순서가 바뀌면 목록이 직전 첫 칸을 붙잡고 따라가 밀린 채 시작합니다.
            nextAdapter.submitList(best.drop(1)) { _binding?.rvHomeBest?.scrollToPosition(0) }
            binding.layoutHomeBest.isVisible = best.size > 1
            renderHeroPhoto()
            renderTimes()
        }
        viewModel.isLoading.observe(viewLifecycleOwner) { renderTimes() }
        viewModel.loadFailed.observe(viewLifecycleOwner) { renderHero() }
        viewModel.goldenHourData.observe(viewLifecycleOwner) { renderTimes() }
        UserLocation.latLng.observe(viewLifecycleOwner) { renderHero() }

        // 날씨는 저마다 다른 때 도착합니다. 도착하는 대로 다시 그립니다.
        viewModel.temperatureC.observe(viewLifecycleOwner) { renderWeather() }
        viewModel.skyState.observe(viewLifecycleOwner) { renderWeather() }
        viewModel.hourlyTemps.observe(viewLifecycleOwner) { renderWeather() }
    }

    private fun renderTimes() {
        renderHero()
        renderLight()
        renderWeather()
        nextAdapter.notifyItemRangeChanged(0, nextAdapter.itemCount)
    }

    // ─────────────────────── 오늘 갈 만한 곳 ───────────────────────

    private fun renderHeroPhoto() {
        val url = topSpot?.imageUrl.orEmpty()
        if (url.isBlank()) {
            // 사진이 없는 곳은 카드의 빛 색이 그대로 바탕이 됩니다.
            Glide.with(this).clear(binding.ivHomeHero)
            return
        }
        Glide.with(this).load(url).centerCrop()
            .transition(DrawableTransitionOptions.withCrossFade(200))
            .into(binding.ivHomeHero)
    }

    private fun renderHero() {
        val spot = topSpot
        val context = requireContext()

        binding.cardHomeHero.setCardBackgroundColor(
            ContextCompat.getColor(
                context,
                // 사진이 없는 곳은 지금의 빛 색 위에 흰 글씨로, 고르는 중에는 조용한 바탕으로.
                if (spot != null) viewModel.sunTimes.phaseNow().heroColorRes else R.color.bg_card_muted
            )
        )
        binding.layoutHeroSpot.isVisible = spot != null
        binding.layoutHeroStatus.isVisible = spot == null
        binding.cardHomeHero.isClickable = spot != null

        if (spot == null) {
            val failed = viewModel.loadFailed.value == true
            // 아직 한 번도 못 받은 것과, 받았는데 비어 있는 것은 다른 말입니다.
            val waiting = !failed &&
                (viewModel.isLoading.value == true || viewModel.spotData.value == null)
            binding.progressHome.isVisible = waiting
            binding.btnHeroRetry.isVisible = !waiting
            binding.tvHeroStatus.setText(
                when {
                    waiting -> R.string.home_hero_loading
                    failed -> R.string.home_hero_failed
                    else -> R.string.home_hero_empty
                }
            )
            return
        }

        val facts = SpotFactsTable.of(spot.title, spot.contentTypeId)
        binding.tvHeroTitle.text = spot.title
        binding.tvHeroReason.text = facts.note
        binding.tvHeroTime.text = arriveText(context, viewModel.sunTimes, facts.bestPhase)

        val travel = LatLng.parseOrNull(spot.mapy, spot.mapx)
            ?.let { UserLocation.travelLine(context, it) }.orEmpty()
        binding.tvHeroTravel.isVisible = travel.isNotEmpty()
        binding.tvHeroTravel.text = travel

        binding.btnHeroFavorite.setImageResource(
            if (SpotBookmark.isSaved(context, spot.contentId)) R.drawable.ic_heart_filled
            else R.drawable.ic_heart
        )
    }

    // ─────────────────────── 오늘의 빛 ───────────────────────

    private fun renderLight() {
        val sun = viewModel.sunTimes
        val now = LocalTime.now()

        binding.viewDayLight.sunTimes = sun
        binding.viewDayLight.nowTime = now
        binding.tvLightNow.text = lightLine(sun, now)
        renderDaylight(sun)
    }

    /** "지금은 오전이에요. 다음 황금시간은 오늘 16:26" */
    private fun lightLine(sun: SunTimes, now: LocalTime): String {
        val next = sun.nextGolden(now) ?: return getString(
            if (viewModel.isLoading.value == true) R.string.home_sun_loading
            else R.string.course_sun_unknown
        )
        val phase = sun.phaseAt(now)
        val head = getString(
            R.string.home_is_now,
            phase.label,
            phase.label.byBatchim(
                getString(R.string.home_copula_batchim),
                getString(R.string.home_copula_plain)
            )
        )
        val day = getString(
            if (next.isTomorrow) R.string.home_next_tomorrow else R.string.home_next_today
        )
        return head + " " + getString(R.string.home_next_golden_at, day, next.start.hhmm())
    }

    /** 낮 길이. 일출·일몰이 다 있을 때만 보입니다. */
    private fun renderDaylight(sun: SunTimes) {
        val sunrise = sun.sunrise
        val sunset = sun.sunset
        val minutes = if (sunrise != null && sunset != null) {
            (sunset.toSecondOfDay() - sunrise.toSecondOfDay()) / 60
        } else 0

        binding.tvDaylightLine.isVisible = minutes > 0
        if (minutes > 0) {
            binding.tvDaylightLine.text = highlightDuration(
                getString(R.string.sun_arc_daylight, minutes / 60, minutes % 60),
                "${minutes / 60}시간 ${minutes % 60}분"
            )
        }
    }

    /**
     * 문장 안의 시간만 굵고 진하게.
     *
     * 문장 전체가 한 색이면 "13시간 29분"을 찾으려고 처음부터 읽어야 합니다.
     * 나머지는 매일 같은 말이고 바뀌는 건 숫자뿐입니다.
     */
    private fun highlightDuration(text: String, duration: String): CharSequence {
        val start = text.indexOf(duration)
        if (start < 0) return text

        return SpannableString(text).apply {
            setSpan(
                ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.maple_600)),
                start, start + duration.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            setSpan(
                StyleSpan(Typeface.BOLD),
                start, start + duration.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    // ─────────────────────── 날씨 ───────────────────────

    private fun renderWeather() {
        val temp = viewModel.temperatureC.value
        val feels = viewModel.feelsLikeC.value
        val row = binding.statWeather

        row.root.isVisible = temp != null || viewModel.skyState.value != null
        row.tvWeatherTemp.text = degrees(temp)
        row.tvWeatherSky.text =
            weatherLine(requireContext(), viewModel.skyState.value, feels, viewModel.humidityPercent.value)
        row.tvWeatherNote.text = weatherNote(temp, feels)
        row.tvWeatherNote.isVisible = temp != null && feels != null

        binding.viewTempCurve.temps = viewModel.hourlyTemps.value.orEmpty()
    }

    /**
     * 기온과 체감의 차이를 한 줄로 풀어 씁니다.
     *
     * 숫자 셋을 나란히 두면 "그래서 어떻다는 건가"가 남습니다. 차이가
     * 어디서 왔는지(여름은 습도, 겨울은 바람) 말해 주면 숫자가 판단이 됩니다.
     *
     * 1℃ 차이는 말하지 않습니다. 반올림 때문에 생기는 값이라 근거가 약합니다.
     */
    private fun weatherNote(temp: Double?, feels: Double?): String {
        if (temp == null || feels == null) return ""
        val diff = (feels - temp).roundToInt()
        return when {
            diff >= 2 -> getString(R.string.home_weather_hotter, diff)
            diff <= -2 -> getString(R.string.home_weather_colder, -diff)
            else -> getString(R.string.home_weather_same)
        }
    }

    // ─────────────────────── 이동 ───────────────────────

    private fun setupActions() {
        binding.cardHomeHero.setOnClickListener { topSpot?.let(::openDetail) }
        binding.btnHeroFavorite.setOnClickListener { topSpot?.let(::toggleFavorite) }
        binding.btnHeroRetry.setOnClickListener { (activity as? MainActivity)?.reloadData() }
        binding.tvHomeBestMore.setOnClickListener { goToTab(R.id.tab_explore) }
        binding.cardGuideEntry.setOnClickListener { openGuide() }
        buildQuickActions()
    }

    private fun openDetail(spot: SpotItem) {
        (activity as? MainActivity)?.pushScreen(DetailFragment.newInstance(spot))
    }

    private fun toggleFavorite(spot: SpotItem) {
        val added = SpotBookmark.toggle(requireContext(), spot)
        renderHero()
        Toast.makeText(
            requireContext(),
            if (added) R.string.bookmark_added else R.string.bookmark_removed,
            Toast.LENGTH_SHORT
        ).show()
    }

    /** 시선 가이드. 추천 장소가 있으면 그 장소의 빛·구도로 시작합니다. */
    private fun openGuide() {
        val spot = topSpot
        val intent = if (spot != null) {
            val facts = SpotFactsTable.of(spot.title, spot.contentTypeId)
            SiseonGuideActivity.intent(
                requireContext(),
                spotTitle = spot.title,
                contextId = SiseonGuide.contextIdFor(facts.bestPhase),
                guideId = SiseonGuide.guideIdFor(facts)
            )
        } else {
            SiseonGuideActivity.intent(requireContext())
        }
        startActivity(intent)
    }

    /**
     * 빠른 이동 타일.
     *
     * 전에는 넓은 버튼 두 개(지도·촬영 캘린더)였습니다. 버튼은 "누르면 뭔가
     * 실행된다"는 신호라 화면 이동에는 무겁고, 두 개뿐이라 미션·일기 같은
     * 나머지 기능이 홈에서 보이지 않았습니다.
     *
     * 타일 색은 시안의 QA_0~3 에서 가져왔습니다. 넷을 나란히 두었을 때 서로
     * 구분되게 하려는 것이고, 단풍 한 계열만 쓰던 화면에 숨통을 틔워 줍니다.
     */
    private fun buildQuickActions() {
        val container = binding.layoutQuickActions
        container.removeAllViews()

        // 일기는 하단 탭에 이미 있어 타일까지 두면 같은 곳으로 가는 길이
        // 두 개가 됩니다. 대신 이 화면의 주 행동인 빛 스케줄을 첫 칸에 둡니다.
        val actions = listOf(
            QuickAction(
                R.drawable.qa_course, R.string.home_qa_course
            ) { goToTab(R.id.tab_course) },
            QuickAction(
                R.drawable.qa_map, R.string.home_open_map
            ) { (activity as? MainActivity)?.pushScreen(MapFragment()) },
            QuickAction(
                R.drawable.qa_calendar, R.string.home_qa_calendar
            ) { (activity as? MainActivity)?.pushScreen(CalendarFragment()) },
            QuickAction(
                R.drawable.qa_mission, R.string.home_qa_mission
            ) { (activity as? MainActivity)?.pushScreen(MissionFragment()) }
        )

        // 타일 그림은 정사각형입니다. 화면 폭에서 여백과 칸 사이 간격을 뺀 뒤
        // 넷으로 나눠 높이를 직접 정합니다. adjustViewBounds 만으로는
        // 칸마다 높이가 조금씩 달라져 라벨 줄이 어긋납니다.
        val gap = resources.getDimensionPixelSize(R.dimen.space_s)
        val side = resources.getDimensionPixelSize(R.dimen.screen_padding)
        val tile = (resources.displayMetrics.widthPixels - side * 2 - gap * 3) / actions.size

        actions.forEachIndexed { index, action ->
            val item = ItemQuickActionBinding.inflate(layoutInflater, container, false)
            item.ivQaIcon.setImageResource(action.iconRes)
            item.ivQaIcon.layoutParams.height = tile
            item.tvQaLabel.setText(action.labelRes)
            item.ivQaIcon.contentDescription = getString(action.labelRes)
            item.ivQaIcon.setOnClickListener { action.onClick() }

            // 타일 사이 간격. 마지막 칸 뒤에는 넣지 않습니다.
            if (index < actions.lastIndex) {
                (item.root.layoutParams as ViewGroup.MarginLayoutParams).marginEnd = gap
            }
            container.addView(item.root)
        }
    }

    private data class QuickAction(
        @DrawableRes val iconRes: Int,
        @StringRes val labelRes: Int,
        val onClick: () -> Unit
    )

    private fun goToTab(tabId: Int) {
        (activity as? MainActivity)?.selectTab(tabId)
    }

    override fun scrollToTop() {
        _binding?.scrollHome?.smoothScrollTo(0, 0)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        /** 큰 사진 다음에 늘어놓을 후보 수. */
        private const val NEXT_COUNT = 7
    }
}
