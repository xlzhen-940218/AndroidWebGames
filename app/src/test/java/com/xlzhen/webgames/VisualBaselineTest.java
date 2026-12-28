package com.xlzhen.webgames;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;

import androidx.compose.ui.platform.ComposeView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

@RunWith(AndroidJUnit4.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {35}, qualifiers = "w360dp-h800dp-xxhdpi")
public class VisualBaselineTest {

    private static final String PREFS_NAME = "WebGamesPrefs";
    private static final String PREF_MODE = "mode";
    private static final int MODE_OFFLINE = 1;

    @BeforeClass
    public static void setUpClass() {
        ShadowLog.stream = System.out;
        clearDirectory(new File("build/outputs/screenshots/VisualBaselineTest"));
        clearDirectory(new File("build/outputs/screenshots/VisualBaselineTest_compose"));
    }

    @Before
    public void setUp() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false);
    }

    @After
    public void tearDown() {
        ComposeMigrationFlags.reset();
        Context context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void mainActivity_defaultState() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            ShadowLooper.idleMainLooper();
            scenario.onActivity(activity -> {
                WebView webView = findWebView(activity.getWindow().getDecorView());
                Button homeButton = activity.findViewById(R.id.homeButton);
                Button modeButton = activity.findViewById(R.id.modeButton);

                assertNotNull("WebView should exist", webView);
                assertEquals(View.VISIBLE, webView.getVisibility());
                assertNotNull("homeButton should exist", homeButton);
                assertEquals(View.GONE, homeButton.getVisibility());
                assertNotNull("modeButton should exist", modeButton);
                assertEquals(View.VISIBLE, modeButton.getVisibility());
                assertTrue(modeButton.isEnabled());
                assertEquals("当前模式：自动", modeButton.getText().toString());

                captureRoot(activity, "VisualBaselineTest", "mainActivity_defaultState_01_initial");
            });
        }
    }

    @Test
    public void mainActivity_defaultState_compose() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(true);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            ShadowLooper.idleMainLooper();
            scenario.onActivity(activity -> {
                ComposeView composeView = findComposeView(activity.getWindow().getDecorView());
                WebView webView = findWebView(activity.getWindow().getDecorView());

                assertNotNull("ComposeView should be attached", composeView);
                assertEquals(View.VISIBLE, composeView.getVisibility());
                assertNull("Legacy homeButton should not be inflated in Compose mode",
                        activity.findViewById(R.id.homeButton));
                assertNull("Legacy modeButton should not be inflated in Compose mode",
                        activity.findViewById(R.id.modeButton));
                assertNotNull("AndroidView WebView should exist", webView);

                captureRoot(activity, "VisualBaselineTest_compose", "mainActivity_defaultState_01_initial");
            });
        }
    }

    @Test
    public void mainActivity_homeButtonVisible() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            ShadowLooper.idleMainLooper();
            scenario.onActivity(activity -> {
                WebView webView = findWebView(activity.getWindow().getDecorView());
                assertNotNull("WebView should exist", webView);
                WebViewClient client = Shadows.shadowOf(webView).getWebViewClient();
                assertNotNull("WebViewClient should be attached", client);
                client.onPageFinished(webView, "https://game.xionglele.cn/games/pintu.html");
            });

            ShadowLooper.idleMainLooper();

            scenario.onActivity(activity -> {
                Button homeButton = activity.findViewById(R.id.homeButton);
                Button modeButton = activity.findViewById(R.id.modeButton);

                assertNotNull(homeButton);
                assertEquals(View.VISIBLE, homeButton.getVisibility());
                assertTrue(homeButton.isEnabled());
                assertEquals(activity.getString(R.string.go_home), homeButton.getText().toString());

                assertNotNull(modeButton);
                assertEquals(View.VISIBLE, modeButton.getVisibility());
                assertEquals("当前模式：自动", modeButton.getText().toString());

                captureRoot(activity, "VisualBaselineTest", "mainActivity_homeButtonVisible_01_inGame");
            });
        }
    }

    @Test
    public void mainActivity_homeButtonVisible_compose() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(true);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            ShadowLooper.idleMainLooper();
            scenario.onActivity(activity -> {
                ComposeView composeView = findComposeView(activity.getWindow().getDecorView());
                assertNotNull("ComposeView should be attached", composeView);
                WebView webView = findWebView(activity.getWindow().getDecorView());
                assertNotNull("AndroidView WebView should exist", webView);
                WebViewClient client = Shadows.shadowOf(webView).getWebViewClient();
                assertNotNull("WebViewClient should be attached", client);
                client.onPageFinished(webView, "https://game.xionglele.cn/games/pintu.html");
            });

            ShadowLooper.idleMainLooper();

            scenario.onActivity(activity -> {
                ComposeView composeView = findComposeView(activity.getWindow().getDecorView());
                assertNotNull("ComposeView should remain attached", composeView);
                assertEquals(View.VISIBLE, composeView.getVisibility());
                assertNull(activity.findViewById(R.id.homeButton));

                captureRoot(activity, "VisualBaselineTest_compose", "mainActivity_homeButtonVisible_01_inGame");
            });
        }
    }

    @Test
    public void mainActivity_offlineModeState() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(false);
        Context context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(PREF_MODE, MODE_OFFLINE)
                .commit();

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            ShadowLooper.idleMainLooper();
            scenario.onActivity(activity -> {
                Button homeButton = activity.findViewById(R.id.homeButton);
                Button modeButton = activity.findViewById(R.id.modeButton);

                assertNotNull(homeButton);
                assertEquals(View.GONE, homeButton.getVisibility());
                assertNotNull(modeButton);
                assertEquals(View.VISIBLE, modeButton.getVisibility());
                assertEquals("当前模式：离线模式", modeButton.getText().toString());

                captureRoot(activity, "VisualBaselineTest", "mainActivity_offlineModeState_01_offline");
            });
        }
    }

    @Test
    public void mainActivity_offlineModeState_compose() {
        ComposeMigrationFlags.setUseComposeMainActivityEnabled(true);
        Context context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(PREF_MODE, MODE_OFFLINE)
                .commit();

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            ShadowLooper.idleMainLooper();
            scenario.onActivity(activity -> {
                ComposeView composeView = findComposeView(activity.getWindow().getDecorView());
                assertNotNull("ComposeView should be attached", composeView);
                assertEquals(View.VISIBLE, composeView.getVisibility());
                assertNull(activity.findViewById(R.id.modeButton));

                captureRoot(activity, "VisualBaselineTest_compose", "mainActivity_offlineModeState_01_offline");
            });
        }
    }

    private void captureRoot(MainActivity activity, String dirName, String fileName) {
        View root = activity.getWindow().getDecorView().getRootView();
        assertTrue("Root width must be > 0", root.getWidth() > 0);
        assertTrue("Root height must be > 0", root.getHeight() > 0);
        Bitmap bitmap = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);
        root.draw(canvas);
        saveScreenshot(bitmap, dirName, fileName);
    }

    private WebView findWebView(View view) {
        if (view instanceof WebView) {
            return (WebView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                WebView found = findWebView(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private ComposeView findComposeView(View view) {
        if (view instanceof ComposeView) {
            return (ComposeView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ComposeView found = findComposeView(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void saveScreenshot(Bitmap bitmap, String dirName, String fileName) {
        File localDir = new File("build/outputs/screenshots/" + dirName);
        if (!localDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            localDir.mkdirs();
        }
        File file = new File(localDir, fileName + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            System.out.println("SCREENSHOT_DIR: " + localDir.getAbsolutePath());
        } catch (IOException e) {
            throw new RuntimeException("Failed to save screenshot " + fileName, e);
        }
    }

    private static void clearDirectory(File dir) {
        if (dir.exists()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        }
    }
}
