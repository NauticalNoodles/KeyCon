package dev.padkeys;

import android.content.SharedPreferences;
import android.view.InputDevice;
import android.view.KeyEvent;

import java.util.Locale;

/** Which controller button does which keyboard action. Each action has exactly one button. */
final class Controls {

    // Buttons, named by their Xbox / Android position.
    static final int NONE = -1, A = 0, B = 1, X = 2, Y = 3, LB = 4, RB = 5, LT = 6, RT = 7,
            LS = 8, RS = 9, START = 10, SELECT = 11;
    static final int BUTTON_COUNT = 12;

    // Actions.
    static final int TYPE = 0, CLOSE = 1, DELETE = 2, SPACE = 3, CURSOR_LEFT = 4, CURSOR_RIGHT = 5,
            SHIFT = 6, ENTER = 7, SYMBOLS = 8, PICK_WORD = 9;
    static final int ACTION_COUNT = 10;

    static final String[] ACTION_NAMES = {
            "Type key", "Close keyboard", "Backspace", "Space", "Cursor left", "Cursor right",
            "Shift / caps lock", "Enter", "Letters ↔ symbols", "Pick middle word",
    };
    private static final String[] ACTION_SHORT = {
            "type", "close", "delete", "space", "◀", "▶", "shift", "enter", "?123", "word",
    };

    /** Defaults follow the PS5 / Steam keyboards. Start and Select are left free. */
    static final int[] DEFAULTS = {A, B, X, Y, LB, RB, LT, RT, LS, RS};

    // Glyph styles.
    static final int PAD_XBOX = 0, PAD_PLAYSTATION = 1, PAD_NINTENDO = 2;

    private static final String KEY = "map_";

    static int[] load(SharedPreferences p) {
        int[] m = DEFAULTS.clone();
        boolean[] used = new boolean[BUTTON_COUNT];
        for (int a = 0; a < ACTION_COUNT; a++) {
            int b = p.getInt(KEY + a, DEFAULTS[a]);
            if (b < 0 || b >= BUTTON_COUNT || used[b]) return DEFAULTS.clone(); // corrupt: start over
            used[b] = true;
            m[a] = b;
        }
        return m;
    }

    /** Give {@code action} to {@code button}; whatever action had that button gets this action's old one. */
    static void assign(SharedPreferences p, int action, int button) {
        int[] m = load(p);
        int old = m[action];
        for (int a = 0; a < ACTION_COUNT; a++) {
            if (a != action && m[a] == button) m[a] = old;
        }
        m[action] = button;
        SharedPreferences.Editor e = p.edit();
        for (int a = 0; a < ACTION_COUNT; a++) e.putInt(KEY + a, m[a]);
        e.apply();
    }

    static void reset(SharedPreferences p) {
        SharedPreferences.Editor e = p.edit();
        for (int a = 0; a < ACTION_COUNT; a++) e.remove(KEY + a);
        e.apply();
    }

    static int actionFor(int[] map, int button) {
        for (int a = 0; a < ACTION_COUNT; a++) if (map[a] == button) return a;
        return NONE;
    }

    static int buttonForKeyCode(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A: return A;
            case KeyEvent.KEYCODE_BUTTON_B: return B;
            case KeyEvent.KEYCODE_BUTTON_X: return X;
            case KeyEvent.KEYCODE_BUTTON_Y: return Y;
            case KeyEvent.KEYCODE_BUTTON_L1: return LB;
            case KeyEvent.KEYCODE_BUTTON_R1: return RB;
            case KeyEvent.KEYCODE_BUTTON_L2: return LT;
            case KeyEvent.KEYCODE_BUTTON_R2: return RT;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return LS;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return RS;
            case KeyEvent.KEYCODE_BUTTON_START: return START;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return SELECT;
            default: return NONE;
        }
    }

    /** What the button is called on this kind of controller. */
    static String label(int button, int style) {
        switch (style) {
            case PAD_PLAYSTATION: {
                String[] n = {"✕", "○", "□", "△", "L1", "R1", "L2", "R2", "L3", "R3", "Options", "Create"};
                return n[button];
            }
            case PAD_NINTENDO: {
                // Android reports buttons by position; Nintendo prints the face letters the other way round.
                String[] n = {"B", "A", "Y", "X", "L", "R", "ZL", "ZR", "LS", "RS", "+", "−"};
                return n[button];
            }
            default: {
                String[] n = {"A", "B", "X", "Y", "LB", "RB", "LT", "RT", "LS", "RS", "Menu", "View"};
                return n[button];
            }
        }
    }

    static String hintText(int[] map, int style) {
        StringBuilder sb = new StringBuilder();
        for (int a = 0; a < ACTION_COUNT; a++) {
            if (sb.length() > 0) sb.append("   ");
            sb.append(label(map[a], style)).append(' ').append(ACTION_SHORT[a]);
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- controller type

    private static final int VENDOR_SONY = 0x054C, VENDOR_NINTENDO = 0x057E;

    static boolean isRealGamepad(InputDevice d) {
        return d != null && !d.isVirtual()
                && (d.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
    }

    static int styleFor(InputDevice d) {
        String name = d.getName() == null ? "" : d.getName().toLowerCase(Locale.ROOT);
        if (name.contains("xbox")) return PAD_XBOX;
        if (d.getVendorId() == VENDOR_SONY || name.contains("dualsense") || name.contains("dualshock")
                || name.contains("playstation") || name.equals("wireless controller")) {
            return PAD_PLAYSTATION;
        }
        if (d.getVendorId() == VENDOR_NINTENDO || name.contains("nintendo") || name.contains("pro controller")
                || name.contains("joy-con")) {
            return PAD_NINTENDO;
        }
        return PAD_XBOX; // most common labels (Steam Deck, Retroid, 8BitDo X-input...)
    }

    /** Style of the first connected controller, or Xbox if none. */
    static int connectedStyle() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (isRealGamepad(d)) return styleFor(d);
        }
        return PAD_XBOX;
    }
}
