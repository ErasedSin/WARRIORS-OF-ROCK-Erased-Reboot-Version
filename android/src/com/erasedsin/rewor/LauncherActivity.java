package com.erasedsin.rewor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.TextView;

/**
 * Entry point: the game's folder is ErasedReboot in the shared storage, which
 * the player fills from a PC over USB. Reading it needs "All files access";
 * this asks for it, then starts the game.
 */
public class LauncherActivity extends Activity {

    private boolean askedForAccess = false;

    static File gameRoot() {
        return new File(Environment.getExternalStorageDirectory(), "ErasedReboot");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Environment.isExternalStorageManager()) {
            File root = gameRoot();
            new File(root, "assets").mkdirs();
            new File(root, "dlc").mkdirs();
            new File(root, "mods").mkdirs();
            if (!new File(root, "assets/default.xex").isFile()) {
                showMessage("Copie o jogo para:\n" + new File(root, "assets").getPath()
                        + "\n(default.xex e a pasta data)\n\n"
                        + "Copy the game to the folder above\n(default.xex and the data folder)");
                return;
            }
            writeDefaultConfig(root);
            startActivity(new Intent(this, ReWorActivity.class));
            finish();
            return;
        }
        if (!askedForAccess) {
            askedForAccess = true;
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            try {
                startActivity(intent);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
            return;
        }
        showMessage("Permita \"Acesso a todos os arquivos\" para ler o jogo em ErasedReboot.\n\n"
                + "Allow \"All files access\" so the game can be read from ErasedReboot.");
        askedForAccess = false;
    }

    /**
     * The first time, re_wor.toml gets the keyboard guitar that GuitarTouchView
     * presses (the same keys as the PC launcher's "letters" layout) and the
     * settings the PC launcher also writes. An existing file is left alone.
     */
    private static void writeDefaultConfig(File root) {
        File config = new File(root, "re_wor.toml");
        if (config.exists()) {
            return;
        }
        String text = String.join("\n",
                "log_level = \"error\"",
                "fullscreen = true",
                "audio_maxqframes = 64",
                "vsync = true",
                "present_vsync = false",
                "mnk_mode = true",
                "keyboard_as_guitar = true",
                "keybind_a = \"A\"",
                "keybind_b = \"S\"",
                "keybind_y = \"J\"",
                "keybind_x = \"K\"",
                "keybind_left_shoulder = \"L\"",
                "keybind_dpad_up = \"Up\"",
                "keybind_dpad_down = \"Down\"",
                "keybind_dpad_left = \"Left\"",
                "keybind_dpad_right = \"Right\"",
                "keybind_back = \"Space\"",
                "keybind_rstick_right = \"Semicolon\"",
                "keybind_start = \"Return\"",
                "keybind_lstick_up = \"\"",
                "keybind_lstick_down = \"\"",
                "keybind_lstick_left = \"\"",
                "keybind_lstick_right = \"\"",
                "keybind_menu_back = \"Escape\"",
                "");
        try (FileOutputStream out = new FileOutputStream(config)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // The game starts with the SDK's defaults.
        }
    }

    private void showMessage(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Color.WHITE);
        view.setBackgroundColor(Color.BLACK);
        view.setTextSize(18);
        view.setGravity(Gravity.CENTER);
        view.setPadding(48, 48, 48, 48);
        setContentView(view);
    }
}
