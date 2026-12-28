package com.xlzhen.webgames.ui.main

import androidx.compose.runtime.Immutable

@Immutable
data class MainUiState(
    val modeButtonText: String,
    val modeShortLabel: String,
    val showHomeButton: Boolean = false,
)
