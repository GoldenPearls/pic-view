package com.youngs.picview.domain.region

import android.widget.ImageView
import androidx.annotation.DrawableRes
import com.bumptech.glide.Glide

/**
 * 앱에 든 그림 한 장. 공용 그림은 drawable, 지역 팩의 그림은 assets 에 있습니다.
 *
 * 지역을 더할 때 res 를 건드리면 코드 생성(R)까지 물리므로, 팩의 그림은
 * 팩 폴더 안에 함께 둡니다.
 */
data class ContentImage(@DrawableRes val res: Int = 0, val asset: String? = null)

fun ImageView.show(image: ContentImage) {
    if (image.asset == null) {
        Glide.with(this).clear(this)
        setImageResource(image.res)
    } else {
        Glide.with(this).load("file:///android_asset/${image.asset}").into(this)
    }
}
