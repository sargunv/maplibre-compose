package org.maplibre.compose.map

import android.os.StrictMode
import android.os.strictmode.DiskReadViolation
import android.os.strictmode.Violation
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertTrue
import org.maplibre.android.maps.MapLibreMapOptions

/**
 * Reproduces https://github.com/maplibre/maplibre-compose/issues/831
 *
 * [MapLibreMapOptions.createFromAttributes] calls [android.content.Context.getFilesDir] to set the
 * default action-journal path. [android.app.ContextImpl.getFilesDir] always runs `File.exists()`,
 * which StrictMode treats as a disk read. [AndroidMapView] invokes this from the
 * [androidx.compose.ui.viewinterop.AndroidView] factory on the UI thread, so apps that enable
 * `detectDiskReads()` + `penaltyDeath()` crash when the map is first composed.
 */
class StrictModeMapOptionsTest {
  @Test
  fun createFromAttributes_performsDiskReadOnCallingThread() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.targetContext
    val violations = CopyOnWriteArrayList<Violation>()

    instrumentation.runOnMainSync {
      val previousPolicy = StrictMode.getThreadPolicy()
      try {
        StrictMode.setThreadPolicy(
          StrictMode.ThreadPolicy.Builder()
            .detectDiskReads()
            .penaltyListener(DirectExecutor, violations::add)
            .build()
        )
        MapLibreMapOptions.createFromAttributes(context)
      } finally {
        StrictMode.setThreadPolicy(previousPolicy)
      }
    }

    val diskReads = violations.filterIsInstance<DiskReadViolation>()
    assertTrue(
      diskReads.isNotEmpty(),
      "Expected DiskReadViolation from MapLibreMapOptions.createFromAttributes, got: $violations",
    )
  }

  private companion object {
    val DirectExecutor = Executor { it.run() }
  }
}
