package dev.nkanf.picostore.core.platform

import dev.nkanf.picostore.core.state.SpatialStoreController

/**
 * Implemented by each edition's Application class so shared WebView activities in :core
 * can communicate back with the active SpatialStoreController without coupling to an edition.
 */
interface StoreControllerHost {
    val storeController: SpatialStoreController
}
