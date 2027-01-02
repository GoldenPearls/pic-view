package com.youngs.picview.domain.palette

import androidx.annotation.ColorInt
import com.youngs.picview.domain.region.RegionPacks

/**
 * 색감 팔레트 (시안 13:2).
 *
 * 흔한 필터는 "빈티지 3", "필름 A" 처럼 이름이 색을 설명하지 못합니다.
 * 지역 팩의 팔레트는 **그 지역에서 실제로 찍히는 것**에서 색을 가져옵니다.
 * [com.youngs.picview.domain.frame.FrameTheme] 과 id 를 맞춰, 한 장에 겹쳐
 * 썼을 때 따로 놀지 않게 합니다.
 *
 * 색은 세 단씩입니다. 그림자·중간·밝은 곳에 각각 어떤 색을 얹을지가
 * 색감의 전부라서입니다. [PaletteGrader] 가 이 셋으로 밝기 사다리를
 * 만들어 사진에 입힙니다.
 */
data class ColorPalette(
    val id: String,
    val label: String,
    /** 목록에 붙는 한 줄. 무엇을 찍을 때 어울리는지 */
    val note: String,
    @ColorInt val shadow: Int,
    @ColorInt val mid: Int,
    @ColorInt val highlight: Int
) {
    /** 목록 카드에 늘어놓을 세 칸. */
    val swatches: List<Int> get() = listOf(shadow, mid, highlight)
}

object ColorPalettes {

    /** 어느 지역에서나 쓰는 팔레트. */
    val COMMON: List<ColorPalette> = listOf(
        ColorPalette(
            "SUNSET", "해 질 녘", "낮은 해의 주황빛",
            shadow = 0xFF2F1712.toInt(), mid = 0xFFCF6A3C.toInt(), highlight = 0xFFFCE0BD.toInt()
        ),
        ColorPalette(
            "SEA", "물빛", "바다와 호수의 푸른 결",
            shadow = 0xFF10242C.toInt(), mid = 0xFF3F7C8C.toInt(), highlight = 0xFFE4F1EF.toInt()
        ),
        ColorPalette(
            "FOREST", "숲길", "나무 그늘의 초록",
            shadow = 0xFF172216.toInt(), mid = 0xFF557A4C.toInt(), highlight = 0xFFEAF0D2.toInt()
        ),
        ColorPalette(
            "NIGHT", "밤 산책", "해가 진 뒤의 남색",
            shadow = 0xFF131528.toInt(), mid = 0xFF4B4F80.toInt(), highlight = 0xFFE9E2EE.toInt()
        )
    )

    /** 이 지역에서 고를 수 있는 팔레트. 지역 팔레트가 앞에 옵니다. */
    fun forRegion(regionKey: String): List<ColorPalette> =
        RegionPacks.of(regionKey)?.palettes.orEmpty() + COMMON
}
