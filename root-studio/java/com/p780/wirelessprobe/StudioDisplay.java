package com.p780.wirelessprobe;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.WindowInsetsController;

final class StudioDisplay {
    private StudioDisplay() {}

    private static SharedPreferences file(Context c) {
        return c.getSharedPreferences("studio_display", Context.MODE_PRIVATE);
    }

    static DisplayPreferences read(Context c) {
        return DisplayPreferences.read(file(c).getAll());
    }

    static boolean editable(Context c) {
        return DisplayPreferences.supported(file(c).getAll());
    }

    static boolean save(Context c, DisplayPreferences expected, DisplayPreferences prefs) {
        SharedPreferences store = file(c);
        if (!expected.canReplace(store.getAll())) return false;
        store.edit().putInt("schema", 1).putString("theme", prefs.theme.name())
                .putInt("textSp", prefs.textSp).putBoolean("followOutput", prefs.followOutput).apply();
        return true;
    }

    static StudioPalette palette(Context c, DisplayPreferences prefs) {
        int mode = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return new StudioPalette(prefs.theme, mode == Configuration.UI_MODE_NIGHT_YES);
    }

    static StudioPalette apply(Activity activity, DisplayPreferences prefs) {
        StudioPalette palette = palette(activity, prefs);
        activity.setTheme(palette.light ? android.R.style.Theme_Material_Light_NoActionBar
                : android.R.style.Theme_Material_NoActionBar);
        final android.view.Window window = activity.getWindow();
        window.setStatusBarColor(palette.background);
        window.setNavigationBarColor(palette.background);
        // On Android 11 getInsetsController() dereferences DecorView and throws
        // before setContentView(). Apply light system-bar icons after the view
        // hierarchy (and DecorView) has been installed.
        final boolean light = palette.light;
        window.getDecorView().post(() -> {
            try {
                WindowInsetsController controller = window.getInsetsController();
                int flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                if (controller != null) controller.setSystemBarsAppearance(light ? flags : 0, flags);
            } catch (Throwable ignored) {}
        });
        return palette;
    }
}
