package org.maplibre.compose.map

import android.os.StrictMode
import android.os.strictmode.DiskReadViolation
import android.os.strictmode.Violation
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runAndroidComposeUiTest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertTrue
import org.maplibre.android.maps.MapLibreMapOptions

/**
 * Reproduces https://github.com/maplibre/maplibre-compose/issues/831
 *
 * [MapLibreMapOptions.createFromAttributes] calls [android.content.Context.getFilesDir] to set the
 * default action-journal path. [android.app.ContextImpl.getFilesDir] always runs
 * `File.exists()`, which StrictMode treats as a disk read. [AndroidMapView] invokes this from the
 * [androidx.compose.ui.viewinterop.AndroidView] factory on the UI thread, so apps that enable
 * `detectDiskReads()` + `penaltyDeath()` crash when the map is first composed.
 */
@OptIn(ExperimentalTestApi::class)
class StrictModeMapOptionsTest {
  @Test
  fun createFromAttributes_performsDiskReadOnCallingThread() =
    runAndroidComposeUiTest<ComponentActivity> {
      val violations = CopyOnWriteArrayList<Violation>()
      val previousPolicy = StrictMode.getThreadPolicy()
      try {
        activity!!.runOnUiThread {
          StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
              .detectDiskReads()
              .penaltyListener(DirectExecutor, violations::add)
              .build()
          )
          MapLibreMapOptions.createFromAttributes(activity!!)
        }
      } finally {
        activity!!.runOnUiThread { StrictMode.setThreadPolicy(previousPolicy) }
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
