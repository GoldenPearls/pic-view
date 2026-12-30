package com.youngs.picview.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.youngs.picview.BuildConfig
import com.youngs.picview.ui.model.SpotItem
import java.net.URLEncoder

/**
 * 네이버 지도로 길찾기를 엽니다. 앱이 없으면 웹 지도로 갑니다.
 *
 * 상세 화면과 코스 타임라인이 함께 씁니다.
 */
fun openDirections(context: Context, spot: SpotItem, mode: TravelMode = TravelMode.CAR) {
    val name = encodePlace(spot.title)

    // 좌표가 없으면(다녀온 곳에서 왔는데 아직 못 채운 경우) 이름으로
    // 검색한 지도를 엽니다. 빈 좌표로 길찾기를 열면 바다 한가운데가 나옵니다.
    if (spot.mapx.isBlank() || spot.mapy.isBlank()) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://map.naver.com/v5/search/$name"))
        )
        return
    }

    val app = Intent(
        Intent.ACTION_VIEW,
        Uri.parse(directionsAppUrl(spot.mapy, spot.mapx, spot.title, mode))
    ).addCategory(Intent.CATEGORY_BROWSABLE)

    if (app.resolveActivity(context.packageManager) != null) {
        context.startActivity(app)
    } else {
        context.startActivity(
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse(directionsWebUrl(spot.mapy, spot.mapx, spot.title, mode))
            )
        )
    }
}

/** 네이버 지도 앱을 여는 주소. 출발지를 비우면 앱이 내 위치에서 시작합니다. */
internal fun directionsAppUrl(lat: String, lng: String, title: String, mode: TravelMode): String {
    val route = when (mode) {
        TravelMode.CAR -> "car"
        TravelMode.WALK -> "walk"
        TravelMode.TRANSIT -> "public"
    }
    return "nmap://route/$route?dlat=$lat&dlng=$lng" +
        "&dname=${encodePlace(title)}&appname=${BuildConfig.APPLICATION_ID}"
}

/** 앱이 없을 때 여는 웹 지도 주소. 대중교통을 부르는 말이 앱과 다릅니다. */
internal fun directionsWebUrl(lat: String, lng: String, title: String, mode: TravelMode): String {
    val route = when (mode) {
        TravelMode.CAR -> "car"
        TravelMode.WALK -> "walk"
        TravelMode.TRANSIT -> "transit"
    }
    return "https://map.naver.com/v5/directions/-/$lng,$lat,${encodePlace(title)},,,/$route"
}

/** 빈칸은 %20 으로. URLEncoder 의 "+" 는 주소 경로에서 더하기 글자로 읽힙니다. */
private fun encodePlace(title: String) = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
