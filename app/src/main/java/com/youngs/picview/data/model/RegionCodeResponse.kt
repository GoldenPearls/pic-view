package com.youngs.picview.data.model

import com.google.gson.annotations.SerializedName

/** 관광공사 ldongCode2(법정동 코드) 전체 목록 응답. 한 줄이 시군구 하나입니다. */
data class RegionCodeResponse(
    @SerializedName("response") val response: RegionCodeEnvelope? = null
)

data class RegionCodeEnvelope(
    @SerializedName("body") val body: RegionCodeBody? = null
)

data class RegionCodeBody(
    @SerializedName("items") val items: RegionCodeItems? = null,
    @SerializedName("totalCount") val totalCount: Int? = null
)

data class RegionCodeItems(
    @SerializedName("item") val item: List<RegionCodeItem>? = null
)

data class RegionCodeItem(
    @SerializedName("lDongRegnCd") val regnCode: String? = null,
    @SerializedName("lDongRegnNm") val regnName: String? = null,
    @SerializedName("lDongSignguCd") val signguCode: String? = null,
    @SerializedName("lDongSignguNm") val signguName: String? = null
)
