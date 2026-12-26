package com.youngs.picview.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.youngs.picview.R
import kotlin.math.roundToInt

/**
 * 앱 전체가 함께 쓰는 "내 위치".
 *
 * 거리·이동 시간·포토스코어의 접근성 항목은 모두 이 한 점에서 잽니다.
 * 예전에는 탐색 목록·코스 장소 고르기는 시내 고정 좌표, 지도 시트만
 * 내 위치를 써서 같은 장소가 화면마다 다른 거리로 나왔습니다.
 *
 * 위치를 모르는 동안(권한 없음·아직 측위 전)에는 고른 지역의 중심으로 물러나고,
 * 문구도 "중심에서" 로 기준을 밝힙니다. 값이 들어오면 [latLng] 를 보고
 * 있는 화면이 스스로 다시 그립니다.
 */
object UserLocation {

    private val _latLng = MutableLiveData<LatLng?>(null)

    /** 마지막으로 알아낸 내 위치. 모르면 null. */
    val latLng: LiveData<LatLng?> get() = _latLng

    /** 지금 알고 있는 내 위치. 화면을 그릴 때 바로 읽는 용도입니다. */
    fun current(): LatLng? = _latLng.value

    /**
     * 거리를 잴 출발점. 내 위치를 알면 그곳, 모르면 고른 지역의 중심.
     * 둘 다 모르면 null 이고, 그때는 거리를 말하지 않습니다.
     */
    fun origin(): LatLng? = current() ?: CurrentRegion.value.center

    /**
     * 점수가 같은 곳의 순서를 정할 기준점. 멀리 있으면 고른 지역의 중심입니다.
     *
     * 정읍에서 제주를 보는 사람에게 "가까운 곳"은 육지에 가장 가까운 추자도가
     * 됩니다. 어차피 그 지역에 가서 움직이므로 중심에서 잽니다.
     */
    fun rankingOrigin(): LatLng? {
        val center = CurrentRegion.value.center
        val here = current() ?: return center
        return if (center == null || canEstimateDrive(here.distanceKmTo(center))) here else center
    }

    /** 지금 거리 기준이 내 위치인지(true) 시내인지(false). */
    fun isFromMe(): Boolean = current() != null

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** 다른 곳(지도의 위치 소스 등)에서 받은 좌표를 나눠 씁니다. */
    fun update(lat: Double, lng: Double) {
        val next = LatLng(lat, lng)
        if (_latLng.value != next) _latLng.postValue(next)
    }

    /**
     * 위치를 새로 읽습니다. 권한이 없으면 아무 일도 하지 않습니다.
     *
     * 마지막 위치를 먼저 받아 화면을 빨리 채우고, 이어서 현재 위치를
     * 한 번 더 물어 갱신합니다. 한 번 읽는 것이라 고정밀(GPS)로 묻습니다 —
     * 균형 모드는 네트워크 측위가 없는 기기(무무 등)에서 아무 값도 못 받습니다.
     * 측위가 아예 안 되면 둘 다 null 이 와서 지역 중심 기준 그대로 남습니다.
     */
    @SuppressLint("MissingPermission")
    fun refresh(context: Context) {
        if (!hasPermission(context)) return
        val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
        client.lastLocation.addOnSuccessListener { loc ->
            loc?.let { update(it.latitude, it.longitude) }
        }
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc -> loc?.let { update(it.latitude, it.longitude) } }
    }

    /**
     * [to] 로 떠날 때 출발지로 삼을 내 위치. 모르거나 너무 멀면 null 입니다.
     *
     * 서울에서 정읍 코스를 짜는 사람에게 첫 곳까지 네 시간을 셈하면 하루가
     * 이동으로 끝납니다. 그때는 그 지역에 닿은 뒤부터의 코스로 봅니다.
     */
    fun startNear(to: LatLng, mode: TravelMode): LatLng? = current()?.takeIf {
        estimateTravelMinutes(it.distanceKmTo(to), mode) <= NEAR_MINUTES
    }

    private const val NEAR_MINUTES = 90

    /**
     * "내 위치에서 차로 8분" / "중심에서 차로 1시간 20분". 멀면 "내 위치에서 직선 288km".
     * 카드·장소 고르기·지도 시트가 모두 이 한 문장을 씁니다.
     */
    fun travelLine(context: Context, to: LatLng): String {
        val from = origin() ?: return ""
        val km = from.distanceKmTo(to)
        if (!canEstimateDrive(km)) {
            return context.getString(
                if (isFromMe()) R.string.spot_far_from_me else R.string.spot_far_from_city,
                km.roundToInt()
            )
        }
        val minutes = estimateTravelMinutes(km, TravelMode.CAR)
        val duration = formatTravelMinutes(context, minutes)
        return context.getString(
            if (isFromMe()) R.string.spot_travel_from_me else R.string.spot_travel_from_city,
            duration
        )
    }

    /** 분을 "8분" 또는 "1시간 20분" 으로. 시외에서 보면 몇 백 분이 나와 시간으로 접습니다. */
    fun formatTravelMinutes(context: Context, minutes: Int): String {
        if (minutes < 60) return context.getString(R.string.travel_minutes, minutes)
        val h = minutes / 60
        val m = minutes % 60
        return if (m == 0) context.getString(R.string.travel_hours, h)
        else context.getString(R.string.travel_hours_minutes, h, m)
    }
}
