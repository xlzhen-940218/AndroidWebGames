package com.xlzhen.webgames

import androidx.annotation.VisibleForTesting
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local feature flag holder gating Jetpack Compose migrations alongside legacy XML Views.
 */
object ComposeMigrationFlags {
    private const val DEFAULT_USE_COMPOSE_MAIN_ACTIVITY = true

    private val useComposeMainActivity = AtomicBoolean(DEFAULT_USE_COMPOSE_MAIN_ACTIVITY)

    @JvmStatic
    fun isUseComposeMainActivityEnabled(): Boolean = useComposeMainActivity.get()

    @JvmStatic
    @VisibleForTesting
    fun setUseComposeMainActivityEnabled(enabled: Boolean) {
        useComposeMainActivity.set(enabled)
    }

    @JvmStatic
    @VisibleForTesting
    fun reset() {
        useComposeMainActivity.set(DEFAULT_USE_COMPOSE_MAIN_ACTIVITY)
    }
}
