package dev.peanuts.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import dev.nxnative.android.R;

/**
 * PEANUTS: the overlay pill's background (Hud.margins sets it on the stats block's view): a round-ended shape in the Peanuts palette, kept quiet so the game
 * stays first. A very dark peanut brown, a little lighter at the top (a sheen); a thin rim in the shell's colour (#D9A066, PeanutArt) on the inside with a soft glow
 * that fades inwards; a light line along the top edge. The rim and glow scale with the block's height, so every Size keeps the look.
 * The four colours are resources (res/values/colors.xml, nx_pill_*) an embedding app overrides with its own scheme, as it does the side panel's; the alphas stay here.
 */
final class PillBg extends Drawable {
    /** The rim's, the glow's steps' and the top line's alphas over the shell (nx_pill_rim: PeanutArt's #D9A066) and its light tone (nx_pill_sheen: #FFD6A0) */
    private static final int RIM_A = 0x4D, TOP_A = 0x4D;
    private static final int[] GLOW_A = {0x29, 0x17, 0x0A};
    /** The fill's alpha (about 72 %) over nx_pill_fill_top and nx_pill_fill_body: dark peanut brown, from a lighter top to a darker body */
    private static final int FILL_A = 0xB8;

    private final int rim, top, fillTop, fillBody;
    private final int[] glow = new int[GLOW_A.length];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int alpha = 255;

    PillBg(Context c) {
        line.setStyle(Paint.Style.STROKE);
        int shell = c.getColor(R.color.nx_pill_rim);
        rim = withAlpha(shell, RIM_A);
        for (int i = 0; i < glow.length; i++) glow[i] = withAlpha(shell, GLOW_A[i]);
        top = withAlpha(c.getColor(R.color.nx_pill_sheen), TOP_A);
        fillTop = withAlpha(c.getColor(R.color.nx_pill_fill_top), FILL_A);
        fillBody = withAlpha(c.getColor(R.color.nx_pill_fill_body), FILL_A);
    }

    /** {@code rgb}'s colour at alpha {@code a} (its own alpha dropped) */
    static int withAlpha(int rgb, int a) { return (a << 24) | (rgb & 0xFFFFFF); }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float h = b.height(), r = h / 2f, w = Math.max(1f, h * 0.035f);
        RectF o = new RectF(b);
        fill.setShader(new LinearGradient(0, b.top, 0, b.top + h * 0.58f, fillTop, fillBody, Shader.TileMode.CLAMP));
        fill.setAlpha(alpha);
        c.drawRoundRect(o, r, r, fill);
        // the glow: steps inside the rim, each fainter and further in
        line.setStrokeWidth(w * 1.6f);
        for (int i = 0; i < glow.length; i++) {
            float in = w * (1.5f + i * 1.6f);
            RectF g = new RectF(o.left + in, o.top + in, o.right - in, o.bottom - in);
            stroke(c, g, r - in, glow[i]);
        }
        // the rim
        line.setStrokeWidth(w);
        RectF rm = new RectF(o.left + w / 2f, o.top + w / 2f, o.right - w / 2f, o.bottom - w / 2f);
        stroke(c, rm, r - w / 2f, rim);
        // the sheen's line: the rim again in a light tone, on the top third only
        c.save();
        c.clipRect(o.left, o.top, o.right, o.top + h * 0.34f);
        RectF tl = new RectF(rm.left, rm.top + w, rm.right, rm.bottom + w);
        stroke(c, tl, r - w / 2f, top);
        c.restore();
    }

    private void stroke(Canvas c, RectF rect, float radius, int color) {
        line.setColor(color);
        line.setAlpha(Math.round(((color >>> 24) & 255) * alpha / 255f));
        c.drawRoundRect(rect, Math.max(0f, radius), Math.max(0f, radius), line);
    }

    @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter f) { fill.setColorFilter(f); line.setColorFilter(f); invalidateSelf(); }
    @SuppressWarnings("deprecation")
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
