package dev.padkeys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/** Draws the keyboard and keeps track of the controller focus, shift state and layer. */
final class KeyboardView extends View {

    interface Listener {
        void onText(String text);
        void onAction(int code);
        void onSuggestion(String word);
    }

    static final int SHIFT = -1, MODE = -2, SYM_PAGE = -3, ENTER = -4, DELETE = -5, SPACE = 32;
    static final int LETTERS = 0, SYMBOLS = 1, SYMBOLS2 = 2;
    static final int SHIFT_OFF = 0, SHIFT_ONCE = 1, SHIFT_LOCK = 2;

    // Theme colours; set by setTheme().
    private int COLOR_BG = 0xFF1E2127;
    private int COLOR_KEY = 0xFF3A3F4B;
    private int COLOR_SPECIAL = 0xFF2C313A;
    private int COLOR_ACCENT = 0xFF4C8BF5;
    private int COLOR_ON_ACCENT = 0xFFFFFFFF;
    private int COLOR_ACCENT_DIM = 0xFF2F4F80;
    private int COLOR_FOCUS = 0xFF8EC5FF;
    private int COLOR_TEXT = 0xFFFFFFFF;
    private int COLOR_HINT = 0xFF9AA3B2;
    private int COLOR_BAR = 0xFF262A31;
    private int COLOR_DIVIDER = 0xFF3A3F4B;
    private int COLOR_SHOULDER = 0xFFC9D1DD;

    void setTheme(KeyTheme t) {
        COLOR_BG = t.bg;
        COLOR_KEY = t.key;
        COLOR_SPECIAL = t.special;
        COLOR_ACCENT = t.accent;
        COLOR_ON_ACCENT = t.onAccent;
        COLOR_ACCENT_DIM = t.accentDim;
        COLOR_FOCUS = t.accent;
        COLOR_TEXT = t.text;
        COLOR_HINT = t.hint;
        COLOR_BAR = t.bar;
        COLOR_DIVIDER = t.divider;
        COLOR_SHOULDER = t.glyph;
        focusStroke.setColor(COLOR_FOCUS);
        hint.setColor(COLOR_HINT);
        invalidate();
    }

    static final class Key {
        final String label;
        final int code;
        final float weight;
        final RectF rect = new RectF();

        Key(String label, int code, float weight) {
            this.label = label;
            this.code = code;
            this.weight = weight;
        }

        boolean isSpecial() {
            return code < 0;
        }
    }

    private final Listener listener;
    private Key[][][] layers; // staggeredLayers or alignedLayers, see pickLayers()
    private final float dp;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int layer = LETTERS;
    private int shift = SHIFT_OFF;
    private int focusRow = 1, focusCol = 4;
    private Key pressedKey;   // held by touch
    private Key flashKey;     // briefly lit after a controller press
    private String enterLabel = "⏎";

    // Suggestion bar: slot 1 (middle) holds the best word, like Gboard. focusRow == -1 means the bar.
    private static final int BAR_ROW = -1, BEST_SLOT = 1;
    private final String[] suggestions = new String[3];
    private final RectF[] slotRects = {new RectF(), new RectF(), new RectF()};
    private boolean barVisible = true;
    private boolean showHints = false;
    private int pressedSlot = -1;  // held by touch
    private int flashSlot = -1;    // briefly lit after a pick
    private boolean touchInBar;

    private final Runnable clearFlash = new Runnable() {
        @Override public void run() {
            flashKey = null;
            flashSlot = -1;
            invalidate();
        }
    };

    private final Runnable deleteRepeat = new Runnable() {
        @Override public void run() {
            listener.onAction(DELETE);
            postDelayed(this, 60);
        }
    };

