package com.xlzhen.webgames

import android.content.Context
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xlzhen.webgames.ui.main.HOME_BUTTON_TEST_TAG
import com.xlzhen.webgames.ui.main.MODE_BUTTON_TEST_TAG
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class MainActivityFunctionalTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    @Before
    fun setUp() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false)
        clearPrefs()
    }

    @After
    fun tearDown() {
        ComposeMigrationFlags.reset()
        clearPrefs()
    }

    @Test
    fun initialLaunch_rendersCorrectHierarchyAndModeLabel() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                val root = activity.window.decorView
                assertNull("ComposeView must not be attached when flag is OFF", findComposeView(root))
                val homeButton = activity.findViewById<Button>(R.id.homeButton)
                val modeButton = activity.findViewById<Button>(R.id.modeButton)
                assertNotNull(homeButton)
                assertNotNull(modeButton)
                assertEquals(View.GONE, homeButton.visibility)
                assertEquals(View.VISIBLE, modeButton.visibility)
                assertEquals("当前模式：自动", modeButton.text.toString())
            }
        }
    }

    @Test
    fun initialLaunch_rendersCorrectHierarchyAndModeLabel_compose() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ShadowLooper.idleMainLooper()
            composeTestRule.waitForIdle()
            scenario.onActivity { activity ->
                val root = activity.window.decorView
                val composeView = findComposeView(root)
                assertNotNull("ComposeView must be attached when flag is ON", composeView)
                assertEquals(View.VISIBLE, composeView?.visibility)
                assertNull("Legacy homeButton must not exist", activity.findViewById<View>(R.id.homeButton))
                assertNull("Legacy modeButton must not exist", activity.findViewById<View>(R.id.modeButton))
                assertNotNull("WebView must be hosted inside AndroidView", findWebView(root))
            }
            composeTestRule.onNodeWithTag(HOME_BUTTON_TEST_TAG).assertDoesNotExist()
            composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG)
                .assertIsDisplayed()
                .assertTextEquals("当前模式：自动")
        }
    }

    @Test
    fun onPageFinished_togglesHomeButtonVisibilityAndReloadsOnClick() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                val webView = checkNotNull(findWebView(activity.window.decorView))
                val client = checkNotNull(Shadows.shadowOf(webView).webViewClient)
                client.onPageFinished(webView, "https://game.xionglele.cn/games/pintu.html")
            }
            ShadowLooper.idleMainLooper()

            scenario.onActivity { activity ->
                val homeButton = activity.findViewById<Button>(R.id.homeButton)
                val webView = checkNotNull(findWebView(activity.window.decorView))
                assertEquals(View.VISIBLE, homeButton.visibility)
                homeButton.performClick()
                assertNotNull(Shadows.shadowOf(webView).lastLoadedUrl)

                val client = checkNotNull(Shadows.shadowOf(webView).webViewClient)
                client.onPageFinished(webView, "file:///android_asset/webgames/index.html")
                assertEquals(View.GONE, homeButton.visibility)
            }
        }
    }

    @Test
    fun onPageFinished_togglesHomeButtonVisibilityAndReloadsOnClick_compose() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ShadowLooper.idleMainLooper()
            composeTestRule.waitForIdle()
            scenario.onActivity { activity ->
                val webView = checkNotNull(findWebView(activity.window.decorView))
                val client = checkNotNull(Shadows.shadowOf(webView).webViewClient)
                client.onPageFinished(webView, "https://game.xionglele.cn/games/pintu.html")
            }
            ShadowLooper.idleMainLooper()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag(HOME_BUTTON_TEST_TAG)
                .assertIsDisplayed()
                .performClick()
            composeTestRule.waitForIdle()

            scenario.onActivity { activity ->
                val webView = checkNotNull(findWebView(activity.window.decorView))
                assertNotNull(Shadows.shadowOf(webView).lastLoadedUrl)
                val client = checkNotNull(Shadows.shadowOf(webView).webViewClient)
                client.onPageFinished(webView, "file:///android_asset/webgames/index.html")
            }
            ShadowLooper.idleMainLooper()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag(HOME_BUTTON_TEST_TAG).assertDoesNotExist()
        }
    }

    @Test
    fun clickingModeButton_opensModeDialogAndPersistsOfflineMode() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<Button>(R.id.modeButton).performClick()
            }
            ShadowLooper.idleMainLooper()

            val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
            assertNotNull("Mode selection dialog should be shown", dialog)
            val listView = checkNotNull(dialog?.listView)
            listView.performItemClick(listView.getChildAt(1), 1, listView.adapter.getItemId(1))
            ShadowLooper.idleMainLooper()

            scenario.onActivity { activity ->
                val modeButton = activity.findViewById<Button>(R.id.modeButton)
                assertEquals("当前模式：离线模式", modeButton.text.toString())
                val webView = checkNotNull(findWebView(activity.window.decorView))
                assertEquals(
                    "file:///android_asset/webgames/index.html",
                    Shadows.shadowOf(webView).lastLoadedUrl,
                )
            }
            val savedMode = ApplicationProvider.getApplicationContext<Context>()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(PREF_MODE, -1)
            assertEquals(MODE_OFFLINE, savedMode)
        }
    }

    @Test
    fun clickingModeButton_opensModeDialogAndPersistsOfflineMode_compose() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ShadowLooper.idleMainLooper()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG)
                .assertIsDisplayed()
                .performClick()
            ShadowLooper.idleMainLooper()

            val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
            assertNotNull("Mode selection dialog should be shown in Compose mode", dialog)
            val listView = checkNotNull(dialog?.listView)
            listView.performItemClick(listView.getChildAt(1), 1, listView.adapter.getItemId(1))
            ShadowLooper.idleMainLooper()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag(MODE_BUTTON_TEST_TAG)
                .assertIsDisplayed()
                .assertTextEquals("当前模式：离线模式")

            scenario.onActivity { activity ->
                val webView = checkNotNull(findWebView(activity.window.decorView))
                assertEquals(
                    "file:///android_asset/webgames/index.html",
                    Shadows.shadowOf(webView).lastLoadedUrl,
                )
            }
            val savedMode = ApplicationProvider.getApplicationContext<Context>()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(PREF_MODE, -1)
            assertEquals(MODE_OFFLINE, savedMode)
        }
    }

    @Test
    fun shouldOverrideUrlLoading_launchesWebActivityForGameUrl() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false)
        assertGameUrlLaunchesWebActivity()
    }

    @Test
    fun shouldOverrideUrlLoading_launchesWebActivityForGameUrl_compose() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(true)
        assertGameUrlLaunchesWebActivity()
    }

    @Test
    fun onBackPressed_finishesWhenWebViewCannotGoBack() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false)
        assertBackFinishesActivity()
    }

    @Test
    fun onBackPressed_finishesWhenWebViewCannotGoBack_compose() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(true)
        assertBackFinishesActivity()
    }

    private fun assertGameUrlLaunchesWebActivity() {
        val targetGameUrl = "https://game.xionglele.cn/games/wuziqi.html"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                val webView = checkNotNull(findWebView(activity.window.decorView))
                val client = checkNotNull(Shadows.shadowOf(webView).webViewClient)
                val handled = client.shouldOverrideUrlLoading(webView, fakeRequest(targetGameUrl))
                assertTrue("Game URL should be intercepted to launch WebActivity", handled)
                val nextIntent = Shadows.shadowOf(activity).nextStartedActivity
                assertNotNull(nextIntent)
                assertEquals(WebActivity::class.java.name, nextIntent.component?.className)
                assertEquals(targetGameUrl, nextIntent.getStringExtra("url"))
            }
        }
    }

    private fun assertBackFinishesActivity() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
                assertTrue("Activity should finish when WebView cannot go back", activity.isFinishing)
            }
        }
    }

    private fun fakeRequest(url: String): WebResourceRequest = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url)
        override fun isForMainFrame(): Boolean = true
        override fun isRedirect(): Boolean = false
        override fun hasGesture(): Boolean = true
        override fun getMethod(): String = "GET"
        override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
    }

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findWebView(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun findComposeView(view: View): ComposeView? {
        if (view is ComposeView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findComposeView(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun clearPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    companion object {
        private const val PREFS_NAME = "WebGamesPrefs"
        private const val PREF_MODE = "mode"
        private const val MODE_OFFLINE = 1
    }
}
