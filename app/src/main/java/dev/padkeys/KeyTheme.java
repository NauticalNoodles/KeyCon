package dev.padkeys;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;

/** Keyboard colours for a theme (System / Light / Dark / OLED) and an accent colour. */
final class KeyTheme {

    static final String PREF_THEME = "theme";    // one of THEMES
    static final String PREF_ACCENT = "accent";  // ARGB colour, or ACCENT_MATERIAL_YOU

    static final String SYSTEM = "system", LIGHT = "light", DARK = "dark", OLED = "oled";
    static final String[] THEMES = {SYSTEM, LIGHT, DARK, OLED};
    static final String[] THEME_NAMES = {"System", "Light", "Dark", "OLED"};

    static final int ACCENT_MATERIAL_YOU = 0;
    static final int[] PRESET_ACCENTS = {
            0xFF4C8BF5, // blue
            0xFF00A39A, // teal
            0xFF34A853, // green
            0xFFF9AB00, // amber
            0xFFFA7B17, // orange
            0xFFEA4335, // red
            0xFFE8618C, // pink
            0xFF9C6ADE, // purple
    };
    private static final int FALLBACK_ACCENT = 0xFF4C8BF5;

    boolean dark;
    int bg, bar, key, special, text, hint, divider, glyph;
    int accent, onAccent, accentDim;

    static KeyTheme resolve(Context c) {
        SharedPreferences p = c.getSharedPreferences(PadKeysService.PREFS, Context.MODE_PRIVATE);
        return of(c, p.getString(PREF_THEME, SYSTEM), p.getInt(PREF_ACCENT, ACCENT_MATERIAL_YOU));
    }

    static boolean hasMaterialYou() {
        return Build.VERSION.SDK_INT >= 31;
    }

    static boolean systemIsDark(Context c) {
        int mode = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /** The wallpaper-based accent on Android 12+, otherwise a plain blue. */
    static int materialYouAccent(Context c, boolean dark) {
        if (!hasMaterialYou()) return FALLBACK_ACCENT;
        return c.getColor(dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600);
    }

    static KeyTheme of(Context c, String theme, int accentPref) {
        KeyTheme t = new KeyTheme();
        boolean oled = OLED.equals(theme);
        t.dark = oled || DARK.equals(theme) || (SYSTEM.equals(theme) && systemIsDark(c));
        boolean dynamic = accentPref == ACCENT_MATERIAL_YOU && hasMaterialYou();

        if (oled) {
            t.bg = 0xFF000000;
            t.key = 0xFF1A1A1A;
            t.special = 0xFF101010;
            t.text = 0xFFFFFFFF;
            t.hint = 0xFF8A8A8A;
            t.divider = 0xFF262626;
            t.glyph = 0xFFB0B0B0;
        } else if (t.dark) {
            if (dynamic) {
                t.bg = c.getColor(android.R.color.system_neutral1_900);
                t.key = c.getColor(android.R.color.system_neutral1_800);
                t.special = c.getColor(android.R.color.system_accent2_800);
            } else {
                t.bg = 0xFF202124;
                t.key = 0xFF3C4043;
                t.special = 0xFF2D2F33;
            }
            t.text = 0xFFE8EAED;
            t.hint = 0xFF9AA0A6;
            t.divider = blend(t.key, t.bg, 0.5f);
            t.glyph = 0xFFBDC1C6;
        } else {
            if (dynamic) {
                t.bg = c.getColor(android.R.color.system_neutral1_100);
                t.key = c.getColor(android.R.color.system_neutral1_10);
                t.special = c.getColor(android.R.color.system_accent2_100);
            } else {
                t.bg = 0xFFE8EAED;
                t.key = 0xFFFFFFFF;
                t.special = 0xFFD3D6DB;
            }
            t.text = 0xFF202124;
            t.hint = 0xFF5F6368;
            t.divider = blend(t.special, t.bg, 0.3f);
            t.glyph = 0xFF5F6368;
        }
        t.bar = t.bg;
        t.accent = accentPref == ACCENT_MATERIAL_YOU ? materialYouAccent(c, t.dark) : accentPref;
        t.onAccent = isLight(t.accent) ? 0xFF1F1F1F : 0xFFFFFFFF;
        t.accentDim = blend(t.accent, t.bg, 0.45f);
        return t;
    }

    static boolean isLight(int color) {
        double l = 0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color);
        return l > 160;
    }

    /** Mix {@code a} into {@code b}: amount 1 = all a. */
    static int blend(int a, int b, float amount) {
        float r = 1 - amount;
        return Color.rgb(
                (int) (Color.red(a) * amount + Color.red(b) * r),
                (int) (Color.green(a) * amount + Color.green(b) * r),
                (int) (Color.blue(a) * amount + Color.blue(b) * r));
    }
}
