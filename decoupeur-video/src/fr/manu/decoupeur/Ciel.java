package fr.manu.decoupeur;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import java.util.Random;

/** Le haut de l'application : la montagne au crépuscule, et une étoile qui tombe à l'ouverture, comme dans l'intro des films. */
final class Ciel extends Drawable {
    private static final int ATTENTE = 500, CHUTE = 1100, LUEUR = 1300;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path c = new Path();
    private final float d;
    private final boolean anime;
    private long debut;

    Ciel(float densite, boolean anime) { d = densite; this.anime = anime; }

    /** Une crête : des hauteurs de 0 à 1, à intervalles réguliers. */
    private void crete(Canvas k, Rect b, float bas, float h, int couleur, float... y) {
        c.reset();
        c.moveTo(b.left, b.bottom);
        for (int i = 0; i < y.length; i++) c.lineTo(b.left + b.width() * i / (y.length - 1f), bas - h * y[i]);
        c.lineTo(b.right, b.bottom);
        c.close();
        p.setColor(couleur);
        k.drawPath(c, p);
    }

    @Override public void draw(Canvas k) {
        Rect b = getBounds();
        float w = b.width(), h = b.height(), sol = b.bottom;
        p.setShader(new LinearGradient(0, b.top, 0, b.bottom, new int[]{0xFF0B1638, 0xFF232B63, 0xFF6B3A78, 0xFFD8606A, 0xFFF7B267}, new float[]{0, 0.44f, 0.68f, 0.84f, 1}, Shader.TileMode.CLAMP));
        k.drawRect(b, p);
        p.setShader(null);
        Random g = new Random(7);
        for (int i = 0; i < 70; i++) {
            float x = b.left + w * g.nextFloat(), y = b.top + h * 0.62f * g.nextFloat(), t = (0.5f + 1.1f * g.nextFloat()) * d;
            p.setColor((int) (70 + 150 * g.nextFloat()) << 24 | 0xFFFFFF);
            k.drawCircle(x, y, t * 0.8f, p);
        }
        float m = Math.min(h * 0.46f, 120 * d);
        crete(k, b, sol, m, 0xFF7C4A84, .48f, .62f, .55f, .78f, .66f, .84f, .98f, .80f, .88f, .70f, .76f, .60f);
        // la neige des sommets
        p.setColor(0xE6FFF3EC);
        c.reset();
        float x6 = b.left + w * 6 / 11f, pas = w / 11f;
        c.moveTo(x6, sol - m * .98f); c.lineTo(x6 - pas * .62f, sol - m * .893f); c.lineTo(x6 - pas * .30f, sol - m * .905f); c.lineTo(x6 - pas * .05f, sol - m * .86f); c.lineTo(x6 + pas * .28f, sol - m * .90f); c.lineTo(x6 + pas * .52f, sol - m * .885f); c.close();
        k.drawPath(c, p);
        float x3 = b.left + w * 3 / 11f;
        c.reset();
        c.moveTo(x3, sol - m * .78f); c.lineTo(x3 - pas * .42f, sol - m * .683f); c.lineTo(x3 - pas * .10f, sol - m * .70f); c.lineTo(x3 + pas * .16f, sol - m * .67f); c.lineTo(x3 + pas * .55f, sol - m * .714f); c.close();
        k.drawPath(c, p);
        crete(k, b, sol, m, 0xFF43326A, .30f, .36f, .52f, .44f, .40f, .55f, .46f, .58f, .52f, .40f, .47f, .42f);
        crete(k, b, sol, m, 0xFF1D2147, .34f, .24f, .16f, .20f, .14f, .10f, .16f, .22f, .18f, .28f, .24f, .32f);
        if (debut == 0) debut = SystemClock.uptimeMillis();
        long t = SystemClock.uptimeMillis() - debut;
        float ax = b.left + w * 0.10f, ay = b.top + h * 0.04f, zx = b.left + w * 0.60f, zy = sol - m * 0.56f;
        if (!anime || t > ATTENTE + CHUTE + LUEUR) { etoile(k, zx, zy, 0.55f); return; }
        if (t >= ATTENTE) {
            float u = Math.min(1f, (t - ATTENTE) / (float) CHUTE), e = u * u * (3 - 2 * u);
            if (u < 1) {
                float q = Math.max(0, e - 0.24f);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int i = 0; i < 12; i++) {
                    float a = q + (e - q) * i / 12f, z = q + (e - q) * (i + 1) / 12f;
                    p.setStrokeWidth((0.5f + 2.4f * i / 12f) * d);
                    p.setColor((int) (200 * (i + 1) / 12f) << 24 | 0xFFF6DF);
                    k.drawLine(ax + (zx - ax) * a, ay + (zy - ay) * a, ax + (zx - ax) * z, ay + (zy - ay) * z, p);
                }
                p.setStyle(Paint.Style.FILL);
                etoile(k, ax + (zx - ax) * e, ay + (zy - ay) * e, 0.6f);
            } else etoile(k, zx, zy, 0.55f + 1.3f * (1 - (t - ATTENTE - CHUTE) / (float) LUEUR));
        }
        invalidateSelf();
    }

    private void etoile(Canvas k, float x, float y, float f) {
        float r = 34 * d * f;
        p.setColor(0xFFFFFFFF);
        p.setShader(new RadialGradient(x, y, r, new int[]{0xFFFFFFFF, 0x99FFEFC4, 0x00FFD58A}, new float[]{0, 0.16f, 1}, Shader.TileMode.CLAMP));
        k.drawCircle(x, y, r, p);
        p.setShader(null);
        p.setColor(0xCCFFF8E6);
        float l = r * 0.9f, e = 0.7f * d;
        k.drawRect(x - l, y - e / 2, x + l, y + e / 2, p);
        k.drawRect(x - e / 2, y - l, x + e / 2, y + l, p);
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
