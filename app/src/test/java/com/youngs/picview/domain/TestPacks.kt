package com.youngs.picview.domain

import com.youngs.picview.domain.region.RegionPack
import com.youngs.picview.domain.region.RegionPacks
import java.io.File

/** 앱에 실제로 들어가는 지역 팩을 그대로 읽습니다. */
object TestPacks {
    val assets = File("src/main/assets")
    val folders: List<File> get() = File(assets, "regions").listFiles()!!.filter { it.isDirectory }

    fun parse(folder: File): RegionPack =
        RegionPack.parse(File(folder, "pack.json").readText(), "regions/${folder.name}")

    val jeongeup: RegionPack by lazy { parse(File(assets, "regions/52-180")) }

    fun install() = RegionPacks.init { folders.map(::parse) }
}
