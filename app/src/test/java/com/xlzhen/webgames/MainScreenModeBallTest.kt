package com.xlzhen.webgames

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xlzhen.webgames.ui.main.MODE_BUTTON_TEST_TAG
import com.xlzhen.webgames.ui.main.MainScreen
import com.xlzhen.webgames.ui.main.MainUiState
import com.xlzhen.webgames.ui.theme.WebGamesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class MainScreenModeBallTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun modeBall_autoCollapsesToCompactSphereAfterDelay() {
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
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
                    autoCollapseDelayMs = 3_000L,
                    webViewContent = { Box(Modifier.fillMaxSize()) },
                )
            }
        }
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()

        val expandedNode = composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG)
        expandedNode.assertIsDisplayed()
        expandedNode.assertTextEquals("当前模式：自动")
        val expandedBounds = expandedNode.getUnclippedBoundsInRoot()
        val expandedWidth = expandedBounds.right - expandedBounds.left

        // Advance past the 3000ms auto-collapse timeout and animation duration
        composeTestRule.mainClock.advanceTimeBy(3_800L)
        composeTestRule.waitForIdle()

        val collapsedNode = composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG)
        collapsedNode.assertIsDisplayed()
        collapsedNode.assertTextEquals("自动")
        val collapsedBounds = collapsedNode.getUnclippedBoundsInRoot()
        val collapsedWidth = collapsedBounds.right - collapsedBounds.left
        val collapsedHeight = collapsedBounds.bottom - collapsedBounds.top

        assertTrue(
            "Collapsed sphere width ($collapsedWidth) should be smaller than expanded capsule ($expandedWidth)",
            collapsedWidth < expandedWidth,
        )
        assertEquals(48f, collapsedWidth.value, 1.5f)
        assertEquals(48f, collapsedHeight.value, 1.5f)
    }

    @Test
    fun modeBall_reExpandsWhenModeChangesThenCollapsesAgain() {
        composeTestRule.mainClock.autoAdvance = false
        var uiState by mutableStateOf(
            MainUiState(
                modeButtonText = "当前模式：自动",
                modeShortLabel = "自动",
                showHomeButton = false,
            ),
        )
        composeTestRule.setContent {
            WebGamesTheme {
                MainScreen(
                    uiState = uiState,
                    onHomeClick = {},
                    onModeClick = {},
                    onWebViewCreated = {},
                    initialModeExpanded = false,
                    autoCollapseDelayMs = 3_000L,
                    webViewContent = { Box(Modifier.fillMaxSize()) },
                )
            }
        }
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG).assertTextEquals("自动")

        // Switch mode -> should temporarily expand to show full text
        uiState = uiState.copy(
            modeButtonText = "当前模式：离线模式",
            modeShortLabel = "离线",
        )
        Snapshot.sendApplyNotifications()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(200L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG).assertTextEquals("当前模式：离线模式")

        // After delay -> should auto-collapse to short label "离线"
        composeTestRule.mainClock.advanceTimeBy(3_800L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG).assertTextEquals("离线")
    }

    @Test
    fun modeBall_clickWorksInCollapsedSphereState() {
        var clickCount = 0
        composeTestRule.setContent {
            WebGamesTheme {
                MainScreen(
                    uiState = MainUiState(
                        modeButtonText = "当前模式：联网模式",
                        modeShortLabel = "在线",
                        showHomeButton = true,
                    ),
                    onHomeClick = {},
                    onModeClick = { clickCount++ },
                    onWebViewCreated = {},
                    initialModeExpanded = false,
                    autoCollapseDelayMs = 0L,
                    webViewContent = { Box(Modifier.fillMaxSize()) },
                )
            }
        }

        composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG)
            .assertIsDisplayed()
            .assertTextEquals("在线")
            .performClick()

        assertEquals(1, clickCount)
    }

    @Test
    fun modeBall_dragMovesPositionAndClampsWithinBounds() {
        var clickCount = 0
        composeTestRule.setContent {
            WebGamesTheme {
                Box(modifier = Modifier.size(300.dp, 500.dp)) {
                    MainScreen(
                        uiState = MainUiState(
                            modeButtonText = "当前模式：自动",
                            modeShortLabel = "自动",
                            showHomeButton = false,
                        ),
                        onHomeClick = {},
                        onModeClick = { clickCount++ },
                        onWebViewCreated = {},
                        initialModeExpanded = false,
                        autoCollapseDelayMs = 0L,
                        webViewContent = { Box(Modifier.fillMaxSize()) },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val initialBounds = composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG).getUnclippedBoundsInRoot()

        // Drag left and down across the screen
        composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG).performTouchInput {
            swipe(
                start = center,
                end = center + Offset(x = -300f, y = 450f),
                durationMillis = 200L,
            )
        }
        composeTestRule.waitForIdle()

        val movedBounds = composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG).getUnclippedBoundsInRoot()
        assertTrue(
            "Floating ball should move left after drag (initial=${initialBounds.left}, moved=${movedBounds.left})",
            movedBounds.left < initialBounds.left - 20.dp,
        )
        assertTrue(
            "Floating ball should move down after drag (initial=${initialBounds.top}, moved=${movedBounds.top})",
            movedBounds.top > initialBounds.top + 20.dp,
        )
        assertEquals("Dragging should not accidentally trigger mode click", 0, clickCount)

        // Drag aggressively off the top-left corner and verify clamping keeps it inside [0, 300] x [0, 500]
        composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG).performTouchInput {
            swipe(
                start = center,
                end = center + Offset(x = -2000f, y = -2000f),
                durationMillis = 200L,
            )
        }
        composeTestRule.waitForIdle()

        val clampedBounds = composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG).getUnclippedBoundsInRoot()
        assertTrue("Left bound must stay >= 0dp (was ${clampedBounds.left})", clampedBounds.left >= 0.dp)
        assertTrue("Top bound must stay >= 0dp (was ${clampedBounds.top})", clampedBounds.top >= 0.dp)
        assertTrue("Right bound must stay <= 300dp (was ${clampedBounds.right})", clampedBounds.right <= 300.dp)
        assertTrue("Bottom bound must stay <= 500dp (was ${clampedBounds.bottom})", clampedBounds.bottom <= 500.dp)
    }
}
