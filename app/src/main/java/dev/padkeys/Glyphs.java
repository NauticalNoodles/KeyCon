package dev.padkeys;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/**
 * Controller button glyphs, Steam-style: solid shapes with the label cut out.
 * Used on the keyboard and in the settings screen.
 */
final class Glyphs {

    // Xbox face colours.
    private static final int XBOX_A = 0xFF6CC24A, XBOX_B = 0xFFE84B4B, XBOX_X = 0xFF3D8FE0, XBOX_Y = 0xFFF2C230;
    // PlayStation symbol colours.
    private static final int PS_CROSS = 0xFF7CB2E8, PS_CIRCLE = 0xFFF06A6A, PS_SQUARE = 0xFFE59FD0, PS_TRIANGLE = 0xFF40D9A8;
    private static final int PS_BUTTON = 0xFF2B2D31;
    private static final int DARK = 0xFF1F1F1F;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    Glyphs() {
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
    }

    /** Width of a glyph drawn at height {@code s}. */
    static float width(int button, float s) {
        switch (button) {
            case Controls.LB: case Controls.RB: return s * 1.55f;
            case Controls.LT: case Controls.RT: return s * 1.35f;
            case Controls.LS: case Controls.RS: return s * 1.1f;
            default: return s;
        }
    }

    /**
     * Draw {@code button} centred on (cx, cy), {@code s} tall.
     * {@code fg} is the solid shape colour, {@code cut} the colour of the label inside it.
     */
    void draw(Canvas c, int button, int style, float cx, float cy, float s, int fg, int cut) {
        switch (button) {
            case Controls.A: case Controls.B: case Controls.X: case Controls.Y:
                face(c, button, style, cx, cy, s, fg, cut);
                break;
            case Controls.LB: case Controls.RB:
                bumper(c, button == Controls.LB, Controls.label(button, style), cx, cy, s, fg, cut);
                break;
            case Controls.LT: case Controls.RT:
                trigger(c, button == Controls.LT, Controls.label(button, style), cx, cy, s, fg, cut);
                break;
            case Controls.LS: case Controls.RS:
                stick(c, button == Controls.LS ? "L" : "R", cx, cy, s, fg, cut);
                break;
            case Controls.START: case Controls.SELECT:
                system(c, button == Controls.START, style, cx, cy, s, fg, cut);
                break;
        }
    }

    // ---------------------------------------------------------------- shapes

    private void label(Canvas c, String s, float cx, float cy, float size, int color) {
        text.setColor(color);
        text.setTextSize(size);
        c.drawText(s, cx, cy - (text.ascent() + text.descent()) / 2f, text);
    }

    private void face(Canvas c, int button, int style, float cx, float cy, float s, int fg, int cut) {
        float rad = s / 2f;
        if (style == Controls.PAD_PLAYSTATION) {
            fill.setColor(PS_BUTTON);
            c.drawCircle(cx, cy, rad, fill);
            float k = rad * 0.45f;
            stroke.setStrokeWidth(s * 0.11f);
            switch (button) {
                case Controls.A: // cross
                    stroke.setColor(PS_CROSS);
                    c.drawLine(cx - k, cy - k, cx + k, cy + k, stroke);
                    c.drawLine(cx - k, cy + k, cx + k, cy - k, stroke);
                    break;
                case Controls.B: // circle
                    stroke.setColor(PS_CIRCLE);
                    c.drawCircle(cx, cy, k, stroke);
                    break;
                case Controls.X: // square
                    stroke.setColor(PS_SQUARE);
                    c.drawRect(cx - k * 0.9f, cy - k * 0.9f, cx + k * 0.9f, cy + k * 0.9f, stroke);
                    break;
                default: // triangle
                    stroke.setColor(PS_TRIANGLE);
                    path.reset();
                    path.moveTo(cx, cy - k * 1.05f);
                    path.lineTo(cx + k, cy + k * 0.7f);
                    path.lineTo(cx - k, cy + k * 0.7f);
                    path.close();
                    c.drawPath(path, stroke);
            }
            return;
        }
        int color;
        int letterColor;
        if (style == Controls.PAD_NINTENDO) {
            color = fg;
            letterColor = cut;
        } else {
            color = button == Controls.A ? XBOX_A : button == Controls.B ? XBOX_B
                    : button == Controls.X ? XBOX_X : XBOX_Y;
            letterColor = DARK;
        }
        fill.setColor(color);
        c.drawCircle(cx, cy, rad, fill);
        label(c, Controls.label(button, style), cx, cy, s * 0.62f, letterColor);
    }

