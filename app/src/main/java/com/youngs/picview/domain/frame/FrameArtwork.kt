package com.youngs.picview.domain.frame

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF

/**
 * 아트워크 파일과 사진 창의 자리.
 *
 * @param asset   assets 안의 경로
 * @param windows 사진이 들어갈 창 [왼쪽, 위, 오른쪽, 아래](px). 원본의 흰 영역을 잰
 *                값이라 파일을 바꾸면 함께 고쳐야 합니다.
 */
data class ArtworkSpec(val asset: String, val windows: List<List<Float>>)

/**
 * 손그림 프레임 아트워크 (시안 원본).
 *
 * 흰 사진 창을 투명하게 뚫은 WebP 를 지역 팩의 frames 폴더에 둡니다.
 * 합성은 두 겹입니다 — 사진을 창 좌표에 먼저 깔고 아트워크를 위에
 * 덮습니다. 창 안으로 넘어온 장식(찻잔의 김 · 들꽃 · 처마)이 반투명
 * 알파를 그대로 갖고 있어 사진 위에 자연스럽게 겹칩니다.
 */
class FrameArtwork private constructor(
    val bitmap: Bitmap,
    val windows: List<RectF>
) {

    companion object {
        /** 아트워크 원본 크기(px). 합성 결과물도 이 크기로 나갑니다. */
        const val WIDTH = 1024
        const val HEIGHT = 1536

        /** 아트워크가 없는 테마면 null. */
        fun load(context: Context, spec: ArtworkSpec?): FrameArtwork? {
            spec ?: return null
            return runCatching {
                context.assets.open(spec.asset).use { BitmapFactory.decodeStream(it) }
            }.getOrNull()?.let { bitmap ->
                FrameArtwork(bitmap, spec.windows.map { (l, t, r, b) -> RectF(l, t, r, b) })
            }
        }
    }
}
