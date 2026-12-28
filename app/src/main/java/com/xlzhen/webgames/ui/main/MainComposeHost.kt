package com.xlzhen.webgames.ui.main

import android.content.Context
import android.webkit.WebView
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.xlzhen.webgames.ui.theme.WebGamesTheme
import java.util.function.Consumer

/**
 * Java-interop bridge hosting [MainScreen] inside a [ComposeView] for [com.xlzhen.webgames.MainActivity].
 */
class MainComposeHost(
    initialModeButtonText: String,
    initialModeShortLabel: String,
) {
    private val uiState = mutableStateOf(
        MainUiState(
            modeButtonText = initialModeButtonText,
            modeShortLabel = initialModeShortLabel,
            showHomeButton = false,
        ),
    )

    fun createComposeView(
        context: Context,
        onHomeClick: Runnable,
        onModeClick: Runnable,
        onWebViewCreated: Consumer<WebView>,
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WebGamesTheme {
                    MainScreen(
                        uiState = uiState.value,
                        onHomeClick = { onHomeClick.run() },
                        onModeClick = { onModeClick.run() },
                        onWebViewCreated = { webView -> onWebViewCreated.accept(webView) },
                    )
                }
            }
        }
    }

    fun updateMode(modeButtonText: String, modeShortLabel: String) {
        uiState.value = uiState.value.copy(
            modeButtonText = modeButtonText,
            modeShortLabel = modeShortLabel,
        )
    }

    fun setShowHomeButton(visible: Boolean) {
        uiState.value = uiState.value.copy(showHomeButton = visible)
    }
}
