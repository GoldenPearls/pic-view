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
    val name = URLEncoder.encode(spot.title, "UTF-8")

    // 좌표가 없으면(다녀온 곳에서 왔는데 아직 못 채운 경우) 이름으로
    // 검색한 지도를 엽니다. 빈 좌표로 길찾기를 열면 바다 한가운데가 나옵니다.
    if (spot.mapx.isBlank() || spot.mapy.isBlank()) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://map.naver.com/v5/search/$name"))
        )
        return
    }

    val (appRoute, webRoute) = when (mode) {
        TravelMode.CAR -> "car" to "car"
        TravelMode.WALK -> "walk" to "walk"
        TravelMode.TRANSIT -> "public" to "transit"
    }

    val app = Intent(
        Intent.ACTION_VIEW,
        Uri.parse(
            "nmap://route/$appRoute?dlat=${spot.mapy}&dlng=${spot.mapx}" +
                "&dname=$name&appname=${BuildConfig.APPLICATION_ID}"
        )
    ).addCategory(Intent.CATEGORY_BROWSABLE)

    if (app.resolveActivity(context.packageManager) != null) {
        context.startActivity(app)
    } else {
        context.startActivity(
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse(
                    "https://map.naver.com/v5/directions/-/" +
                        "${spot.mapx},${spot.mapy},$name,,,/$webRoute"
                )
            )
        )
    }
}
