package com.xlzhen.webgames

import android.app.GameManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.PowerManager
import android.view.View
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class GamePerformanceManagerTest {

    @Test
    fun manifest_declaresGameCategoryIsGameAndGameModeConfig() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appInfo = context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA,
        )

        assertEquals(
            "App should declare android:appCategory=\"game\"",
            ApplicationInfo.CATEGORY_GAME,
            appInfo.category,
        )
        @Suppress("DEPRECATION")
        assertTrue(
            "App should declare android:isGame=\"true\"",
            (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0,
        )
        assertNotNull("Manifest meta-data should be present", appInfo.metaData)
        assertTrue(
            "Manifest should declare android.game_mode_config",
            appInfo.metaData.containsKey("android.game_mode_config"),
        )
    }

    @Test
    fun computeTargetFrameDurationNanos_adaptsToGameModeAndRefreshRate() {
        val perf120Hz = GamePerformanceManager.computeTargetFrameDurationNanos(
            refreshRateHz = 120f,
            gameMode = GameManager.GAME_MODE_PERFORMANCE,
        )
        val standard120Hz = GamePerformanceManager.computeTargetFrameDurationNanos(
            refreshRateHz = 120f,
            gameMode = GameManager.GAME_MODE_STANDARD,
        )
        val battery120Hz = GamePerformanceManager.computeTargetFrameDurationNanos(
            refreshRateHz = 120f,
            gameMode = GameManager.GAME_MODE_BATTERY,
        )

        assertEquals(8_333_333L, perf120Hz)
        assertEquals(16_666_667L, standard120Hz)
        assertEquals(33_333_333L, battery120Hz)
    }

    @Test
    fun frameLoadTracker_entersHighLoadOnConsecutiveJankAndRecoversOnSmoothFrames() {
        val target = 16_666_667L
        val jankyFrame = 25_000_000L
        val smoothFrame = 16_000_000L
        val tracker = GamePerformanceManager.FrameLoadTracker(
            jankFramesToEnterBurst = 3,
            smoothFramesToExitBurst = 4,
        )

        assertFalse(tracker.recordFrame(smoothFrame, target))
        assertFalse(tracker.isHighLoadActive)

        // Two janky frames are not yet a sustained burst
        assertFalse(tracker.recordFrame(jankyFrame, target))
        assertFalse(tracker.recordFrame(jankyFrame, target))
        assertFalse(tracker.isHighLoadActive)

        // Third consecutive janky frame triggers high-load boost
        assertTrue(tracker.recordFrame(jankyFrame, target))
        assertTrue(tracker.isHighLoadActive)

        // Smooth frames recover after hysteresis count
        assertFalse(tracker.recordFrame(smoothFrame, target))
        assertFalse(tracker.recordFrame(smoothFrame, target))
        assertFalse(tracker.recordFrame(smoothFrame, target))
        assertTrue(tracker.isHighLoadActive)

        assertTrue(tracker.recordFrame(smoothFrame, target))
        assertFalse(tracker.isHighLoadActive)
    }

    @Test
    fun thermalStatusGuard_flagsSevereAndAbove() {
        assertFalse(GamePerformanceManager.isThermalStatusSevere(PowerManager.THERMAL_STATUS_NONE))
        assertFalse(GamePerformanceManager.isThermalStatusSevere(PowerManager.THERMAL_STATUS_MODERATE))
        assertTrue(GamePerformanceManager.isThermalStatusSevere(PowerManager.THERMAL_STATUS_SEVERE))
        assertTrue(GamePerformanceManager.isThermalStatusSevere(PowerManager.THERMAL_STATUS_CRITICAL))
    }

    @Test
    fun webActivity_configuresHardwareAcceleratedGameWebViewAndLifecycleSafely() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, WebActivity::class.java).apply {
            putExtra("url", "file:///android_asset/webgames/games/coinpusher/index.html")
        }
        ActivityScenario.launch<WebActivity>(intent).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                val webView = activity.findViewById<WebView>(R.id.webView)
                assertNotNull(webView)
                assertEquals(View.LAYER_TYPE_HARDWARE, webView.layerType)
                assertEquals(WebView.RENDERER_PRIORITY_IMPORTANT, webView.rendererRequestedPriority)
                assertFalse(webView.rendererPriorityWaivedWhenNotVisible)
            }
        }
    }
}
