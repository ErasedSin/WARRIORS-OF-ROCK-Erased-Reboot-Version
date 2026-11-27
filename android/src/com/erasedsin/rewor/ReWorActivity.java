package com.erasedsin.rewor;

import java.io.File;

import android.os.Build;
import android.os.Bundle;
import android.system.Os;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

import org.libsdl.app.SDLActivity;

/**
 * Runs Guitar Hero: Warriors of Rock (recompiled) through SDL3's activity.
 * The libraries load in dependency order; SDL calls SDL_main in libmain.so.
 * Everything the game reads and writes (assets, userdata, logs, mods, dlc,
 * re_wor.toml) is in ErasedReboot in the shared storage; LauncherActivity
 * gets the access to it first.
 */
public class ReWorActivity extends SDLActivity {

    private GuitarTouchView touchGuitar;

    @Override
    protected String[] getLibraries() {
        return new String[] {
            "c++_shared",
            "SDL3",
            "rexruntime",
            "main"
        };
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        File root = LauncherActivity.gameRoot();
        try {
            // Read by SDL_main and rex::filesystem::GetExecutableFolder().
            Os.setenv("REX_ANDROID_DATA_DIR", root.getPath(), true);
            // Landscape only, either way up (SDL would otherwise allow portrait).
            Os.setenv("SDL_ORIENTATIONS", "LandscapeLeft LandscapeRight", true);
        } catch (Exception e) {
            // Falls back to Android/data/<package>/files.
        }
        // Full screen layout before SDL makes its surface, so hiding the bars
        // afterwards doesn't resize (and recreate) it.
        layOutUnderSystemBars();
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (!mBrokenLibraries) {
            touchGuitar = new GuitarTouchView(this);
            addContentView(touchGuitar, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        hideSystemBars();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
        } else if (touchGuitar != null) {
            touchGuitar.reset();
        }
    }

    @Override
    protected void onPause() {
        if (touchGuitar != null) {
            touchGuitar.reset();
        }
        super.onPause();
    }

    /**
     * Draws under the status bar, the navigation bar and the camera cutout and
     * hides the bars (a swipe from the edge shows them for a moment). Without
     * it the game's surface keeps the full screen size but starts below and to
     * the right of the bars, so the picture comes out shifted and cut.
     */
    private void layOutUnderSystemBars() {
        Window window = getWindow();
        WindowManager.LayoutParams attrs = window.getAttributes();
        attrs.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        window.setAttributes(attrs);
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        layOutUnderSystemBars();
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }
}
