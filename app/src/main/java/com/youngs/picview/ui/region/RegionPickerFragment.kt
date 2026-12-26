package com.youngs.picview.ui.region

import android.Manifest
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.asFlow
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.youngs.picview.R
import com.youngs.picview.data.repository.RegionRepository
import com.youngs.picview.databinding.FragmentRegionPickerBinding
import com.youngs.picview.databinding.ItemRegionBinding
import com.youngs.picview.domain.region.Region
import com.youngs.picview.util.CurrentRegion
import com.youngs.picview.util.UserLocation
import com.youngs.picview.util.applyTopSystemBarInset
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 지역 고르기.
 *
 * 이름으로 찾기 · 시도로 좁히기 · 지금 있는 곳, 세 갈래입니다. 고르면 바로
 * 돌아가고, 촬영지와 날씨를 다시 받는 일은 MainActivity 가 [CurrentRegion]
 * 을 보고 합니다.
 */
class RegionPickerFragment : Fragment(R.layout.fragment_region_picker) {

    private var _binding: FragmentRegionPickerBinding? = null
    private val binding get() = _binding!!

    private val adapter = RegionAdapter(::choose)
    private var all: List<Region> = emptyList()

    /** 고른 시도 코드. 검색어가 있으면 무시하고 전국에서 찾습니다. */
    private var sidoCode: String = CurrentRegion.value.regnCode

    private val locationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) chooseHere()
        else toast(getString(R.string.region_here_denied))
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentRegionPickerBinding.bind(view)

        binding.rootRegion.applyTopSystemBarInset()
        binding.btnRegionBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.rvRegion.adapter = adapter
        binding.rvRegion.itemAnimator = null
        binding.etRegionSearch.doAfterTextChanged { if (all.isNotEmpty()) render() }
        binding.btnRegionRetry.setOnClickListener { load() }
        binding.btnRegionHere.setOnClickListener {
            if (UserLocation.hasPermission(requireContext())) {
                chooseHere()
            } else {
                locationPermission.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }

        load()
    }

    private fun load() {
        binding.layoutRegionMessage.isVisible = false
        binding.progressRegion.isVisible = true
        viewLifecycleOwner.lifecycleScope.launch {
            val regions = RegionRepository.regions()
            binding.progressRegion.isVisible = false
            if (regions == null) {
                showMessage(getString(R.string.region_load_failed), canRetry = true)
                return@launch
            }
            all = regions
            buildSidoChips()
            render()
        }
    }

    private fun buildSidoChips() {
        val group = binding.chipsRegionSido
        group.setOnCheckedStateChangeListener(null)
        group.removeAllViews()

        val sidos = all.distinctBy { it.regnCode }
        if (sidos.none { it.regnCode == sidoCode }) sidoCode = sidos.first().regnCode

        sidos.forEach { sido ->
            group.addView(Chip(requireContext()).apply {
                id = View.generateViewId()
                text = sido.sidoShort
                isCheckable = true
                isChecked = sido.regnCode == sidoCode
                tag = sido.regnCode
            })
        }
        // 전북처럼 뒤쪽에 있는 시도도 고른 칩이 보이는 자리에서 엽니다.
        group.post {
            val chip = group.findViewById<View>(group.checkedChipId) ?: return@post
            (group.parent as? HorizontalScrollView)?.scrollTo(chip.left - group.paddingLeft, 0)
        }
        group.setOnCheckedStateChangeListener { chips, checked ->
            val chip = checked.firstOrNull()?.let { chips.findViewById<Chip>(it) }
            sidoCode = chip?.tag as? String ?: return@setOnCheckedStateChangeListener
            // 칩을 누른 것은 검색을 그만두고 둘러보겠다는 뜻입니다.
            binding.etRegionSearch.text?.clear()
            render()
            binding.rvRegion.scrollToPosition(0)
        }
    }

    private fun render() {
        val query = binding.etRegionSearch.text.toString().filterNot { it.isWhitespace() }
        val shown = if (query.isEmpty()) {
            all.filter { it.regnCode == sidoCode }
        } else {
            all.filter { region ->
                region.fullName.filterNot { it.isWhitespace() }.contains(query) ||
                    region.shortName.filterNot { it.isWhitespace() }.contains(query)
            }
        }
        adapter.submitList(shown)
        if (shown.isEmpty()) showMessage(getString(R.string.region_no_match), canRetry = false)
        else binding.layoutRegionMessage.isVisible = false
    }

    private fun showMessage(text: String, canRetry: Boolean) {
        binding.tvRegionMessage.text = text
        binding.btnRegionRetry.isVisible = canRetry
        binding.layoutRegionMessage.isVisible = true
    }

    private fun chooseHere() {
        binding.btnRegionHere.isEnabled = false
        binding.btnRegionHere.setText(R.string.region_here_finding)
        viewLifecycleOwner.lifecycleScope.launch {
            UserLocation.refresh(requireContext())
            val here = withTimeoutOrNull(LOCATE_TIMEOUT_MS) {
                UserLocation.latLng.asFlow().filterNotNull().first()
            }
            val region = here?.let { RegionRepository.nearest(it) }
            binding.btnRegionHere.isEnabled = true
            binding.btnRegionHere.setText(R.string.region_here)

            if (region == null) {
                toast(getString(R.string.region_here_failed))
            } else {
                toast(getString(R.string.region_changed, region.fullName))
                choose(region)
            }
        }
    }

    private fun choose(region: Region) {
        CurrentRegion.select(requireContext(), region)
        parentFragmentManager.popBackStack()
    }

    private fun toast(text: String) =
        Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvRegion.adapter = null
        _binding = null
    }

    private companion object {
        const val LOCATE_TIMEOUT_MS = 10_000L
    }
}

private class RegionAdapter(
    private val onClick: (Region) -> Unit
) : ListAdapter<Region, RegionAdapter.VH>(DIFF) {

    class VH(val binding: ItemRegionBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemRegionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val region = getItem(position)
        val selected = region.key == CurrentRegion.value.key
        with(holder.binding) {
            tvRegionName.text = region.name
            tvRegionSido.text = region.sidoName
            tvRegionSido.isVisible = region.sidoName != region.name
            ivRegionCheck.isVisible = selected
            rowRegion.isSelected = selected
            rowRegion.setOnClickListener { onClick(region) }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<Region>() {
            override fun areItemsTheSame(a: Region, b: Region) = a.key == b.key
            override fun areContentsTheSame(a: Region, b: Region) = a == b
        }
    }
}
