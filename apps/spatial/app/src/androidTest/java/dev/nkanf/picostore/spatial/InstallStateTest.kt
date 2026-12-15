package dev.nkanf.picostore.spatial

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.nkanf.picostore.core.data.LocalAppScanner
import dev.nkanf.picostore.core.data.SpatialInstaller
import dev.nkanf.picostore.core.data.TrackedAppsStore
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstallStateTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val scanner = LocalAppScanner(app, TrackedAppsStore(app))

    @Test fun installedVersionAndArchiveMustMatch() {
        val local = requireNotNull(scanner.findInstalled(app.packageName))
        val archive = File(app.applicationInfo.sourceDir)
        val installer = SpatialInstaller(app, {}, { _, _ -> })
        try {
            installer.verifyApkBeforeInstall(archive, app.packageName, true, local.versionCode)
            val wrongVersion = runCatching {
                installer.verifyApkBeforeInstall(archive, app.packageName, true, local.versionCode + 1)
            }
            assertTrue(wrongVersion.exceptionOrNull() is IllegalArgumentException)
            val testApp = instrumentation.context
            assertFalse(installer.confirmedSignerConflict(File(testApp.applicationInfo.sourceDir), testApp.packageName))
        } finally {
            installer.close()
        }
    }

    @Test fun cleanupKeepsNewerApksAndOtherPackages() {
        val installer = SpatialInstaller(app, {}, { _, _ -> })
        val pkg = "test.cleanup.probe${System.nanoTime()}"
        val files = listOf("$pkg-1", "$pkg-2", "$pkg-3", "$pkg.other-1").map {
            installer.cachedApk("$it-${"0".repeat(32)}.apk")
        }
        try {
            files.forEach { file ->
                file.parentFile?.mkdirs()
                assertTrue(file.createNewFile())
            }
            installer.cleanupInstalledPackageApks(pkg, 2)
            assertEquals(listOf(false, false, true, true), files.map { it.exists() })
        } finally {
            files.forEach { it.delete() }
            installer.close()
        }
    }
}
