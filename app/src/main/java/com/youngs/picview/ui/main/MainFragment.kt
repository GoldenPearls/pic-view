package com.youngs.picview.ui.main

import com.youngs.picview.util.applyTopSystemBarInset
import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.PopupMenu
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.youngs.picview.MainActivity
import com.youngs.picview.R
import com.youngs.picview.databinding.FragmentMainBinding
import com.youngs.picview.domain.light.nextBestTime
import com.youngs.picview.domain.spot.SpotFactsTable
import com.youngs.picview.ui.adapter.SpotAdapter
import com.youngs.picview.ui.detail.DetailFragment
import com.youngs.picview.ui.guide.GuideActivity
import com.youngs.picview.ui.guide.GuideActivity.Companion.putSpotPlace
import com.youngs.picview.ui.map.MapFragment
import com.youngs.picview.ui.model.SpotItem
import com.youngs.picview.ui.model.byRecommendation
import com.youngs.picview.util.AppPrefs
import com.youngs.picview.util.CurrentRegion
import com.youngs.picview.util.LatLng
import com.youngs.picview.util.UserLocation
import com.youngs.picview.util.distanceKmTo
import com.youngs.picview.util.matchStatusBarHeight

/**
 * 탐색 — 빛이 맞는 출사 (시안).
 *
 * 위에서부터 검색 → 정렬 → 장소 사진. 지도는 제목 옆 버튼입니다. 첫 줄의 물음이 "무엇을"이 아니라
 * "어떤 순서로 볼까"입니다 — 추천순(포토스코어), 거리순(내 위치 기준·모르면 시내),
 * 빛 좋은 시간순(그 장소의 빛이 맞는 다음 시각이 가까운 순).
 * 카테고리는 오른쪽 필터 버튼 뒤에 있습니다.
 */
class MainFragment : Fragment(R.layout.fragment_main) {
    private var recyclerViewState: Parcelable? = null

    private var _binding: FragmentMainBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MainViewModel by activityViewModels()

    private enum class SortMode { RECO, DIST, LIGHT }
    private var sortMode = SortMode.RECO

    private lateinit var spotAdapter: SpotAdapter

    /** 뷰가 만들어지기 전에 검색칸을 열어 달라는 요청이 왔을 때 기억해 둡니다. */
    private var focusSearchWhenReady = false

    override fun onPause() {
        super.onPause()
        recyclerViewState = binding.rvPhotoSpots.layoutManager?.onSaveInstanceState()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentMainBinding.bind(view)

        CurrentRegion.live.observe(viewLifecycleOwner) {
            binding.tvMainTitle.text = getString(R.string.explore_title, it.shortName)
        }

        // 헤더가 접히면 정렬 줄이 화면 맨 위로 올라옵니다.
        // AppBar 가 상태바를 피하지 않으면 그때 칩이 시계·배터리에 겹칩니다.
        binding.appbar.applyTopSystemBarInset()
        binding.viewStatusBar.matchStatusBarHeight()

        setListeners()
        setupSearch()
        setObserve()
        renderCategoryFilter()

        recyclerViewState?.let {
            binding.rvPhotoSpots.layoutManager?.onRestoreInstanceState(it)
        }

        if (focusSearchWhenReady) {
            focusSearchWhenReady = false
            focusSearch()
        }
    }

    // ───────────────────── 검색 ─────────────────────

