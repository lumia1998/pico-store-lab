package dev.nkanf.picostore.core.state

import android.content.Context
import dev.nkanf.picostore.core.sdk.PicoDevice
import dev.nkanf.picostore.core.sdk.StoreAppSummary
import dev.nkanf.picostore.core.sdk.StoreRegion
import org.json.JSONArray

internal object CatalogSeedLoader {
    fun loadGlobalSeeds(appContext: Context): List<StoreAppSummary> = runCatching {
        val text = appContext.assets.open("catalog.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(text)
        (0 until arr.length()).map { idx ->
            val obj = arr.getJSONObject(idx)
            StoreAppSummary(
                itemId = obj.getString("itemId"),
                packageName = obj.getString("packageName"),
                name = obj.getString("name"),
                versionCode = 0L,
                price = "0",
                region = StoreRegion.GLOBAL,
            )
        }
    }.getOrDefault(emptyList())

    fun seedsFor(
        region: StoreRegion,
        device: PicoDevice,
        globalSeeds: List<StoreAppSummary>,
    ): List<StoreAppSummary> =
        if (region == StoreRegion.GLOBAL) {
            globalSeeds
        } else {
            val videoApp = if (device == PicoDevice.SPACE_PRO) {
                StoreAppSummary(
                    itemId = "7633313726493491206",
                    packageName = "com.ss.android.picotv",
                    name = "PICO TV",
                    versionCode = 0L,
                    price = "0",
                    iconUrl = "https://static.appstore.picovr.com/developer-platform/submission/assets/icon/2026-05-18/b0e6ed59346e7fab9a653d99eb90ecd7.png",
                    summary = "PICO Space Pro 上的视频入口，聚合影视、音乐和直播内容。",
                    region = StoreRegion.CN,
                )
            } else {
                StoreAppSummary(
                    itemId = "3159",
                    packageName = "com.ss.android.ttvr",
                    name = "PICO 视频",
                    versionCode = 0L,
                    price = "0",
                    coverUrl = "https://static.appstore.picovr.com/developer-platform/submission/assets/cover_art/square/2024-05-13/7fcdacf67faa451b92b6d744486976ad.png",
                    summary = "在 PICO 头显里看电影、剧集和全景视频。",
                    region = StoreRegion.CN,
                )
            }
            listOf(
                StoreAppSummary(
                    itemId = "7677488165888163845",
                    packageName = "com.JigSpace.JigViewer",
                    name = "JigSpace",
                    versionCode = 0L,
                    price = "0",
                    iconUrl = "https://static.appstore.picovr.com/developer-platform/submission/assets/icon/2026-08-26/aaacc47e1eba5063844798ebbc7dd22d.png",
                    summary = "把 3D 模型和步骤说明放进空间里，适合演示、教学和产品讲解。",
                    region = StoreRegion.CN,
                ),
                videoApp,
                StoreAppSummary(
                    itemId = "7699788148594950180",
                    packageName = "cn.wps.moffice_eng",
                    name = "WPS Office",
                    versionCode = 0L,
                    price = "0",
                    iconUrl = "https://static.appstore.picovr.com/developer-platform/submission/assets/icon/2026-10-27/1b4d99faa96a6e54221262b7307bec50.jpeg",
                    summary = "在空间里查看、编辑文档，做演示和扫描，把办公桌带进 VR。",
                    region = StoreRegion.CN,
                ),
            )
        }
}
