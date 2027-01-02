package com.youngs.picview.util

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.youngs.picview.domain.region.Region

/**
 * 앱 전체가 함께 보는 "지금 고른 지역".
 *
 * 촬영지 목록·날씨·해·거리 기준·화면 제목이 모두 이 값을 따릅니다.
 */
object CurrentRegion {

    private val _region = MutableLiveData(Region.JEONGEUP)

    /** 지역을 바꾸거나 중심 좌표가 채워지면 알립니다. */
    val live: LiveData<Region> get() = _region

    val value: Region get() = _region.value ?: Region.JEONGEUP

    fun init(context: Context) {
        AppPrefs.region(context)?.let { _region.value = it }
    }

    /** 지역을 고릅니다. 같은 지역이면 이미 알아낸 중심 좌표를 지킵니다. */
    fun select(context: Context, region: Region) {
        val next = when (region.key) {
            value.key -> value
            Region.JEONGEUP.key -> Region.JEONGEUP
            else -> region
        }
        AppPrefs.setRegion(context, next)
        if (next != value) _region.value = next
    }

    /** 촬영지에서 알아낸 중심을 채웁니다. 그사이 지역이 바뀌었으면 버립니다. */
    fun fillCenter(context: Context, region: Region, center: LatLng) {
        if (region.key != value.key || value.center != null) return
        val next = value.copy(center = center)
        // 사용자가 고른 적이 없으면 저장하지 않습니다. 저장은 곧 "골랐다"는 뜻입니다.
        if (AppPrefs.region(context) != null) AppPrefs.setRegion(context, next)
        _region.value = next
    }
}