    /**
     * 장소 이름·주소 검색.
     *
     * 지도 화면의 돋보기가 "탐색 탭이 검색을 맡는다"며 이리로 보냈지만
     * 정작 여기에 검색칸이 없었습니다. 글자를 칠 때마다 바로 거르고,
     * 검색어는 ViewModel 에 남아 탭을 오가도 유지됩니다.
     */
    private fun setupSearch() {
        val field = binding.etSearch
        val restored = viewModel.currentQuery()
        if (field.text.toString() != restored) field.setText(restored)
        binding.btnSearchClear.isVisible = restored.isNotEmpty()

        field.doAfterTextChanged { text ->
            val query = text?.toString().orEmpty()
            binding.btnSearchClear.isVisible = query.isNotEmpty()
            viewModel.setQuery(query)
            binding.rvPhotoSpots.scrollToPosition(0)
        }
        field.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard()
                true
            } else false
        }
        binding.btnSearchClear.setOnClickListener {
            field.text?.clear()
            field.requestFocus()
        }
    }

    /** 다른 화면(지도의 돋보기)에서 검색칸을 바로 열고 싶을 때. */
    fun focusSearch() {
        val view = _binding ?: run {
            focusSearchWhenReady = true
            return
        }
        view.appbar.setExpanded(false, true)
        view.etSearch.requestFocus()
        view.etSearch.post {
            requireContext().getSystemService<InputMethodManager>()
                ?.showSoftInput(view.etSearch, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard() {
        val view = _binding ?: return
        view.etSearch.clearFocus()
        requireContext().getSystemService<InputMethodManager>()
            ?.hideSoftInputFromWindow(view.etSearch.windowToken, 0)
    }

    private fun setObserve() {
        spotAdapter = SpotAdapter(
            sunTimes = { viewModel.sunTimes },
            onItemClick = { spot -> openDetail(spot) },
            onShootClick = { spot -> startShoot(spot) },
            onFavoriteClick = { spot -> toastFavorite(spot) }
        )
        binding.rvPhotoSpots.adapter = spotAdapter

        viewModel.isLoading.observe(viewLifecycleOwner) { loading ->
            binding.progressBar.isVisible = loading
        }

        viewModel.isRefreshing.observe(viewLifecycleOwner) { refreshing ->
            binding.swipeRefresh.isRefreshing = refreshing
        }

        viewModel.filteredSpots.observe(viewLifecycleOwner) { filteredList ->
            val ordered = sorted(filteredList)
            submitOrdered(ordered)
            renderListState(filteredList.isEmpty())
        }

        // 목록을 아예 못 받아온 경우엔 '다시 시도' 를 띄웁니다.
        viewModel.loadFailed.observe(viewLifecycleOwner) {
            renderListState(viewModel.filteredSpots.value.isNullOrEmpty())
        }

        // 해 시각이 도착하면 카드의 "16:26부터" 를 다시 씁니다.
        viewModel.goldenHourData.observe(viewLifecycleOwner) { refreshCards() }

        // 내 위치가 들어오거나 바뀌면 거리순 순서와 카드의 "차로 N분" 을 다시 잽니다.
        // 목록 항목은 그대로라 DiffUtil 이 다시 그리지 않으므로 직접 갱신합니다.
        UserLocation.latLng.observe(viewLifecycleOwner) {
            val list = viewModel.filteredSpots.value.orEmpty()
            if (sortMode == SortMode.DIST) submitOrdered(sorted(list))
            refreshCards()
        }
    }

    /** 목록 항목은 그대로인데 시각·거리·찜처럼 카드 바깥의 값이 바뀌었을 때. */
    private fun refreshCards() = spotAdapter.notifyItemRangeChanged(0, spotAdapter.itemCount)

    /** 상세에서 찜하고 돌아오면 하트가 바뀌어 있어야 합니다. */
    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) refreshCards()
    }

    /**
     * 정렬된 목록을 올리고, 목록을 맨 위로 돌립니다.
     *
     * [ListAdapter.submitList] 는 차이 계산을 뒤에서 하므로, 그 직후에
     * `scrollToPosition(0)` 을 불러도 계산이 끝나는 순간 리사이클러뷰가
     * **직전 맨 위 카드를 붙잡고** 그 카드가 옮겨 간 자리까지 따라갑니다.
     * 그래서 정렬을 바꿔도 화면은 정렬 전 첫 카드에서 시작해 "정렬이 안
     * 먹는다"로 보였습니다.
     * 차이 계산이 끝난 뒤에 맨 위로 옮겨야 정렬한 순서의 첫 카드가 보입니다.
     */
    private fun submitOrdered(ordered: List<SpotItem>) {
        spotAdapter.submitList(ordered) {
            val view = _binding ?: return@submitList
            view.rvPhotoSpots.scrollToPosition(0)
        }
    }

    private fun toastFavorite(spot: SpotItem) {
        Toast.makeText(
            requireContext(),
            if (AppPrefs.isFavorite(requireContext(), spot.contentId)) {
                R.string.detail_favorited
            } else {
                R.string.detail_unfavorited
            },
            Toast.LENGTH_SHORT
        ).show()
    }

    // ───────────────────── 정렬 ─────────────────────

    private fun sorted(list: List<SpotItem>): List<SpotItem> = when (sortMode) {
        SortMode.RECO -> list.byRecommendation(UserLocation.rankingOrigin())
        SortMode.DIST -> {
            // 내 위치에서 가까운 순. 위치를 모르면 지역 중심 기준(UserLocation.origin).
            val from = UserLocation.origin()
            list.sortedBy { spot ->
                LatLng.parseOrNull(spot.mapy, spot.mapx)
                    ?.let { from?.distanceKmTo(it) }
                    ?: Double.MAX_VALUE
            }
        }
        SortMode.LIGHT -> list.sortedBy { minutesUntilBestLight(it) }
    }

    /** 이 장소의 빛이 맞는 다음 때까지 남은 분. 지금이 그때면 0 이라 맨 앞에 옵니다. */
    private fun minutesUntilBestLight(spot: SpotItem): Long =
        viewModel.sunTimes
            .nextBestTime(SpotFactsTable.of(spot).bestPhase)
            ?.minutesAway ?: Long.MAX_VALUE

    /** 목록 / 빈 상태 / 로드 실패 세 가지를 한 곳에서 정리합니다. */
    private fun renderListState(isEmpty: Boolean) {
        val failed = viewModel.loadFailed.value == true
        val query = viewModel.currentQuery()

        binding.rvPhotoSpots.isVisible = !isEmpty
        binding.layoutEmpty.isVisible = isEmpty

        if (!isEmpty) return

        when {
            failed -> {
                binding.tvEmptyTitle.setText(R.string.error_title)
                binding.tvEmptyDesc.setText(R.string.error_desc)
            }
            // 검색어 때문에 비었으면 카테고리 이야기를 하면 안 됩니다.
            query.isNotBlank() -> {
                binding.tvEmptyTitle.text = getString(R.string.explore_search_empty_title, query)
                binding.tvEmptyDesc.setText(R.string.explore_search_empty_desc)
            }
            else -> {
                binding.tvEmptyTitle.setText(R.string.empty_title)
                binding.tvEmptyDesc.setText(R.string.empty_desc)
            }
        }
        binding.btnRetry.isVisible = failed
    }

    private fun setListeners() {
        binding.swipeRefresh.setColorSchemeResources(R.color.maple_500)
        binding.swipeRefresh.setOnRefreshListener {
            (activity as? MainActivity)?.refresh(userInitiated = true)
        }

        binding.chipGroupSort.setOnCheckedStateChangeListener { _, checkedIds ->
            sortMode = when (checkedIds.firstOrNull()) {
                R.id.chip_sort_dist -> SortMode.DIST
                R.id.chip_sort_light -> SortMode.LIGHT
                else -> SortMode.RECO
            }
            val ordered = sorted(viewModel.filteredSpots.value.orEmpty())
            submitOrdered(ordered)
            binding.appbar.setExpanded(true, true)
        }

        binding.btnCategoryFilter.setOnClickListener { showCategoryMenu(it) }

        binding.btnRetry.setOnClickListener {
            (activity as? MainActivity)?.reloadData()
        }

        binding.btnMap.setOnClickListener {
            (activity as? MainActivity)?.pushScreen(MapFragment())
        }
    }

    /** 걸러 보는 중이면 버튼을 단풍색으로. 목록이 짧은 이유가 화면에 남아야 합니다. */
    private fun renderCategoryFilter() {
        val filtering = viewModel.getCurrentCategory() != SpotCategory.ALL
        binding.btnCategoryFilter.setColorFilter(
            ContextCompat.getColor(
                requireContext(), if (filtering) R.color.maple_500 else R.color.text_secondary
            )
        )
    }

    /** 카테고리 선택. 시안의 첫 줄을 정렬에 내주고 이쪽으로 옮겼습니다. */
    private fun showCategoryMenu(anchor: View) {
        val categories = listOf(
            R.string.category_all to SpotCategory.ALL,
            R.string.category_nature to SpotCategory.NATURE,
            R.string.category_culture to SpotCategory.CULTURE,
            R.string.category_leports to SpotCategory.LEPORTS,
            R.string.category_food to SpotCategory.FOOD
        )
        PopupMenu(requireContext(), anchor).apply {
            categories.forEachIndexed { index, (labelRes, _) ->
                menu.add(0, index, index, getString(labelRes))
            }
            setOnMenuItemClickListener { item ->
                viewModel.setCategory(categories[item.itemId].second)
                renderCategoryFilter()
                binding.rvPhotoSpots.scrollToPosition(0)
                true
            }
            show()
        }
    }

    private fun openDetail(spot: SpotItem) {
        (activity as? MainActivity)?.pushScreen(DetailFragment.newInstance(spot))
    }

    /**
     * 카드의 카메라 — 이 장소의 촬영 시작. 상세 화면의 "촬영 시작"과 같은
     * 곳(앱 카메라)으로 같은 정보를 넘겨, 여기서 찍은 사진도 이 장소의 방문
     * 기록이 되고 점수도 미션에 셉니다.
     */
    private fun startShoot(spot: SpotItem) {
        val intent = Intent(requireContext(), GuideActivity::class.java).apply {
            putExtra(GuideActivity.EXTRA_SPOT_NAME, spot.title)
            putExtra(GuideActivity.EXTRA_SPOT_TYPE, spot.contentTypeId)
            putExtra(GuideActivity.EXTRA_PHASE, viewModel.sunTimes.phaseNow().name)
            putExtra(GuideActivity.EXTRA_CONTENT_ID, spot.contentId)
            putExtra(GuideActivity.EXTRA_SCORE, viewModel.scoreOf(spot.contentId)?.total ?: spot.score)
            putExtra(GuideActivity.EXTRA_IMAGE_URL, spot.imageUrl)
            putSpotPlace(spot)
        }
        startActivity(intent)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
