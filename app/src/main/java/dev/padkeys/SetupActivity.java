package dev.padkeys;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;

/** Settings / setup screen, laid out like Gboard's Material You settings. */
public class SetupActivity extends Activity {

    private SharedPreferences prefs;
    private float dp;

    // App colours (follow the system light/dark mode and the chosen accent).
    private int surface, card, onSurface, onSurfaceVariant, primary, onPrimary, outline;

    private LinearLayout statusCard;
    private EditText testField;
    private final ArrayList<View> themeTiles = new ArrayList<>();
    private final ArrayList<View> swatches = new ArrayList<>();
    private TextView accentCaption;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PadKeysService.PREFS, MODE_PRIVATE);
        dp = getResources().getDisplayMetrics().density;
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // Returning from the keyboard picker doesn't call onResume.
        if (hasFocus) refreshStatus();
    }

    // ---------------------------------------------------------------- colours

    private void resolveColors() {
        boolean dark = KeyTheme.systemIsDark(this);
        boolean dynamic = KeyTheme.hasMaterialYou();
        if (dynamic) {
            surface = getColor(dark ? android.R.color.system_neutral1_900 : android.R.color.system_neutral1_50);
            card = getColor(dark ? android.R.color.system_neutral1_800 : android.R.color.system_neutral1_10);
        } else {
            surface = dark ? 0xFF131314 : 0xFFF1F3F4;
            card = dark ? 0xFF1E1F20 : 0xFFFFFFFF;
        }
        onSurface = dark ? 0xFFE3E3E3 : 0xFF1F1F1F;
        onSurfaceVariant = dark ? 0xFFA8ABAF : 0xFF5F6368;
        outline = dark ? 0xFF444746 : 0xFFDADCE0;
        primary = KeyTheme.of(this, KeyTheme.SYSTEM, accentPref()).accent;
        onPrimary = KeyTheme.isLight(primary) ? 0xFF1F1F1F : 0xFFFFFFFF;

        getWindow().setStatusBarColor(surface);
        getWindow().setNavigationBarColor(surface);
        if (Build.VERSION.SDK_INT >= 23) {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            if (!dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                if (!dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    private int accentPref() {
        return prefs.getInt(KeyTheme.PREF_ACCENT, KeyTheme.ACCENT_MATERIAL_YOU);
    }

    private String themePref() {
        return prefs.getString(KeyTheme.PREF_THEME, KeyTheme.SYSTEM);
    }

    // ---------------------------------------------------------------- layout

    private void build() {
        resolveColors();
        themeTiles.clear();
        swatches.clear();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int side = px(16);
        root.setPadding(side, px(28), side, px(32));

        // Header
        TextView title = text("PadKeys", 32, onSurface, false);
        title.setPadding(px(8), 0, 0, px(2));
        root.addView(title);
        TextView subtitle = text("Controller keyboard", 15, onSurfaceVariant, false);
        subtitle.setPadding(px(8), 0, 0, px(20));
        root.addView(subtitle);

        statusCard = cardView();
        root.addView(statusCard, cardParams());

        // Theme
        root.addView(sectionLabel("Theme"));
        LinearLayout themeCard = cardView();
        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < KeyTheme.THEMES.length; i++) {
            themeRow.addView(themeTile(KeyTheme.THEMES[i], KeyTheme.THEME_NAMES[i]),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        themeCard.addView(themeRow);
        View roundedRow = switchRow("Rounded keys", "Round the corners of keys and the highlight.",
                PadKeysService.PREF_ROUNDED, false, this::refreshPickers);
        roundedRow.setPadding(px(4), px(14), 0, 0);
        themeCard.addView(roundedRow);
        root.addView(themeCard, cardParams());

        // Accent colour
        root.addView(sectionLabel("Accent colour"));
        LinearLayout accentCard = cardView();
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout swatchRow = new LinearLayout(this);
        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
        if (KeyTheme.hasMaterialYou()) swatchRow.addView(swatch(KeyTheme.ACCENT_MATERIAL_YOU));
        for (int c : KeyTheme.PRESET_ACCENTS) swatchRow.addView(swatch(c));
        scroller.addView(swatchRow);
        accentCard.addView(scroller);
        accentCaption = text("", 13, onSurfaceVariant, false);
        accentCaption.setPadding(px(4), px(10), 0, 0);
        accentCard.addView(accentCaption);
        root.addView(accentCard, cardParams());

        // Typing
        root.addView(sectionLabel("Typing"));
        LinearLayout typingCard = cardView();
        typingCard.setPadding(px(18), px(4), px(14), px(4));
        typingCard.addView(sizeRow());
        typingCard.addView(divider());
        typingCard.addView(switchRow("Aligned keys in portrait",
                "Every row on one grid, so up and down move straight between keys.",
                PadKeysService.PREF_ALIGNED_PORTRAIT, false, null));
        typingCard.addView(divider());
        typingCard.addView(switchRow("Aligned keys in landscape",
                "Same grid for the wide landscape keyboard.",
                PadKeysService.PREF_ALIGNED_LANDSCAPE, true, null));
        typingCard.addView(divider());
        typingCard.addView(switchRow("Predictive text",
                "Word suggestions above the keyboard. Learns words you use.",
                PadKeysService.PREF_PREDICT, true, null));
        typingCard.addView(divider());
        typingCard.addView(switchRow("Controller hints",
                "Show a row of button hints above the keys.",
                PadKeysService.PREF_HINTS, false, null));
        root.addView(typingCard, cardParams());

        // Controls
        root.addView(sectionLabel("Controls"));
        controlsCard = cardView();
        fillControlsCard();
        root.addView(controlsCard, cardParams());

        // Try it
        root.addView(sectionLabel("Try it"));
        LinearLayout tryCard = cardView();
        testField = new EditText(this);
        testField.setHint("Type here with your controller");
        testField.setTextColor(onSurface);
        testField.setHintTextColor(onSurfaceVariant);
        testField.setBackground(rounded(surface, px(16), 0, 0));
        testField.setPadding(px(16), px(14), px(16), px(14));
        tryCard.addView(testField);
        root.addView(tryCard, cardParams());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(surface);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);

        refreshStatus();
        refreshPickers();
    }

    // ---------------------------------------------------------------- status card

    private boolean isEnabled() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
            if (info.getPackageName().equals(getPackageName())) return true;
        }
        return false;
    }

    private boolean isCurrent() {
        String id = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return id != null && id.startsWith(getPackageName() + "/");
    }

    private void refreshStatus() {
        if (statusCard == null) return;
        statusCard.removeAllViews();
        boolean enabled = isEnabled();
        boolean current = enabled && isCurrent();

        String head, body, action;
        View.OnClickListener click;
        if (!enabled) {
            head = "Turn on PadKeys";
            body = "Allow PadKeys in your keyboard list to start using it.";
            action = "Open keyboard settings";
            click = v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
        } else if (!current) {
            head = "Switch to PadKeys";
            body = "PadKeys is on but another keyboard is selected.";
            action = "Choose keyboard";
            click = v -> imm().showInputMethodPicker();
        } else {
            head = "PadKeys is your keyboard";
            body = "Everything's set. Open any text box and use your controller.";
            action = "Change keyboard";
            click = v -> imm().showInputMethodPicker();
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(new StatusBadge(this, current), new LinearLayout.LayoutParams(px(40), px(40)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(px(14), 0, 0, 0);
        texts.addView(text(head, 17, onSurface, true));
        TextView b = text(body, 14, onSurfaceVariant, false);
        b.setPadding(0, px(2), 0, 0);
        texts.addView(b);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusCard.addView(row);

        TextView button = text(action, 15, current ? primary : onPrimary, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(px(20), px(10), px(20), px(10));
        button.setBackground(ripple(current ? Color.TRANSPARENT : primary, px(20), current ? outline : 0));
        button.setOnClickListener(click);
        button.setClickable(true);
        button.setFocusable(true);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.END;
        bp.topMargin = px(14);
        statusCard.addView(button, bp);
    }

    private InputMethodManager imm() {
        return (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
    }

    // ---------------------------------------------------------------- theme + accent pickers

    private View themeTile(String theme, String name) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(px(4), 0, px(4), 0);
        tile.setTag(theme);

        FrameLayout frame = new FrameLayout(this);
        frame.setPadding(px(3), px(3), px(3), px(3));
        ThemePreview preview = new ThemePreview(this, theme);
        frame.addView(preview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(72)));
        tile.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView label = text(name, 13, onSurface, false);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, px(6), 0, 0);
        tile.addView(label);

        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setOnClickListener(v -> {
            prefs.edit().putString(KeyTheme.PREF_THEME, theme).apply();
            refreshPickers();
            restartTestInput();
        });
        themeTiles.add(tile);
        return tile;
    }

    private View swatch(int color) {
        Swatch s = new Swatch(this, color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(44), px(44));
        lp.rightMargin = px(10);
        s.setLayoutParams(lp);
        s.setClickable(true);
        s.setFocusable(true);
        s.setOnClickListener(v -> {
            prefs.edit().putInt(KeyTheme.PREF_ACCENT, color).apply();
            // The accent also colours this screen, so rebuild it.
            build();
            restartTestInput();
        });
        swatches.add(s);
        return s;
    }

    private void refreshPickers() {
        String theme = themePref();
        for (View t : themeTiles) {
            boolean sel = theme.equals(t.getTag());
            View frame = ((ViewGroup) t).getChildAt(0);
            frame.setBackground(sel ? rounded(Color.TRANSPARENT, px(14), px(2.5f), primary) : null);
            ((ViewGroup) frame).getChildAt(0).invalidate();
            TextView label = (TextView) ((ViewGroup) t).getChildAt(1);
            label.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            label.setTextColor(sel ? primary : onSurface);
        }
        for (View s : swatches) s.invalidate();
        int a = accentPref();
        if (accentCaption != null) {
            accentCaption.setText(a == KeyTheme.ACCENT_MATERIAL_YOU
                    ? "Material You — matches your wallpaper"
                    : "Custom colour");
        }
    }

    /** Make an open keyboard pick up the new look right away. */
    private void restartTestInput() {
        if (testField != null && testField.hasFocus()) imm().restartInput(testField);
    }

    /** A tiny keyboard drawn in a theme's colours. */
    private final class ThemePreview extends View {
        private final String theme;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        ThemePreview(Context c, String theme) {
            super(c);
            this.theme = theme;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            KeyTheme t = KeyTheme.of(getContext(), theme, accentPref());
            float w = getWidth(), h = getHeight();
            p.setColor(t.bg);
            r.set(0, 0, w, h);
            canvas.drawRoundRect(r, px(11), px(11), p);
            if (KeyTheme.OLED.equals(theme) || (t.dark && !KeyTheme.isLight(card))) {
                // Keep a black tile visible on a dark card.
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(px(1));
                p.setColor(outline);
                canvas.drawRoundRect(r, px(11), px(11), p);
                p.setStyle(Paint.Style.FILL);
            }
            float pad = px(6), gap = px(2.5f);
            int[] counts = {6, 5, 4};
            float rowH = (h - 2 * pad) / 3f;
            float unit = (w - 2 * pad) / 6f;
            for (int row = 0; row < 3; row++) {
                int n = counts[row];
                float x = pad + (6 - n) * unit / 2f;
                float top = pad + row * rowH;
                for (int i = 0; i < n; i++) {
                    boolean enter = row == 2 && i == n - 1;
                    p.setColor(enter ? t.accent : (row == 2 && i == 0 ? t.special : t.key));
                    r.set(x + gap, top + gap, x + unit - gap, top + rowH - gap);
                    if (prefs.getBoolean(PadKeysService.PREF_ROUNDED, false)) {
                        canvas.drawRoundRect(r, px(3), px(3), p);
                    } else {
                        canvas.drawRect(r, p);
                    }
                    x += unit;
                }
            }
        }
    }

    /** A round colour swatch. Material You shows the three wallpaper colours. */
    private final class Swatch extends View {
        private final int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Swatch(Context c, int color) {
            super(c);
            this.color = color;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float radius = Math.min(cx, cy) - px(4);
            boolean selected = accentPref() == color;
            r.set(cx - radius, cy - radius, cx + radius, cy + radius);
            p.setStyle(Paint.Style.FILL);
            if (color == KeyTheme.ACCENT_MATERIAL_YOU) {
                boolean dark = KeyTheme.systemIsDark(getContext());
                p.setColor(KeyTheme.materialYouAccent(getContext(), dark));
                canvas.drawArc(r, 180, 180, true, p);
                p.setColor(getColor(android.R.color.system_accent2_300));
                canvas.drawArc(r, 0, 90, true, p);
                p.setColor(getColor(android.R.color.system_accent3_300));
                canvas.drawArc(r, 90, 90, true, p);
            } else {
                p.setColor(color);
                canvas.drawCircle(cx, cy, radius, p);
            }
            if (selected) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(px(2.5f));
                p.setColor(onSurface);
                canvas.drawCircle(cx, cy, radius + px(2.5f), p);
                // Check mark.
                p.setColor(Color.WHITE);
                p.setStrokeWidth(px(2.5f));
                p.setStrokeCap(Paint.Cap.ROUND);
                float s = radius * 0.4f;
                canvas.drawLine(cx - s, cy, cx - s * 0.3f, cy + s * 0.7f, p);
                canvas.drawLine(cx - s * 0.3f, cy + s * 0.7f, cx + s, cy - s * 0.6f, p);
            }
        }
    }

    // ---------------------------------------------------------------- rows

    private View switchRow(String title, String subtitle, String pref, boolean def, Runnable onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(10), 0, px(10));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(title, 16, onSurface, false));
        TextView sub = text(subtitle, 13, onSurfaceVariant, false);
        sub.setPadding(0, px(2), px(12), 0);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setChecked(prefs.getBoolean(pref, def));
        if (Build.VERSION.SDK_INT >= 23) {
            int[][] states = {{android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new ColorStateList(states, new int[]{primary, 0xFFBDBDBD}));
            sw.setTrackTintList(new ColorStateList(states,
                    new int[]{KeyTheme.blend(primary, card, 0.5f), outline}));
        }
        sw.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(pref, on).apply();
            if (onChange != null) onChange.run();
            restartTestInput();
        });
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    /** Segmented Normal / Large / Extra large choice for the portrait key height. */
    private View sizeRow() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, px(10), px(4), px(12));
        col.addView(text("Keyboard size in portrait", 16, onSurface, false));
        TextView sub = text("Taller keys are easier to tap. Landscape stays compact.", 13, onSurfaceVariant, false);
        sub.setPadding(0, px(2), 0, px(10));
        col.addView(sub);

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {"Normal", "Large", "Extra large"};
        TextView[] opts = new TextView[names.length];
        Runnable paint = () -> {
            int cur = prefs.getInt(PadKeysService.PREF_PORTRAIT_SIZE, 0);
            for (int i = 0; i < opts.length; i++) {
                boolean on = i == cur;
                opts[i].setTextColor(on ? KeyTheme.isLight(primary) ? 0xFF000000 : 0xFFFFFFFF : onSurface);
                opts[i].setBackground(ripple(on ? primary : Color.TRANSPARENT, px(20), on ? 0 : outline));
            }
        };
        for (int i = 0; i < names.length; i++) {
            final int size = i;
            TextView t = text(names[i], 14, onSurface, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, px(10), 0, px(10));
            t.setClickable(true);
            t.setFocusable(true);
            t.setOnClickListener(v -> {
                prefs.edit().putInt(PadKeysService.PREF_PORTRAIT_SIZE, size).apply();
                paint.run();
                restartTestInput();
            });
            opts[i] = t;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = px(8);
            seg.addView(t, lp);
        }
        paint.run();
        col.addView(seg);
        return col;
    }

    // ---------------------------------------------------------------- controls (remappable)

    private LinearLayout controlsCard;

    private void fillControlsCard() {
        controlsCard.removeAllViews();
        int style = Controls.connectedStyle();
        int[] map = Controls.load(prefs);

        controlsCard.addView(fixedRow("D-pad / left stick", "Move highlight"));
        for (int a = 0; a < Controls.ACTION_COUNT; a++) controlsCard.addView(controlRow(a, map[a], style));

        TextView note = text("Tap an action to change its button. Key glyphs match the controller you're using.",
                13, onSurfaceVariant, false);
        note.setSingleLine(false);
        note.setPadding(0, px(10), 0, 0);
        controlsCard.addView(note);

        TextView reset = text("Reset to defaults", 15, primary, true);
        reset.setPadding(px(16), px(10), px(16), px(10));
        reset.setBackground(ripple(Color.TRANSPARENT, px(20), outline));
        reset.setClickable(true);
        reset.setFocusable(true);
        reset.setOnClickListener(v -> {
            Controls.reset(prefs);
            fillControlsCard();
            restartTestInput();
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.gravity = Gravity.END;
        rp.topMargin = px(12);
        controlsCard.addView(reset, rp);
    }

    private View fixedRow(String left, String right) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(8), 0, px(8));
        row.addView(text(left, 15, onSurface, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(text(right, 15, onSurfaceVariant, false));
        return row;
    }

    /** One action: its button glyph, the action name, and the button's name. Tap to change. */
    private View controlRow(int action, int button, int style) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(6), 0, px(6));
        row.setBackground(ripple(Color.TRANSPARENT, px(12), 0));

        GlyphView g = new GlyphView(this, button, style);
        row.addView(g, new LinearLayout.LayoutParams(px(48), px(36)));

        TextView name = text(Controls.ACTION_NAMES[action], 15, onSurface, false);
        name.setPadding(px(12), 0, 0, 0);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btn = text(Controls.label(button, style) + "  ›", 14, onSurfaceVariant, false);
        row.addView(btn);

        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> showRemapDialog(action));
        return row;
    }

    /** Pick a new button: press it on the controller, or choose from the list. */
    private void showRemapDialog(int action) {
        int style = Controls.connectedStyle();
        int[] map = Controls.load(prefs);
        String[] items = new String[Controls.BUTTON_COUNT];
        for (int b = 0; b < Controls.BUTTON_COUNT; b++) {
            int used = Controls.actionFor(map, b);
            items[b] = Controls.label(b, style)
                    + (used == Controls.NONE ? "" : used == action ? "   (current)" : "   — " + Controls.ACTION_NAMES[used]);
        }
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle(Controls.ACTION_NAMES[action] + ": press a button or pick one")
                .setItems(items, (d, which) -> applyMapping(action, which))
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setOnKeyListener((d, keyCode, event) -> {
            int b = Controls.buttonForKeyCode(keyCode);
            if (b == Controls.NONE) return false; // D-pad etc. still moves through the list
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                applyMapping(action, b);
                d.dismiss();
            }
            return true;
        });
        dialog.show();
    }

    private void applyMapping(int action, int button) {
        Controls.assign(prefs, action, button);
        fillControlsCard();
        restartTestInput();
    }

    /** Filled accent circle with a drawn Material-style check (or "!" when setup isn't finished). */
    private final class StatusBadge extends View {
        private final boolean done;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();

        StatusBadge(Context c, boolean done) {
            super(c);
            this.done = done;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float u = Math.min(w, h) / 24f; // Material icons use a 24-unit grid
            float ox = (w - 24 * u) / 2f, oy = (h - 24 * u) / 2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(primary);
            canvas.drawCircle(w / 2f, h / 2f, 12 * u, p);

            p.setColor(onPrimary);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            if (done) {
                path.reset();
                path.moveTo(ox + 7f * u, oy + 12.4f * u);
                path.lineTo(ox + 10.4f * u, oy + 15.8f * u);
                path.lineTo(ox + 17.2f * u, oy + 8.6f * u);
                canvas.drawPath(path, p);
            } else {
                canvas.drawLine(w / 2f, oy + 6.5f * u, w / 2f, oy + 13.5f * u, p);
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(w / 2f, oy + 17.5f * u, 1.3f * u, p);
            }
        }
    }

    /** A controller button glyph, drawn the same way as on the keyboard. */
    private final class GlyphView extends View {
        private final int button, style;
        private final Glyphs glyphs = new Glyphs();

        GlyphView(Context c, int button, int style) {
            super(c);
            this.button = button;
            this.style = style;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = Math.min(getHeight() * 0.8f, px(26));
            glyphs.draw(canvas, button, style, getWidth() / 2f, getHeight() / 2f, s, onSurface, card);
        }
    }

    // ---------------------------------------------------------------- helpers

    private int px(float v) {
        return Math.round(v * dp);
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private TextView sectionLabel(String s) {
        TextView t = text(s, 14, primary, true);
        t.setPadding(px(8), px(20), 0, px(8));
        return t;
    }

    private LinearLayout cardView() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(px(18), px(16), px(18), px(16));
        c.setBackground(rounded(card, px(24), 0, 0));
        return c;
    }

    private LinearLayout.LayoutParams cardParams() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private View divider() {
        View d = new View(this);
        d.setBackgroundColor(outline);
        d.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1))));
        return d;
    }

    private GradientDrawable rounded(int color, float radius, float stroke, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        if (stroke > 0) g.setStroke(Math.round(stroke), strokeColor);
        return g;
    }

    private RippleDrawable ripple(int color, float radius, int strokeColor) {
        GradientDrawable shape = rounded(color, radius, strokeColor != 0 ? px(1) : 0, strokeColor);
        return new RippleDrawable(ColorStateList.valueOf(0x33808080), shape, null);
    }
}
