package com.xlzhen.webgames

import android.app.Activity
import android.app.GameManager
import android.app.GameState
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.Display
import android.view.FrameMetrics
import android.view.View
import android.view.Window
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.annotation.VisibleForTesting
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Coordinates Android game recognition and dynamic resource boosting (ADPF) for WebView games:
 * - Game Mode API (API 31+): adapts frame targets & power efficiency to user/OEM game mode.
 * - Game State API (API 33+): signals loading boosts, menu content, and uninterruptible gameplay.
 * - PerformanceHintManager (API 31+): observes real rendered frame durations via
 *   [Window.OnFrameMetricsAvailableListener] (zero wakeup overhead when idle) and reports
 *   actual work durations to the Android scheduler so CPU frequency / big cores scale up on jank.
 * - WebView renderer priority (API 26+): keeps the WebView renderer process at important priority
 *   with hardware acceleration enabled.
 */
class GamePerformanceManager(
    private val activity: Activity,
    private val defaultGameplayScene: Boolean = false,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val loadTracker = FrameLoadTracker()

    private var hintSession: PerformanceHintManager.Session? = null
    private var preferredUpdateRateNanos: Long = DEFAULT_UPDATE_INTERVAL_NANOS
    private var lastReportTimeNanos: Long = 0L
    private var targetFrameDurationNanos: Long = DEFAULT_60_FPS_FRAME_NANOS
    private var isResumed: Boolean = false
    private var isFrameMetricsRegistered: Boolean = false
    private var isLoading: Boolean = false
    private var isInGameplay: Boolean = defaultGameplayScene
    private var isManualHighLoad: Boolean = false
    private var isThreadBoosted: Boolean = false
    private var originalThreadPriority: Int = Process.THREAD_PRIORITY_DEFAULT

    private val frameMetricsListener = Window.OnFrameMetricsAvailableListener { _, frameMetrics, dropCount ->
        if (!isResumed) return@OnFrameMetricsAvailableListener
        val totalDurationNanos = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
        val effectiveDurationNanos = if (dropCount > 0) {
            max(totalDurationNanos, targetFrameDurationNanos * (dropCount + 1))
        } else {
            totalDurationNanos
        }
        if (effectiveDurationNanos > 0L) {
            onFrameDurationMeasured(SystemClock.elapsedRealtimeNanos(), effectiveDurationNanos)
        }
    }

    /**
     * Applies game-oriented priority and hardware rendering settings to a [WebView],
     * and attaches an optional JS bridge (`window.AndroidGameBoost`) for explicit burst hints.
     */
    fun configureWebViewForGaming(webView: WebView) {
        webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webView.addJavascriptInterface(GameBoostJsBridge(), JS_BRIDGE_NAME)
    }

    /**
     * Refreshes system Game Mode, opens the ADPF [PerformanceHintManager.Session], and registers
     * [Window.OnFrameMetricsAvailableListener]. Must be called from [Activity.onResume].
     */
    fun onResume() {
        isResumed = true
        lastReportTimeNanos = 0L
        loadTracker.reset()

        val refreshRateHz = resolveDisplayRefreshRateHz()
        val gameMode = queryCurrentGameMode()
        targetFrameDurationNanos = computeTargetFrameDurationNanos(refreshRateHz, gameMode)

        openHintSessionIfSupported(gameMode)
        publishCurrentGameState()
        registerFrameMetricsListener()
    }

    /**
     * Unregisters frame metrics, restores thread priority, and closes the ADPF session when paused.
     * Must be called from [Activity.onPause].
     */
    fun onPause() {
        isResumed = false
        unregisterFrameMetricsListener()
        restoreThreadPriorityIfNeeded()
        closeHintSession()
    }

    /**
     * Cleans up any remaining resources. Must be called from [Activity.onDestroy].
     */
    fun onDestroy() {
        isResumed = false
        unregisterFrameMetricsListener()
        restoreThreadPriorityIfNeeded()
        closeHintSession()
    }

    /**
     * Signals that a WebView page/game has started loading so Android applies loading CPU/I/O boosts.
     */
    fun onPageLoadingStarted(isGamePage: Boolean) {
        isLoading = true
        isInGameplay = isGamePage || defaultGameplayScene
        publishCurrentGameState()
        reportSyntheticHighLoadHint(multiplier = LOADING_WORK_MULTIPLIER)
    }

    /**
     * Signals that a WebView page/game has finished loading and transitions to active gameplay or content mode.
     */
    fun onPageLoadingFinished(isGamePage: Boolean) {
        isLoading = false
        isInGameplay = isGamePage || defaultGameplayScene
        publishCurrentGameState()
    }

    /**
     * Explicitly marks the start of a heavy scene (e.g., physics/canvas burst) and requests extra CPU headroom.
     */
    fun beginHighLoad() {
        isManualHighLoad = true
        applyHighLoadBoostIfThermallySafe()
        publishCurrentGameState()
        reportSyntheticHighLoadHint(multiplier = HIGH_LOAD_WORK_MULTIPLIER)
    }

    /**
     * Releases an explicit high-load burst request once heavy work settles.
     */
    fun endHighLoad() {
        isManualHighLoad = false
        if (!loadTracker.isHighLoadActive) {
            restoreThreadPriorityIfNeeded()
            updatePowerEfficiencyPreference(preferPowerEfficiency = isBatteryGameMode())
        }
        publishCurrentGameState()
    }

    private fun registerFrameMetricsListener() {
        if (isFrameMetricsRegistered) return
        val window = activity.window ?: return
        try {
            window.addOnFrameMetricsAvailableListener(frameMetricsListener, mainHandler)
            isFrameMetricsRegistered = true
        } catch (_: Throwable) {
            isFrameMetricsRegistered = false
        }
    }

    private fun unregisterFrameMetricsListener() {
        if (!isFrameMetricsRegistered) return
        val window = activity.window
        try {
            window?.removeOnFrameMetricsAvailableListener(frameMetricsListener)
        } catch (_: Throwable) {
            // Ignore when window is already detached.
        } finally {
            isFrameMetricsRegistered = false
        }
    }

    private fun onFrameDurationMeasured(nowNanos: Long, frameDurationNanos: Long) {
        val stateChanged = loadTracker.recordFrame(frameDurationNanos, targetFrameDurationNanos)
        val highLoadActive = isManualHighLoad || loadTracker.isHighLoadActive

        if (stateChanged) {
            if (highLoadActive) {
                applyHighLoadBoostIfThermallySafe()
            } else {
                restoreThreadPriorityIfNeeded()
                updatePowerEfficiencyPreference(preferPowerEfficiency = isBatteryGameMode())
            }
            publishCurrentGameState()
        }

        val isJankyFrame = frameDurationNanos > (targetFrameDurationNanos * JANK_THRESHOLD_RATIO).toLong()
        val elapsedSinceLastReport = nowNanos - lastReportTimeNanos
        if (isJankyFrame || elapsedSinceLastReport >= preferredUpdateRateNanos) {
            lastReportTimeNanos = nowNanos
            val clampedDuration = frameDurationNanos.coerceIn(
                MIN_REPORTED_DURATION_NANOS,
                targetFrameDurationNanos * MAX_REPORTED_MULTIPLIER,
            )
            reportActualWorkDuration(clampedDuration)
        }
    }

    private fun resolveDisplayRefreshRateHz(): Float {
        val display = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager?.defaultDisplay
            }
        } catch (_: Throwable) {
            null
        } ?: try {
            val displayManager = activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        } catch (_: Throwable) {
            null
        }
        val rate = display?.refreshRate ?: DEFAULT_REFRESH_RATE_HZ
        return if (rate > 1f) rate else DEFAULT_REFRESH_RATE_HZ
    }

    private fun queryCurrentGameMode(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return GAME_MODE_STANDARD_COMPAT
        }
        return try {
            val gameManager = activity.getSystemService(GameManager::class.java)
            gameManager?.gameMode ?: GameManager.GAME_MODE_STANDARD
        } catch (_: Throwable) {
            GAME_MODE_STANDARD_COMPAT
        }
    }

    private fun isBatteryGameMode(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            queryCurrentGameMode() == GameManager.GAME_MODE_BATTERY
    }

    private fun openHintSessionIfSupported(gameMode: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        closeHintSession()
        try {
            val manager = activity.getSystemService(PerformanceHintManager::class.java) ?: return
            val updateRate = manager.preferredUpdateRateNanos
            if (updateRate > 0L) {
                preferredUpdateRateNanos = updateRate
            }
            hintSession = manager.createHintSession(
                intArrayOf(Process.myTid()),
                targetFrameDurationNanos,
            )
            updatePowerEfficiencyPreference(
                preferPowerEfficiency = gameMode == GameManager.GAME_MODE_BATTERY && !isManualHighLoad,
            )
        } catch (_: Throwable) {
            hintSession = null
        }
    }

    private fun closeHintSession() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            hintSession?.close()
        } catch (_: Throwable) {
            // Ignore device-specific close errors during teardown.
        } finally {
            hintSession = null
        }
    }

    private fun reportActualWorkDuration(durationNanos: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val session = hintSession ?: return
        if (durationNanos <= 0L) return
        try {
            session.reportActualWorkDuration(durationNanos)
        } catch (_: Throwable) {
            // Best-effort hint reporting; some emulators/ROMs stub ADPF.
        }
    }

    private fun reportSyntheticHighLoadHint(multiplier: Double) {
        val boostedDuration = (targetFrameDurationNanos * multiplier).roundToLong()
        reportActualWorkDuration(boostedDuration)
    }

    private fun updatePowerEfficiencyPreference(preferPowerEfficiency: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        try {
            hintSession?.setPreferPowerEfficiency(preferPowerEfficiency)
        } catch (_: Throwable) {
            // Optional API 35+ capability.
        }
    }

    private fun publishCurrentGameState() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        try {
            val gameManager = activity.getSystemService(GameManager::class.java) ?: return
            val mode = when {
                isInGameplay || isManualHighLoad || loadTracker.isHighLoadActive ->
                    GameState.MODE_GAMEPLAY_UNINTERRUPTIBLE
                else -> GameState.MODE_CONTENT
            }
            gameManager.setGameState(GameState(isLoading, mode))
        } catch (_: Throwable) {
            // Best-effort reporting on devices without GameManager support.
        }
    }

    private fun applyHighLoadBoostIfThermallySafe() {
        if (isThermalThrottlingSevere()) {
            return
        }
        updatePowerEfficiencyPreference(preferPowerEfficiency = false)
        if (!isThreadBoosted) {
            try {
                originalThreadPriority = Process.getThreadPriority(Process.myTid())
                Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
                isThreadBoosted = true
            } catch (_: Throwable) {
                isThreadBoosted = false
            }
        }
    }

    private fun restoreThreadPriorityIfNeeded() {
        if (!isThreadBoosted) return
        try {
            Process.setThreadPriority(originalThreadPriority)
        } catch (_: Throwable) {
            // Ignore restoration failure.
        } finally {
            isThreadBoosted = false
        }
    }

    private fun isThermalThrottlingSevere(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            val powerManager = activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val status = powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            isThermalStatusSevere(status)
        } catch (_: Throwable) {
            false
        }
    }

    private inner class GameBoostJsBridge {
        @JavascriptInterface
        fun beginHighLoad() {
            mainHandler.post { this@GamePerformanceManager.beginHighLoad() }
        }

        @JavascriptInterface
        fun endHighLoad() {
            mainHandler.post { this@GamePerformanceManager.endHighLoad() }
        }

        @JavascriptInterface
        fun setGameplayActive(active: Boolean) {
            mainHandler.post {
                isInGameplay = active || defaultGameplayScene
                publishCurrentGameState()
            }
        }
    }

    /**
     * Tracks rendered frame durations to detect sustained jank / high-load bursts and hysteresis recovery.
     */
    @VisibleForTesting
    internal class FrameLoadTracker(
        private val jankFramesToEnterBurst: Int = JANK_FRAMES_TO_ENTER_BURST,
        private val smoothFramesToExitBurst: Int = SMOOTH_FRAMES_TO_EXIT_BURST,
    ) {
        private var consecutiveJankFrames: Int = 0
        private var consecutiveSmoothFrames: Int = 0

        var isHighLoadActive: Boolean = false
            private set

        /**
         * Records a measured frame duration and returns `true` if [isHighLoadActive] changed state.
         */
        fun recordFrame(frameDurationNanos: Long, targetFrameDurationNanos: Long): Boolean {
            if (frameDurationNanos <= 0L || targetFrameDurationNanos <= 0L) return false

            val jankThreshold = (targetFrameDurationNanos * JANK_THRESHOLD_RATIO).toLong()
            val previousState = isHighLoadActive

            if (frameDurationNanos > jankThreshold) {
                consecutiveJankFrames++
                consecutiveSmoothFrames = 0
                if (!isHighLoadActive && consecutiveJankFrames >= jankFramesToEnterBurst) {
                    isHighLoadActive = true
                }
            } else {
                consecutiveJankFrames = 0
                if (isHighLoadActive) {
                    consecutiveSmoothFrames++
                    if (consecutiveSmoothFrames >= smoothFramesToExitBurst) {
                        isHighLoadActive = false
                        consecutiveSmoothFrames = 0
                    }
                }
            }
            return isHighLoadActive != previousState
        }

        fun reset() {
            consecutiveJankFrames = 0
            consecutiveSmoothFrames = 0
            isHighLoadActive = false
        }
    }

    companion object {
        const val JS_BRIDGE_NAME = "AndroidGameBoost"

        private const val GAME_MODE_STANDARD_COMPAT = 1
        private const val GAME_MODE_PERFORMANCE_COMPAT = 2
        private const val GAME_MODE_BATTERY_COMPAT = 3
        private const val THERMAL_STATUS_SEVERE_COMPAT = 3

        private const val DEFAULT_REFRESH_RATE_HZ = 60f
        private const val BATTERY_CAP_FPS = 30f
        private const val ONE_SECOND_NANOS = 1_000_000_000L
        private const val DEFAULT_60_FPS_FRAME_NANOS = 16_666_667L
        private const val DEFAULT_UPDATE_INTERVAL_NANOS = 100_000_000L
        private const val MIN_REPORTED_DURATION_NANOS = 1_000_000L
        private const val MAX_REPORTED_MULTIPLIER = 4L

        private const val JANK_THRESHOLD_RATIO = 1.25
        private const val LOADING_WORK_MULTIPLIER = 1.5
        private const val HIGH_LOAD_WORK_MULTIPLIER = 1.6
        private const val JANK_FRAMES_TO_ENTER_BURST = 3
        private const val SMOOTH_FRAMES_TO_EXIT_BURST = 30

        @JvmStatic
        @VisibleForTesting
        fun computeTargetFrameDurationNanos(refreshRateHz: Float, gameMode: Int): Long {
            val safeRefreshRate = max(refreshRateHz, BATTERY_CAP_FPS)
            val targetFps = when (gameMode) {
                GAME_MODE_PERFORMANCE_COMPAT -> safeRefreshRate
                GAME_MODE_BATTERY_COMPAT -> BATTERY_CAP_FPS
                else -> safeRefreshRate.coerceAtMost(DEFAULT_REFRESH_RATE_HZ)
            }
            return (ONE_SECOND_NANOS.toDouble() / targetFps.toDouble()).roundToLong()
        }

        @JvmStatic
        @VisibleForTesting
        fun isThermalStatusSevere(thermalStatus: Int): Boolean {
            return thermalStatus >= THERMAL_STATUS_SEVERE_COMPAT
        }
    }
}
