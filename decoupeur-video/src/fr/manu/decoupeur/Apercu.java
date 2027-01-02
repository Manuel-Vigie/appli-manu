package fr.manu.decoupeur;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Aperçu de la vidéo sur une pellicule, avec la zone gardée en clair. */
final class Apercu extends View {
    interface Deplacement { void pos(float p); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF(), t = new RectF();
    private final float d;
    private Bitmap img;
    private int dl, dh;
    private float pos = 0.5f;
    Deplacement quand;

    Apercu(Context c) { super(c); d = getResources().getDisplayMetrics().density; }

    void image(Bitmap b) { img = b; invalidate(); }
    /** 0 x 0 : pas de recadrage. */
    void format(int l, int h) { dl = l; dh = h; invalidate(); }
    void position(float x) { pos = x; invalidate(); }

    @Override protected void onMeasure(int w, int h) {
        int l = MeasureSpec.getSize(w);
        setMeasuredDimension(l, Math.round(Math.min(l * 9f / 16, 300 * d) + 44 * d));
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.drawColor(0xFF121A33);
        p.setColor(0xE6FFFFFF);
        for (float x = 6 * d; x < w; x += 24 * d) {
            t.set(x, 6 * d, x + 11 * d, 15 * d); c.drawRoundRect(t, 2 * d, 2 * d, p);
            t.set(x, h - 15 * d, x + 11 * d, h - 6 * d); c.drawRoundRect(t, 2 * d, 2 * d, p);
        }
        float haut = 22 * d, bas = h - 22 * d;
        if (img == null) {
            c.save();
            c.clipRect(0, haut, w, bas);
            paysage(c, w, haut, bas);
            c.restore();
            return;
        }
        float e = Math.min(w / (float) img.getWidth(), (bas - haut) / img.getHeight());
        float l = img.getWidth() * e, k = img.getHeight() * e;
        r.set((w - l) / 2, (haut + bas - k) / 2, (w + l) / 2, (haut + bas + k) / 2);
        p.setColor(Color.WHITE);
        c.drawBitmap(img, null, r, p);
        if (dl > 0) {
            Cadre q = Cadre.calculer(img.getWidth(), img.getHeight(), dl, dh, pos);
            if (q.l > 0.995f && q.h > 0.995f) return;
            t.set(r.left + q.x * l, r.top + q.y * k, r.left + (q.x + q.l) * l, r.top + (q.y + q.h) * k);
            p.setColor(0xB3121A33);
            c.drawRect(r.left, r.top, r.right, t.top, p);
            c.drawRect(r.left, t.bottom, r.right, r.bottom, p);
            c.drawRect(r.left, t.top, t.left, t.bottom, p);
            c.drawRect(t.right, t.top, r.right, t.bottom, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * d);
            p.setColor(0xFFCB1B36);
            c.drawRect(t, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    private void paysage(Canvas c, int w, float haut, float bas) {
        float h = bas - haut;
        p.setColor(0xFF6FA3DC);
        c.drawRect(0, haut, w, bas, p);
        android.graphics.Path m = new android.graphics.Path();
        float[][] pics = {{-0.1f, 0.22f, 0.45f}, {0.3f, 0.55f, 0.85f}, {0.62f, 0.86f, 1.2f}};
        float[] y = {0.3f, 0.14f, 0.26f};
        for (int i = 0; i < 3; i++) {
            m.reset(); m.moveTo(pics[i][0] * w, bas); m.lineTo(pics[i][1] * w, haut + y[i] * h); m.lineTo(pics[i][2] * w, bas); m.close();
            p.setColor(0xFFF3F7FC); c.drawPath(m, p);
            m.reset(); m.moveTo(pics[i][1] * w, haut + y[i] * h); m.lineTo(pics[i][2] * w, bas); m.lineTo((pics[i][1] + 0.05f) * w, bas); m.close();
            p.setColor(0xFFB9CCE3); c.drawPath(m, p);
        }
        p.setColor(Color.WHITE);
        t.set(-0.3f * w, bas - 0.26f * h, 1.3f * w, bas + h);
        c.drawOval(t, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (img == null || dl == 0 || quand == null || !isEnabled()) return false;
        Cadre q = Cadre.calculer(img.getWidth(), img.getHeight(), dl, dh, 0);
        if (q.l > 0.995f) return false;
        getParent().requestDisallowInterceptTouchEvent(true);
        float x = (e.getX() - r.left) / r.width();
        pos = Math.max(0, Math.min(1, (x - q.l / 2) / (1 - q.l)));
        invalidate();
        quand.pos(pos);
        return true;
    }
}
