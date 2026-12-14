package dev.nkanf.picostore.spatial.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import dev.nkanf.picostore.spatial.mainApp
import dev.nkanf.picostore.spatial.state.SpatialStoreController

class SpatialApplication : Application() {
    lateinit var storeController: SpatialStoreController
        private set

    override fun onCreate() {
        super.onCreate()
        storeController = SpatialStoreController(this)
        launch(::mainApp)
    }

    override fun onTerminate() {
        if (::storeController.isInitialized) {
            storeController.close()
        }
        super.onTerminate()
    }
}
