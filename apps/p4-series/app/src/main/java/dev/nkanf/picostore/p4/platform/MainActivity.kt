package dev.nkanf.picostore.p4.platform

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.nkanf.picostore.p4.ui.P4StoreRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val controller = (application as P4StoreApplication).storeController
        setContent {
            P4StoreRoot(controller)
        }
    }

    override fun onResume() {
        super.onResume()
        (application as P4StoreApplication).storeController.refreshInstalledSnapshot()
    }
}
