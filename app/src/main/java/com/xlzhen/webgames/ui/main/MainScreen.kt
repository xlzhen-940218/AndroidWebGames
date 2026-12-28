package com.xlzhen.webgames.ui.main

import android.content.res.Configuration
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.xlzhen.webgames.R
import com.xlzhen.webgames.ui.theme.WebGamesTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

const val HOME_BUTTON_TEST_TAG = "home_button"
const val MODE_BUTTON_TEST_TAG = "mode_button"
const val DEFAULT_MODE_COLLAPSE_DELAY_MS = 3_000L

private val OverlayEdgeMargin = 16.dp
private val CollapsedBallSize = 48.dp
private const val COLLAPSED_IDLE_ALPHA = 0.85f

@Composable
fun MainScreen(
    uiState: MainUiState,
    onHomeClick: () -> Unit,
    onModeClick: () -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    modifier: Modifier = Modifier,
    initialModeExpanded: Boolean = true,
    autoCollapseDelayMs: Long = DEFAULT_MODE_COLLAPSE_DELAY_MS,
    webViewContent: (@Composable BoxScope.() -> Unit)? = null,
) {
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it },
    ) {
        if (webViewContent != null) {
            webViewContent()
        } else if (LocalInspectionMode.current) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        onWebViewCreated(this)
                    }
                },
            )
        }

        if (uiState.showHomeButton) {
            Button(
                onClick = onHomeClick,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = OverlayEdgeMargin, bottom = OverlayEdgeMargin)
                    .testTag(HOME_BUTTON_TEST_TAG),
            ) {
                Text(text = stringResource(R.string.go_home))
            }
        }

        DraggableModeBall(
            modeButtonText = uiState.modeButtonText,
            modeShortLabel = uiState.modeShortLabel,
            containerSize = containerSize,
            onModeClick = onModeClick,
            initialExpanded = initialModeExpanded,
            autoCollapseDelayMs = autoCollapseDelayMs,
        )
    }
}

@Composable
private fun BoxScope.DraggableModeBall(
    modeButtonText: String,
    modeShortLabel: String,
    containerSize: IntSize,
    onModeClick: () -> Unit,
    initialExpanded: Boolean,
    autoCollapseDelayMs: Long,
) {
    val density = LocalDensity.current
    val marginPx = with(density) { OverlayEdgeMargin.toPx() }

    var isExpanded by remember { mutableStateOf(initialExpanded) }
    var isDragging by remember { mutableStateOf(false) }
    var hasCustomPosition by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var controlSize by remember { mutableStateOf(IntSize.Zero) }
    var previousModeText by remember { mutableStateOf(modeButtonText) }

    val latestContainerSize by rememberUpdatedState(containerSize)
    val latestControlSize by rememberUpdatedState(controlSize)

    LaunchedEffect(modeButtonText) {
        if (modeButtonText != previousModeText) {
            previousModeText = modeButtonText
            isExpanded = true
        }
    }

    LaunchedEffect(isExpanded, isDragging, modeButtonText, autoCollapseDelayMs) {
        if (isExpanded && !isDragging && autoCollapseDelayMs > 0L) {
            delay(autoCollapseDelayMs)
            isExpanded = false
        }
    }

    val targetAlpha = if (isExpanded || isDragging) 1f else COLLAPSED_IDLE_ALPHA
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        label = "modeBallAlpha",
    )

    val maxX = (containerSize.width - controlSize.width).coerceAtLeast(0).toFloat()
    val maxY = (containerSize.height - controlSize.height).coerceAtLeast(0).toFloat()
    val clampedX = dragOffset.x.coerceIn(0f, maxX)
    val clampedY = dragOffset.y.coerceIn(0f, maxY)

    val positionModifier = if (hasCustomPosition) {
        Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
    } else {
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = OverlayEdgeMargin, end = OverlayEdgeMargin)
    }

    val sizeModifier = if (isExpanded) {
        Modifier
    } else {
        Modifier.size(CollapsedBallSize)
    }

    Button(
        onClick = onModeClick,
        shape = CircleShape,
        contentPadding = if (isExpanded) {
            ButtonDefaults.ContentPadding
        } else {
            PaddingValues(0.dp)
        },
        modifier = positionModifier
            .onSizeChanged { controlSize = it }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        isDragging = true
                        if (!hasCustomPosition) {
                            val currentMaxX = (latestContainerSize.width - latestControlSize.width)
                                .coerceAtLeast(0)
                                .toFloat()
                            val currentMaxY = (latestContainerSize.height - latestControlSize.height)
                                .coerceAtLeast(0)
                                .toFloat()
                            dragOffset = Offset(
                                x = (currentMaxX - marginPx).coerceAtLeast(0f),
                                y = marginPx.coerceAtMost(currentMaxY),
                            )
                            hasCustomPosition = true
                        }
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val currentMaxX = (latestContainerSize.width - latestControlSize.width)
                            .coerceAtLeast(0)
                            .toFloat()
                        val currentMaxY = (latestContainerSize.height - latestControlSize.height)
                            .coerceAtLeast(0)
                            .toFloat()
                        dragOffset = Offset(
                            x = (dragOffset.x + dragAmount.x).coerceIn(0f, currentMaxX),
                            y = (dragOffset.y + dragAmount.y).coerceIn(0f, currentMaxY),
                        )
                    },
                )
            }
            .graphicsLayer { alpha = animatedAlpha }
            .animateContentSize()
            .then(sizeModifier)
            .semantics { contentDescription = modeButtonText }
            .testTag(MODE_BUTTON_TEST_TAG),
    ) {
        if (isExpanded) {
            Text(
                text = modeButtonText,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                text = modeShortLabel,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun MainScreenExpandedPreview() {
    WebGamesTheme {
        MainScreen(
            uiState = MainUiState(
                modeButtonText = "当前模式：自动",
                modeShortLabel = "自动",
                showHomeButton = false,
            ),
            onHomeClick = {},
            onModeClick = {},
            onWebViewCreated = {},
            initialModeExpanded = true,
            autoCollapseDelayMs = 0L,
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun MainScreenCollapsedInGamePreview() {
    WebGamesTheme {
        MainScreen(
            uiState = MainUiState(
                modeButtonText = "当前模式：离线模式",
                modeShortLabel = "离线",
                showHomeButton = true,
            ),
            onHomeClick = {},
            onModeClick = {},
            onWebViewCreated = {},
            initialModeExpanded = false,
            autoCollapseDelayMs = 0L,
        )
    }
}

@Preview(
    showBackground = true,
    widthDp = 360,
    heightDp = 640,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun MainScreenDarkPreview() {
    WebGamesTheme(darkTheme = true) {
        MainScreen(
            uiState = MainUiState(
                modeButtonText = "当前模式：联网模式",
                modeShortLabel = "在线",
                showHomeButton = true,
            ),
            onHomeClick = {},
            onModeClick = {},
            onWebViewCreated = {},
            initialModeExpanded = false,
            autoCollapseDelayMs = 0L,
        )
    }
}
