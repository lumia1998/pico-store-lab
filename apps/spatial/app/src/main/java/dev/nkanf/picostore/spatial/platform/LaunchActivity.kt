package dev.nkanf.picostore.spatial.platform

import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

class LaunchActivity : SpatialLaunchActivity() {
    override fun onResume() {
        super.onResume()
        (application as? SpatialApplication)?.storeController?.reconcileInstalledState()
    }
}
