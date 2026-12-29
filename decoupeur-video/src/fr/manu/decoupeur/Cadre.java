package fr.manu.decoupeur;

/** Zone de l'image d'origine gardée pour remplir le format de sortie (fractions 0..1, origine en haut à gauche). */
final class Cadre {
    final float x, y, l, h;

    private Cadre(float x, float y, float l, float h) { this.x = x; this.y = y; this.l = l; this.h = h; }

    /** pos : 0 = bord gauche (ou haut), 0.5 = centre, 1 = bord droit (ou bas). */
    static Cadre calculer(int sl, int sh, int dl, int dh, float pos) {
        float as = (float) sl / sh, ad = (float) dl / dh;
        pos = Math.max(0f, Math.min(1f, pos));
        if (as > ad) { float l = ad / as; return new Cadre((1 - l) * pos, 0, l, 1); }
        float h = as / ad;
        return new Cadre(0, (1 - h) * pos, 1, h);
    }
}
