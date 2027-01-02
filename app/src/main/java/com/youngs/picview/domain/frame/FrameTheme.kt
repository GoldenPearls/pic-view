package com.youngs.picview.domain.frame

import androidx.annotation.ColorInt
import com.youngs.picview.domain.region.RegionPacks

/**
 * 포토 프레임 테마.
 *
 * 지역 팩의 테마는 그 지역의 피사체에서 색을 가져옵니다("내장산 단풍").
 * 프레임을 고르는 일이 곧 "어디서 찍었는지"를 고르는 일이 되도록 하려는
 * 것입니다. 어느 지역에서나 쓰는 [FrameThemes.COMMON] 은 장소 대신 빛과
 * 풍경의 이름을 씁니다.
 */
data class FrameTheme(
    /** 작업 상태에 저장하는 값. 바꾸면 예전에 꾸민 프레임을 되살리지 못합니다. */
    val id: String,
    val label: String,
    /** 사진 아래 여백(폴라로이드의 넓은 아랫단) 색. */
    @ColorInt val paperColor: Int,
    /** 장소명 글자색. */
    @ColorInt val titleColor: Int,
    /** 날짜·출처 글자색. */
    @ColorInt val captionColor: Int,
    /** 사진 테두리에 얇게 두르는 색. */
    @ColorInt val accentColor: Int,
    /** 프레임 위에 흩어 놓는 장식 이모지. */
    val motif: String,
    /** 날짜 아래 한 줄. */
    val tagline: String,
    /** 네컷 사진 아래의 영문 표제. */
    val fourCutTitle: String,
    /** 네컷 사진 아래의 우리말 표제. */
    val fourCutTagline: String,
    /** 프레임 선택 카드의 색 견본 세 칸(진한 → 옅은). */
    val swatches: List<Int>,
    /** 손그림 아트워크. 없으면 [PolaroidComposer]·[FourCutComposer] 가 그립니다. */
    val single: ArtworkSpec? = null,
    val fourCut: ArtworkSpec? = null
)

object FrameThemes {

    /** 어느 지역에서나 쓰는 테마. */
    val COMMON: List<FrameTheme> = listOf(
        FrameTheme(
            id = "SUNSET",
            label = "해 질 녘",
            paperColor = 0xFFFAEDE0.toInt(),
            titleColor = 0xFF33201A.toInt(),
            captionColor = 0xFF9A8274.toInt(),
            accentColor = 0xFFCF6A3C.toInt(),
            motif = "🌇",
            tagline = "해 질 녘의 빛",
            fourCutTitle = "SISEON · GOLDEN HOUR",
            fourCutTagline = "기우는 빛을 네 장면으로",
            swatches = listOf(0xFFB9532B.toInt(), 0xFFE39A6B.toInt(), 0xFFF5CFAE.toInt())
        ),
        FrameTheme(
            id = "SEA",
            label = "물빛",
            paperColor = 0xFFEDF3F3.toInt(),
            titleColor = 0xFF1B2A30.toInt(),
            captionColor = 0xFF75898F.toInt(),
            accentColor = 0xFF3F7C8C.toInt(),
            motif = "🌊",
            tagline = "물가에 머문 시간",
            fourCutTitle = "SISEON · BY THE WATER",
            fourCutTagline = "물가의 빛을 네 장면으로",
            swatches = listOf(0xFF2F6676.toInt(), 0xFF7FAFBB.toInt(), 0xFFCFE2E5.toInt())
        ),
        FrameTheme(
            id = "FOREST",
            label = "숲길",
            paperColor = 0xFFF0F2E8.toInt(),
            titleColor = 0xFF22291C.toInt(),
            captionColor = 0xFF7E8873.toInt(),
            accentColor = 0xFF557A4C.toInt(),
            motif = "🌲",
            tagline = "숲길을 걸은 날",
            fourCutTitle = "SISEON · FOREST WALK",
            fourCutTagline = "숲길에서 만난 네 장면",
            swatches = listOf(0xFF3F6138.toInt(), 0xFF8CAB7F.toInt(), 0xFFD3E0CA.toInt())
        ),
        FrameTheme(
            id = "NIGHT",
            label = "밤 산책",
            paperColor = 0xFFECEAF2.toInt(),
            titleColor = 0xFF20202F.toInt(),
            captionColor = 0xFF7F7D93.toInt(),
            accentColor = 0xFF4B4F80.toInt(),
            motif = "🌙",
            tagline = "불빛을 따라 걸은 밤",
            fourCutTitle = "SISEON · NIGHT WALK",
            fourCutTagline = "밤의 불빛을 네 장면으로",
            swatches = listOf(0xFF343860.toInt(), 0xFF7F83B0.toInt(), 0xFFCFD0E4.toInt())
        )
    )

    /** 이 지역에서 고를 수 있는 테마. 지역 테마가 앞에 옵니다. */
    fun forRegion(regionKey: String): List<FrameTheme> =
        RegionPacks.of(regionKey)?.frames.orEmpty() + COMMON

    /** 저장해 둔 id 로 찾습니다. 다른 지역의 테마로 꾸몄던 사진도 되살려야 합니다. */
    fun find(id: String): FrameTheme? =
        COMMON.firstOrNull { it.id == id }
            ?: RegionPacks.all.firstNotNullOfOrNull { pack -> pack.frames.firstOrNull { it.id == id } }
}