    KeyboardView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        dp = context.getResources().getDisplayMetrics().density;
        pickLayers();
        focusStroke.setStyle(Paint.Style.STROKE);
        focusStroke.setStrokeWidth(3 * dp);
        focusStroke.setStrokeJoin(Paint.Join.MITER); // crisp square corners
        focusStroke.setColor(COLOR_FOCUS);
        text.setColor(COLOR_TEXT);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT);
        hint.setColor(COLOR_HINT);
        hint.setTextAlign(Paint.Align.CENTER);
    }

    // ---------------------------------------------------------------- layouts

    private static Key[] row(Key pre, String chars, Key post) {
        ArrayList<Key> keys = new ArrayList<>();
        if (pre != null) keys.add(pre);
        for (int i = 0; i < chars.length(); i++) {
            char c = chars.charAt(i);
            keys.add(new Key(String.valueOf(c), c, 1f));
        }
        if (post != null) keys.add(post);
        return keys.toArray(new Key[0]);
    }

    /**
     * Two layouts. Staggered: the usual phone keyboard, with 1.5-wide shift/backspace and a half-key offset.
     * Aligned: every row on the same 10-column grid, so up/down moves straight between keys.
     */
    private static Key[] bottomRow(String modeLabel, boolean aligned) {
        return new Key[]{
                new Key(modeLabel, MODE, aligned ? 2f : 1.5f),
                new Key(",", ',', 1f),
                new Key("space", SPACE, aligned ? 4f : 5f),
                new Key(".", '.', 1f),
                new Key("⏎", ENTER, aligned ? 2f : 1.5f),
        };
    }

    private static Key del(boolean aligned) {
        return new Key("⌫", DELETE, aligned ? 2f : 1.5f);
    }

    private static Key[][] build(int which, boolean aligned) {
        float side = aligned ? 1f : 1.5f;
        switch (which) {
            case SYMBOLS:
                return new Key[][]{
                        row(null, "1234567890", null),
                        row(null, "@#$%&-+()/", null),
                        row(new Key("=\\<", SYM_PAGE, side), "*\"':;!?", del(aligned)),
                        bottomRow("ABC", aligned),
                };
            case SYMBOLS2:
                return new Key[][]{
                        row(null, "~`|•√π÷×¶∆", null),
                        row(null, "£€¥^°={}[]", null),
                        row(new Key("?123", SYM_PAGE, side), "_<>\\©®™", del(aligned)),
                        bottomRow("ABC", aligned),
                };
            default:
                return new Key[][]{
                        row(null, "qwertyuiop", null),
                        row(null, aligned ? "asdfghjkl'" : "asdfghjkl", null),
                        row(new Key("⇧", SHIFT, side), "zxcvbnm", del(aligned)),
                        bottomRow("?123", aligned),
                };
        }
    }

    private static Key[][][] buildAll(boolean aligned) {
        return new Key[][][]{build(LETTERS, aligned), build(SYMBOLS, aligned), build(SYMBOLS2, aligned)};
    }

    private final Key[][][] staggeredLayers = buildAll(false);
    private final Key[][][] alignedLayers = buildAll(true);
    private boolean alignedPortrait = false, alignedLandscape = true;

    /** Aligned layout per orientation (portrait off, landscape on by default). */
    void setAligned(boolean portrait, boolean landscape) {
        if (portrait != alignedPortrait || landscape != alignedLandscape) {
            alignedPortrait = portrait;
            alignedLandscape = landscape;
            relayout();
        }
    }

    private static Key[][][] concat(Key[][][] a, Key[][][] b) {
        Key[][][] all = new Key[a.length + b.length][][];
        System.arraycopy(a, 0, all, 0, a.length);
        System.arraycopy(b, 0, all, a.length, b.length);
        return all;
    }

    private void pickLayers() {
        Key[][][] want = (landscape() ? alignedLandscape : alignedPortrait) ? alignedLayers : staggeredLayers;
        if (want == layers) return;
        layers = want;
        if (focusRow >= 0) {
            Key[] r = layers[layer][Math.min(focusRow, layers[layer].length - 1)];
            focusCol = Math.min(focusCol, r.length - 1);
        }
    }

    // ---------------------------------------------------------------- state API (used by the service)

    void reset(int startLayer) {
        layer = startLayer;
        shift = SHIFT_OFF;
        clampFocus();
        invalidate();
    }

    void setEnterLabel(String label) {
        enterLabel = label;
        invalidate();
    }

    void setAutoShift(boolean on) {
        if (layer == LETTERS && shift != SHIFT_LOCK) {
            shift = on ? SHIFT_ONCE : SHIFT_OFF;
            invalidate();
        }
    }

    /** Off -> once -> caps lock -> off. On symbol layers it flips between the two symbol pages. */
    void cycleShift() {
        if (layer != LETTERS) {
            setLayer(layer == SYMBOLS ? SYMBOLS2 : SYMBOLS);
            return;
        }
        shift = (shift + 1) % 3;
        invalidate();
    }

    void toggleSymbols() {
        setLayer(layer == LETTERS ? SYMBOLS : LETTERS);
    }

    // ---------------------------------------------------------------- suggestion bar API

    /** Suggestions best first (up to 3). Shown as [2nd, best, 3rd]. */
    void setSuggestions(java.util.List<String> best) {
        suggestions[BEST_SLOT] = best.size() > 0 ? best.get(0) : null;
        suggestions[0] = best.size() > 1 ? best.get(1) : null;
        suggestions[2] = best.size() > 2 ? best.get(2) : null;
        if (focusRow == BAR_ROW) {
            if (!barHasWords()) leaveBar();
            else if (suggestions[focusCol] == null) focusCol = BEST_SLOT;
        }
        invalidate();
    }

    void setBarVisible(boolean visible) {
        if (visible == barVisible) return;
        barVisible = visible;
        if (!visible && focusRow == BAR_ROW) leaveBar();
        relayout();
    }

    void setShowHints(boolean show) {
        if (show == showHints) return;
        showHints = show;
        relayout();
    }

    /** Right-stick click: take the best suggestion. */
    boolean pickBest() {
        if (!barVisible || suggestions[BEST_SLOT] == null) return false;
        pickSlot(BEST_SLOT);
        return true;
    }

    private boolean barHasWords() {
        return barVisible && (suggestions[0] != null || suggestions[1] != null || suggestions[2] != null);
    }

    private void pickSlot(int slot) {
        String word = suggestions[slot];
        if (word == null) return;
        flashSlot = slot;
        removeCallbacks(clearFlash);
        postDelayed(clearFlash, 120);
        invalidate();
        listener.onSuggestion(word);
    }

    private void leaveBar() {
        float cx = slotRects[Math.max(0, focusCol)].centerX();
        focusRow = 0;
        focusCol = nearestCol(layers[layer][0], cx);
    }

    private int nearestSlot(float cx) {
        int best = BEST_SLOT;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            if (suggestions[i] == null) continue;
            float d = Math.abs(slotRects[i].centerX() - cx);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- focus

    void moveFocus(int dx, int dy) {
        Key[][] rows = layers[layer];
        if (dy != 0) {
            float cx = focusRow == BAR_ROW ? slotRects[focusCol].centerX() : focusedKey().rect.centerX();
            int minRow = barHasWords() ? BAR_ROW : 0;
            int newRow = focusRow + dy;
            if (newRow < minRow) newRow = rows.length - 1;
            if (newRow >= rows.length) newRow = minRow;
            focusCol = newRow == BAR_ROW ? nearestSlot(cx) : nearestCol(rows[newRow], cx);
            focusRow = newRow;
        }
        if (dx != 0) {
            if (focusRow == BAR_ROW) {
                // Step to the next slot that has a word.
                for (int i = 0; i < 3; i++) {
                    focusCol = (focusCol + dx + 3) % 3;
                    if (suggestions[focusCol] != null) break;
                }
            } else {
                int n = rows[focusRow].length;
                focusCol = (focusCol + dx + n) % n;
            }
        }
        invalidate();
    }

    void pressFocused() {
        if (focusRow == BAR_ROW) pickSlot(focusCol);
        else pressKey(focusedKey());
    }

    boolean focusedIsDelete() {
        return focusRow != BAR_ROW && focusedKey().code == DELETE;
    }

    /** Press the key with this code on the current layer, lighting it up like a real press. */
    void pressCode(int code) {
        for (Key[] r : layers[layer]) {
            for (Key k : r) {
                if (k.code == code) {
                    pressKey(k);
                    return;
                }
            }
        }
    }

    // ---------------------------------------------------------------- internals

    private void setLayer(int l) {
        layer = l;
        clampFocus();
        invalidate();
    }

    private void clampFocus() {
        if (focusRow == BAR_ROW) {
            if (!barHasWords()) leaveBar();
            return;
        }
        Key[][] rows = layers[layer];
        focusRow = Math.min(focusRow, rows.length - 1);
        focusCol = Math.min(focusCol, rows[focusRow].length - 1);
    }

    private Key focusedKey() {
        return layers[layer][focusRow][focusCol];
    }

    private static int nearestCol(Key[] row, float cx) {
        int best = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < row.length; i++) {
            float d = Math.abs(row[i].rect.centerX() - cx);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    private void pressKey(Key k) {
        flash(k);
        switch (k.code) {
            case SHIFT:
                cycleShift();
                return;
            case MODE:
                toggleSymbols();
                return;
            case SYM_PAGE:
                setLayer(layer == SYMBOLS ? SYMBOLS2 : SYMBOLS);
                return;
            case ENTER:
            case DELETE:
                listener.onAction(k.code);
                return;
            default:
                String out = k.code == SPACE ? " " : k.label;
                if (layer == LETTERS && shift != SHIFT_OFF) out = out.toUpperCase(Locale.ROOT);
                if (shift == SHIFT_ONCE) shift = SHIFT_OFF;
                listener.onText(out);
        }
    }

    private void flash(Key k) {
        flashKey = k;
        removeCallbacks(clearFlash);
        postDelayed(clearFlash, 120);
        invalidate();
    }

    private void setFocusTo(Key k) {
        Key[][] rows = layers[layer];
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length; c++) {
                if (rows[r][c] == k) {
                    focusRow = r;
                    focusCol = c;
                    return;
                }
            }
        }
    }

    private String labelFor(Key k) {
        switch (k.code) {
            case ENTER:
                return enterLabel;
            case SHIFT:
                return shift == SHIFT_LOCK ? "⇪" : "⇧";
            default:
                if (layer == LETTERS && shift != SHIFT_OFF && k.label.length() == 1) {
                    return k.label.toUpperCase(Locale.ROOT);
                }
                return k.label;
        }
    }

    // ---------------------------------------------------------------- measure / layout / draw

    private boolean landscape() {
        return getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    private float barHeight() {
        return barVisible ? (landscape() ? 38 : 44) * dp : 0;
    }

    private float hintHeight() {
        return showHints ? 26 * dp : 0;
    }

    /** Shorter keys in landscape so the app keeps more of the screen. */
    private float keyHeight() {
        return (landscape() ? 42 : PORTRAIT_KEY_DP[portraitSize]) * dp;
    }

    /** Portrait key heights for the Normal / Large / Extra large settings. */
    static final int[] PORTRAIT_KEY_DP = {54, 64, 74};
    private int portraitSize = 0;

    void setPortraitSize(int size) {
        size = Math.max(0, Math.min(PORTRAIT_KEY_DP.length - 1, size));
        if (size != portraitSize) {
            portraitSize = size;
            relayout();
        }
    }

    /** Letter/symbol legend size: bigger in portrait, and a little bigger again with taller keys. */
    private float charLabelDp() {
        return landscape() ? 20 : 25 + 2 * portraitSize;
    }

    private float pad() {
        return 4 * dp;
    }

    private float keysTop() {
        return barHeight() + hintHeight() + pad();
    }

    private void relayout() {
        if (getWidth() > 0) layoutAll(getWidth());
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = (int) (keysTop() + 4 * keyHeight() + pad());
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        layoutAll(w);
    }

    private void layoutAll(int w) {
        pickLayers(); // orientation or the layout setting may have changed
        float slotW = w / 3f;
        for (int i = 0; i < 3; i++) slotRects[i].set(i * slotW, 0, (i + 1) * slotW, barHeight());

        float unit = (w - 2 * pad()) / 10f;
        float gap = 3 * dp;
        for (Key[][] rows : concat(staggeredLayers, alignedLayers)) { // lay out both, so switching is instant
            for (int r = 0; r < rows.length; r++) {
                float total = 0;
                for (Key k : rows[r]) total += k.weight;
                float x = pad() + (10f - total) * unit / 2f;
                float top = keysTop() + r * keyHeight();
                for (Key k : rows[r]) {
                    k.rect.set(x + gap, top + gap, x + k.weight * unit - gap, top + keyHeight() - gap);
                    x += k.weight * unit;
                }
            }
        }
    }

    private void drawBar(Canvas canvas) {
        fill.setColor(COLOR_BAR);
        canvas.drawRect(0, 0, getWidth(), barHeight(), fill);
        float radius = 6 * dp;
        for (int i = 0; i < 3; i++) {
            RectF r = slotRects[i];
            if (i > 0) {
                fill.setColor(COLOR_DIVIDER);
                canvas.drawRect(r.left - 0.5f * dp, r.top + 10 * dp, r.left + 0.5f * dp, r.bottom - 10 * dp, fill);
            }
            String word = suggestions[i];
            if (word == null) continue;

            if (i == pressedSlot || i == flashSlot) {
                fill.setColor(COLOR_ACCENT);
                RectF hr = new RectF(r.left + 4 * dp, r.top + 4 * dp, r.right - 4 * dp, r.bottom - 4 * dp);
                fillShape(canvas, hr, fill);
            }
            if (focusRow == BAR_ROW && focusCol == i) {
                RectF fr = new RectF(r.left + 4 * dp, r.top + 4 * dp, r.right - 4 * dp, r.bottom - 4 * dp);
                fillShape(canvas, fr, focusStroke);
            }

            text.setColor(i == pressedSlot || i == flashSlot ? COLOR_ON_ACCENT : COLOR_TEXT);
            text.setTypeface(i == BEST_SLOT ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            text.setTextSize(16 * dp);
            float maxW = r.width() - 44 * dp;
            float tw = text.measureText(word);
            if (tw > maxW) text.setTextSize(16 * dp * maxW / tw);
            float y = r.centerY() - (text.ascent() + text.descent()) / 2f;
            canvas.drawText(word, r.centerX(), y, text);
            text.setTypeface(Typeface.DEFAULT);

            if (i == BEST_SLOT) {
                // The "pick word" button (right-stick click by default) takes this one.
                int button = controlMap[Controls.PICK_WORD];
                float s = 18 * dp;
                float w = Glyphs.width(button, s);
                boolean lit = i == pressedSlot || i == flashSlot;
                glyphs.draw(canvas, button, padStyle, r.right - 10 * dp - w / 2, r.centerY(), s,
                        lit ? COLOR_ON_ACCENT : COLOR_SHOULDER, lit ? COLOR_ACCENT : COLOR_BAR);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(COLOR_BG);

        if (barVisible) drawBar(canvas);

        if (showHints) {
            String hintText = hintText();
            hint.setTextSize(11 * dp);
            float maxW = getWidth() - 8 * dp;
            float w = hint.measureText(hintText);
            if (w > maxW) hint.setTextSize(11 * dp * maxW / w);
            canvas.drawText(hintText, getWidth() / 2f, barHeight() + hintHeight() * 0.68f, hint);
        }

        float radius = 6 * dp;
        Key focused = focusRow == BAR_ROW ? null : focusedKey();
        for (Key[] r : layers[layer]) {
            for (Key k : r) {
                boolean pressed = k == pressedKey || k == flashKey;
                int color = k.isSpecial() ? COLOR_SPECIAL : COLOR_KEY;
                int labelColor = k.code == SPACE ? COLOR_HINT : COLOR_TEXT;
                if (k.code == SHIFT && shift != SHIFT_OFF) color = COLOR_ACCENT_DIM;
                if (k.code == ENTER) {
                    // Gboard-style: the action key carries the accent.
                    color = pressed ? COLOR_ACCENT_DIM : COLOR_ACCENT;
                    labelColor = COLOR_ON_ACCENT;
                } else if (pressed) {
                    color = COLOR_ACCENT;
                    labelColor = COLOR_ON_ACCENT;
                }
                fill.setColor(color);
                fillShape(canvas, k.rect, fill); // square unless "Rounded keys" is on

                if (k == focused) {
                    float in = 1.5f * dp;
                    RectF fr = new RectF(k.rect.left + in, k.rect.top + in, k.rect.right - in, k.rect.bottom - in);
                    fillShape(canvas, fr, focusStroke);
                }

                // Keys with a button glyph in the corner: nudge the icon/label away from it.
                boolean badged = actionForKey(k) != Controls.NONE;
                canvas.save();
                if (badged) {
                    float bs = badgeSize(k);
                    canvas.translate(-Glyphs.width(controlMap[actionForKey(k)], bs) * 0.3f, bs * 0.3f);
                }
                if (!drawIcon(canvas, k, labelColor)) {
                    String label = labelFor(k);
                    text.setTextSize((label.length() > 2 ? 14 : charLabelDp()) * dp);
                    text.setColor(labelColor);
                    float y = k.rect.centerY() - (text.ascent() + text.descent()) / 2f;
                    canvas.drawText(label, k.rect.centerX(), y, text);
                }
                canvas.restore();

                drawBadges(canvas, k, color);
            }
        }
    }

    // ---------------------------------------------------------------- key icons

    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path iconPath = new android.graphics.Path();

    /** Shift, backspace and the plain enter key drawn as bold icons (font arrows are too thin). */
    private boolean drawIcon(Canvas canvas, Key k, int color) {
        boolean enterIcon = k.code == ENTER && "⏎".equals(enterLabel);
        if (k.code != SHIFT && k.code != DELETE && !enterIcon) return false;

        float cx = k.rect.centerX(), cy = k.rect.centerY();
        float s = Math.min(10 * dp, k.rect.height() * 0.22f);
        iconPaint.setColor(color);
        iconPaint.setStrokeWidth(2.4f * dp);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPath.reset();

        if (k.code == SHIFT) {
            float top = cy - s * (shift == SHIFT_LOCK ? 1.15f : 0.95f);
            iconPath.moveTo(cx, top);
            iconPath.lineTo(cx + s, top + s);
            iconPath.lineTo(cx + s * 0.45f, top + s);
            iconPath.lineTo(cx + s * 0.45f, top + s * 1.8f);
            iconPath.lineTo(cx - s * 0.45f, top + s * 1.8f);
            iconPath.lineTo(cx - s * 0.45f, top + s);
            iconPath.lineTo(cx - s, top + s);
            iconPath.close();
            if (shift != SHIFT_OFF) iconPaint.setStyle(Paint.Style.FILL_AND_STROKE);
            canvas.drawPath(iconPath, iconPaint);
            if (shift == SHIFT_LOCK) {
                iconPaint.setStyle(Paint.Style.STROKE);
                float by = top + s * 2.35f;
                canvas.drawLine(cx - s * 0.55f, by, cx + s * 0.55f, by, iconPaint);
            }
        } else if (k.code == DELETE) {
            float w = s * 1.15f, h = s * 0.75f;
            iconPath.moveTo(cx - w * 0.35f, cy - h);
            iconPath.lineTo(cx + w, cy - h);
            iconPath.lineTo(cx + w, cy + h);
            iconPath.lineTo(cx - w * 0.35f, cy + h);
            iconPath.lineTo(cx - w, cy);
            iconPath.close();
            canvas.drawPath(iconPath, iconPaint);
            float xc = cx + w * 0.33f, xs = h * 0.42f;
            canvas.drawLine(xc - xs, cy - xs, xc + xs, cy + xs, iconPaint);
            canvas.drawLine(xc - xs, cy + xs, xc + xs, cy - xs, iconPaint);
        } else {
            // Return arrow: down the right side, then left, with an arrowhead.
            float right = cx + s * 0.9f, left = cx - s * 0.9f, base = cy + s * 0.25f;
            iconPath.moveTo(right, cy - s * 0.75f);
            iconPath.lineTo(right, base);
            iconPath.lineTo(left, base);
            canvas.drawPath(iconPath, iconPaint);
            float head = s * 0.5f;
            canvas.drawLine(left, base, left + head, base - head, iconPaint);
            canvas.drawLine(left, base, left + head, base + head, iconPaint);
        }
        return true;
    }

    // ---------------------------------------------------------------- controller glyph badges

    static final int PAD_XBOX = Controls.PAD_XBOX, PAD_PLAYSTATION = Controls.PAD_PLAYSTATION,
            PAD_NINTENDO = Controls.PAD_NINTENDO;
    private int padStyle = PAD_XBOX;
    private int[] controlMap = Controls.DEFAULTS.clone();
    private boolean rounded = false;
    private final Glyphs glyphs = new Glyphs();

    void setPadStyle(int style) {
        if (style != padStyle) {
            padStyle = style;
            invalidate();
        }
    }

    void setControls(int[] map) {
        controlMap = map;
        invalidate();
    }

    void setRounded(boolean r) {
        rounded = r;
        invalidate();
    }

    private String hintText() {
        return Controls.hintText(controlMap, padStyle);
    }

    /** The action a key also has a dedicated button for. */
    private static int actionForKey(Key k) {
        switch (k.code) {
            case DELETE: return Controls.DELETE;
            case SPACE: return Controls.SPACE;
            case ENTER: return Controls.ENTER;
            case SHIFT:
            case SYM_PAGE: return Controls.SHIFT;
            case MODE: return Controls.SYMBOLS;
            default: return Controls.NONE;
        }
    }

    /** Glyph of the button that does this key's job, in the key's top-right corner. */
    private void drawBadges(Canvas canvas, Key k, int keyFill) {
        int action = actionForKey(k);
        if (action == Controls.NONE) return;
        int button = controlMap[action];
        float s = badgeSize(k);
        float w = Glyphs.width(button, s);
        float cx = k.rect.right - 3.5f * dp - w / 2, cy = k.rect.top + 3.5f * dp + s / 2;
        int fg = k.code == ENTER ? COLOR_ON_ACCENT : COLOR_SHOULDER;
        glyphs.draw(canvas, button, padStyle, cx, cy, s, fg, keyFill);
    }

    private float badgeSize(Key k) {
        // Landscape keys are short but wide, so the badge can take more of the height there.
        return landscape() ? Math.min(15 * dp, k.rect.height() * 0.42f)
                : Math.min(14 * dp, k.rect.height() * 0.28f);
    }

    private void fillShape(Canvas canvas, RectF r, Paint p) {
        if (rounded) {
            float radius = 6 * dp;
            canvas.drawRoundRect(r, radius, radius, p);
        } else {
            canvas.drawRect(r, p);
        }
    }

    // ---------------------------------------------------------------- touch

    /**
     * The key under a touch. The gaps between keys and the margins beside short rows
     * belong to the nearest key, so no tap on the key area is lost.
     */
    private Key keyAt(float x, float y) {
        Key[][] rows = layers[layer];
        float top = keysTop();
        if (y < top - pad()) return null; // above the keys: bar / hints area
        int row = (int) Math.floor((y - top) / keyHeight());
        row = Math.max(0, Math.min(rows.length - 1, row));
        Key best = null;
        float bestDist = Float.MAX_VALUE;
        for (Key k : rows[row]) {
            float d = x < k.rect.left ? k.rect.left - x : x > k.rect.right ? x - k.rect.right : 0;
            if (d < bestDist) {
                bestDist = d;
                best = k;
            }
        }
        return best;
    }

    private int slotAt(float x, float y) {
        if (!barVisible || y > barHeight()) return -1;
        for (int i = 0; i < 3; i++) {
            if (slotRects[i].contains(x, y) && suggestions[i] != null) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // Suggestion bar taps: a touch that starts in the bar stays a bar touch.
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchInBar = barVisible && e.getY() <= barHeight();
        }
        if (touchInBar) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressedSlot = slotAt(e.getX(), e.getY());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP: {
                    touchInBar = false;
                    int s = pressedSlot;
                    pressedSlot = -1;
                    if (s >= 0 && slotAt(e.getX(), e.getY()) == s) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        pickSlot(s);
                    }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    touchInBar = false;
                    pressedSlot = -1;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                // Rollover: touching a new key while another is still held types the held key
                // right away; the new key becomes the pressed one and types when released.
                if (pressedKey != null) commitPressed();
                int idx = e.getActionIndex();
                activePointer = e.getPointerId(idx);
                startPress(keyAt(e.getX(idx), e.getY(idx)));
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                int idx = e.findPointerIndex(activePointer);
                if (idx < 0) return true;
                Key k = keyAt(e.getX(idx), e.getY(idx));
                if (k != pressedKey) {
                    removeCallbacks(deleteRepeat);
                    pressedKey = k;
                    if (k != null) setFocusTo(k);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP: {
                // Only the finger on the current key types it; an earlier finger already did.
                if (e.getPointerId(e.getActionIndex()) == activePointer) {
                    commitPressed();
                    activePointer = -1;
                }
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    removeCallbacks(deleteRepeat);
                    pressedKey = null;
                    activePointer = -1;
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(deleteRepeat);
                pressedKey = null;
                activePointer = -1;
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }

    private int activePointer = -1;

    private void startPress(Key k) {
        pressedKey = k;
        if (k != null) {
            setFocusTo(k);
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (k.code == DELETE) {
                listener.onAction(DELETE);
                postDelayed(deleteRepeat, 400);
            }
        }
        invalidate();
    }

    /** Type the held key (backspace already fired on touch-down). */
    private void commitPressed() {
        removeCallbacks(deleteRepeat);
        Key k = pressedKey;
        pressedKey = null;
        if (k != null && k.code != DELETE) pressKey(k);
    }
}