    /** Bumper: a wide tab, its outer top corner sloped. */
    private void bumper(Canvas c, boolean left, String name, float cx, float cy, float s, int fg, int cut) {
        float w = width(Controls.LB, s), h = s * 0.78f;
        r.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        float big = h * 0.75f, small = h * 0.22f;
        float[] radii = left
                ? new float[]{big, big, small, small, small, small, small, small}
                : new float[]{small, small, big, big, small, small, small, small};
        path.reset();
        path.addRoundRect(r, radii, Path.Direction.CW);
        fill.setColor(fg);
        c.drawPath(path, fill);
        label(c, name, cx, cy, h * 0.6f, cut);
    }

    /** Trigger: like the Steam LT/RT glyph, one big curved top corner. */
    private void trigger(Canvas c, boolean left, String name, float cx, float cy, float s, int fg, int cut) {
        float w = width(Controls.LT, s), h = s;
        r.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        float big = h * 0.62f, small = h * 0.18f;
        float[] radii = left
                ? new float[]{big, big, small, small, small, small, small, small}
                : new float[]{small, small, big, big, small, small, small, small};
        path.reset();
        path.addRoundRect(r, radii, Path.Direction.CW);
        fill.setColor(fg);
        c.drawPath(path, fill);
        label(c, name, cx + (left ? w * 0.06f : -w * 0.06f), cy + h * 0.04f, h * 0.46f, cut);
    }

    /** Stick click: press arrow on top, the stick cap with its letter, and the stem. */
    private void stick(Canvas c, String letter, float cx, float cy, float s, int fg, int cut) {
        float w = width(Controls.LS, s);
        float top = cy - s / 2;
        fill.setColor(fg);
        // Press arrow.
        path.reset();
        float aw = s * 0.2f;
        path.moveTo(cx - aw, top);
        path.lineTo(cx + aw, top);
        path.lineTo(cx, top + s * 0.17f);
        path.close();
        c.drawPath(path, fill);
        // Cap.
        r.set(cx - w / 2, top + s * 0.24f, cx + w / 2, top + s * 0.7f);
        c.drawRoundRect(r, s * 0.1f, s * 0.1f, fill);
        // Stem.
        r.set(cx - w * 0.3f, top + s * 0.66f, cx + w * 0.3f, top + s);
        c.drawRect(r, fill);
        label(c, letter, cx, top + s * 0.47f, s * 0.38f, cut);
    }

    /** Start / Select: Menu and View on Xbox, Options and Create on PlayStation, + and − on Nintendo. */
    private void system(Canvas c, boolean start, int style, float cx, float cy, float s, int fg, int cut) {
        float rad = s * 0.48f;
        fill.setColor(fg);
        c.drawCircle(cx, cy, rad, fill);
        stroke.setColor(cut);
        stroke.setStrokeWidth(s * 0.09f);
        float k = rad * 0.5f;
        if (style == Controls.PAD_NINTENDO) {
            c.drawLine(cx - k, cy, cx + k, cy, stroke);
            if (start) c.drawLine(cx, cy - k, cx, cy + k, stroke);
        } else if (start) {
            for (int i = -1; i <= 1; i++) c.drawLine(cx - k, cy + i * k * 0.6f, cx + k, cy + i * k * 0.6f, stroke);
        } else if (style == Controls.PAD_PLAYSTATION) {
            // Create: three short upward strokes.
            for (int i = -1; i <= 1; i++) c.drawLine(cx + i * k * 0.6f, cy - k * 0.6f, cx + i * k * 0.6f, cy + k * 0.6f, stroke);
        } else {
            // View: two overlapping windows.
            stroke.setStrokeWidth(s * 0.07f);
            float q = k * 0.75f;
            c.drawRect(cx - k, cy - k * 0.85f, cx + q * 0.4f, cy + q * 0.2f, stroke);
            c.drawRect(cx - q * 0.4f, cy - q * 0.2f, cx + k, cy + k * 0.85f, stroke);
        }
    }
}
