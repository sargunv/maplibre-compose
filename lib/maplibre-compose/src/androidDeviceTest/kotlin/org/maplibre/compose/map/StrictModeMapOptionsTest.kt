package org.maplibre.compose.map

import android.os.StrictMode
import android.os.strictmode.DiskReadViolation
import android.os.strictmode.Violation
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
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
 *
 * On API 30 the death/listener is posted onto the main Looper after the call returns; wait for that
 * idle cycle instead of using `penaltyDeath()`, which would kill the instrumentation process.
 */
class StrictModeMapOptionsTest {
  @Test
  fun createFromAttributes_performsDiskReadOnCallingThread() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.targetContext
    val violations = CopyOnWriteArrayList<Violation>()
    val latch = CountDownLatch(1)
    val previousPolicy = arrayOfNulls<StrictMode.ThreadPolicy>(1)

    instrumentation.runOnMainSync {
      previousPolicy[0] = StrictMode.getThreadPolicy()
      StrictMode.setThreadPolicy(
        StrictMode.ThreadPolicy.Builder()
          .detectDiskReads()
          .penaltyListener(DirectExecutor) { violation ->
            violations.add(violation)
            latch.countDown()
          }
          .build()
      )
      MapLibreMapOptions.createFromAttributes(context)
    }
    // Flash disk-read violations are delivered on the next main-looper pass.
    instrumentation.waitForIdleSync()
    latch.await(2, TimeUnit.SECONDS)
    instrumentation.runOnMainSync {
      previousPolicy[0]?.let { StrictMode.setThreadPolicy(it) }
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
