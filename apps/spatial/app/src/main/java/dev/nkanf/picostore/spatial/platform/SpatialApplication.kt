package dev.nkanf.picostore.spatial.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import dev.nkanf.picostore.core.platform.StoreControllerHost
import dev.nkanf.picostore.core.state.SpatialStoreController
import dev.nkanf.picostore.core.state.StoreEditionConfig
import dev.nkanf.picostore.spatial.BuildConfig
import dev.nkanf.picostore.spatial.mainApp

class SpatialApplication : Application(), StoreControllerHost {
    override lateinit var storeController: SpatialStoreController
        private set

    override fun onCreate() {
        super.onCreate()
        storeController = SpatialStoreController(
            context = this,
            edition = StoreEditionConfig(
                prefsName = "spatial_store_prefs",
                trackedAppsPrefsName = "spatial_tracked_apps",
                editionKey = "psp",
                assetPrefix = "pico-store-psp-os6-",
                editionLabel = "PSP 空间版 (PICO OS 6)",
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
            ),
        )
        launch(::mainApp)
    }

    override fun onTerminate() {
        if (::storeController.isInitialized) {
            storeController.close()
        }
        super.onTerminate()
    }
}
