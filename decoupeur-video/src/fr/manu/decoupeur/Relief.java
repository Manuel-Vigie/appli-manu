package fr.manu.decoupeur;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.widget.TextView;

/** Le relief de l'application : des boutons en 3D qui s'enfoncent sous le doigt, et des billes numérotées. */
final class Relief extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float d, rayon, levre, ombre;
    private final int face, tranche;
    private final boolean fixe;
    private boolean appui;

    /** levre : l'épaisseur visible sous le bouton. fixe : il ne bouge pas quand on appuie. */
    Relief(float densite, int face, int tranche, float levre, float rayon, boolean fixe) {
        d = densite;
        this.face = face;
        this.tranche = tranche;
        this.levre = levre * d;
        this.rayon = rayon * d;
        this.fixe = fixe;
        ombre = fixe ? 0 : 3 * d;
    }

    static int melange(int a, int b, float q) {
        int o = 0xFF;
        for (int s = 16; s >= 0; s -= 8) o = o << 8 | Math.round(((a >> s) & 255) * (1 - q) + ((b >> s) & 255) * q);
        return o;
    }

    static boolean claire(int c) { return 0.3f * ((c >> 16) & 255) + 0.59f * ((c >> 8) & 255) + 0.11f * (c & 255) > 170; }

    /** De combien le bouton est enfoncé. */
    float enfonce() { return appui ? levre - d : 0; }
    float dessous() { return levre + ombre; }

    @Override public boolean isStateful() { return !fixe; }

    @Override protected boolean onStateChange(int[] etats) {
        boolean a = false;
        for (int e : etats) if (e == android.R.attr.state_pressed) a = true;
        if (fixe || a == appui) return false;
        appui = a;
        invalidateSelf();
        return true;
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float bas = b.bottom - ombre, y = enfonce();
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        if (ombre > 0) {
            p.setColor(0x1A0B1638);
            r.set(b.left + d, b.top + levre + 2 * d, b.right - d, b.bottom);
            c.drawRoundRect(r, rayon, rayon, p);
            p.setColor(0x2E0B1638);
            r.set(b.left + 2 * d, b.top + levre + 2 * d, b.right - 2 * d, b.bottom - 1.4f * d);
            c.drawRoundRect(r, rayon, rayon, p);
        }
        p.setColor(tranche);
        r.set(b.left, b.top + levre, b.right, bas);
        c.drawRoundRect(r, rayon, rayon, p);
        r.set(b.left, b.top + y, b.right, bas - levre + y);
        boolean cl = claire(face);
        p.setColor(0xFFFFFFFF);
        p.setShader(new LinearGradient(0, r.top, 0, r.bottom, cl ? 0xFFFFFFFF : melange(face, 0xFFFFFFFF, 0.20f), cl ? melange(face, 0xFFC9D4E6, 0.38f) : face, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rayon, rayon, p);
        // un filet de lumière sur l'arête du haut
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.3f * d);
        r.inset(0.9f * d, 0.9f * d);
        p.setShader(new LinearGradient(0, r.top, 0, r.top + Math.min(r.height(), 26 * d), cl ? 0xFFFFFFFF : 0x99FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rayon - d, rayon - d, p);
        if (cl) {
            p.setShader(null);
            p.setStrokeWidth(d);
            p.setColor(melange(tranche, 0xFFFFFFFF, 0.25f));
            r.inset(-0.4f * d, -0.4f * d);
            c.drawRoundRect(r, rayon, rayon, p);
        }
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    /** Un bouton en 3D. Le texte descend avec lui quand on appuie. */
    static final class Bouton extends TextView {
        private final Relief f;

        Bouton(Context c, int face, int couleur, float levre, float rayon) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            f = new Relief(d, face, claire(face) ? melange(0xFFB4C0D4, couleur, 0.34f) : melange(face, 0xFF000000, 0.36f), levre, rayon, false);
            setBackground(f);
            setClickable(true);
            setFocusable(true);
        }

        /** Marges intérieures, sans compter l'épaisseur du bouton. */
        void marges(int g, int h, int dr, int b) { setPadding(g, h, dr, b + Math.round(f.dessous())); }

        @Override protected void onDraw(Canvas c) {
            c.save();
            c.translate(0, f.enfonce());
            super.onDraw(c);
            c.restore();
        }

        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
        @Override public boolean performClick() { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); return super.performClick(); }
        @Override public CharSequence getAccessibilityClassName() { return "android.widget.Button"; }
    }

    /** Une bille brillante, pour le numéro d'une étape. */
    static final class Bille extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int couleur;
        private final float d;
        Bille(float densite, int couleur) { d = densite; this.couleur = couleur; }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float x = b.exactCenterX(), y = b.exactCenterY() - d, t = Math.min(b.width(), b.height()) / 2f - 2 * d;
            p.setShader(null);
            p.setColor(0x330B1638);
            c.drawCircle(x, y + 2.4f * d, t, p);
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(x - t * 0.35f, y - t * 0.45f, t * 1.7f, new int[]{melange(couleur, 0xFFFFFFFF, 0.38f), couleur, melange(couleur, 0xFF000000, 0.34f)}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, t, p);
            p.setShader(new LinearGradient(0, y - t, 0, y, 0x8CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawOval(new RectF(x - t * 0.66f, y - t * 0.92f, x + t * 0.66f, y - t * 0.10f), p);
            p.setShader(null);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
