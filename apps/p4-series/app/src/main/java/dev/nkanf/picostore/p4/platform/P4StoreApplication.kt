package dev.nkanf.picostore.p4.platform

import android.app.Application
import dev.nkanf.picostore.core.platform.StoreControllerHost
import dev.nkanf.picostore.core.state.SpatialStoreController
import dev.nkanf.picostore.core.state.StoreEditionConfig
import dev.nkanf.picostore.p4.BuildConfig

class P4StoreApplication : Application(), StoreControllerHost {
    override lateinit var storeController: SpatialStoreController
        private set

    override fun onCreate() {
        super.onCreate()
        storeController = SpatialStoreController(
            context = this,
            edition = StoreEditionConfig(
                prefsName = "p4_store_prefs",
                trackedAppsPrefsName = "p4_tracked_apps",
                editionKey = "p4",
                assetPrefix = "pico-store-p4-series-os5-",
                editionLabel = "P4 Series 轻量化版 (PICO OS 5)",
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
            ),
        )
    }

    override fun onTerminate() {
        if (::storeController.isInitialized) {
            storeController.close()
        }
        super.onTerminate()
    }
}
