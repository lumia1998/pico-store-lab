package dev.nkanf.picostore.p4.platform

import android.app.Application
import dev.nkanf.picostore.p4.state.SpatialStoreController

class P4StoreApplication : Application() {
    lateinit var storeController: SpatialStoreController
        private set

    override fun onCreate() {
        super.onCreate()
        storeController = SpatialStoreController(this)
    }

    override fun onTerminate() {
        if (::storeController.isInitialized) {
            storeController.close()
        }
        super.onTerminate()
    }
}
