package com.youngs.picview.ui.region

import android.widget.TextView
import androidx.fragment.app.Fragment
import com.youngs.picview.MainActivity
import com.youngs.picview.R
import com.youngs.picview.util.CurrentRegion

/** 탭 머리의 "정읍 시선". 고른 지역을 따라 바뀌고, 누르면 지역 고르기를 엽니다. */
fun TextView.bindRegionTitle(fragment: Fragment) {
    CurrentRegion.live.observe(fragment.viewLifecycleOwner) { region ->
        text = context.getString(R.string.brand_region, region.shortName)
        contentDescription = context.getString(R.string.cd_region_change, text)
    }
    setOnClickListener {
        (fragment.activity as? MainActivity)?.pushScreen(RegionPickerFragment())
    }
}
