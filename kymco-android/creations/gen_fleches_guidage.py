#!/usr/bin/env python3
"""Dessine les flèches du guidage GPS pour l'écran du scooter (V35).

Chaque image fait 265 x 265 pixels (taille des vues de virage de l'appli d'origine, CAPTURE_JUNCTION_VIEW_SIZE).
V39 : comme la flèche de l'appli d'origine (photo du 21/12/2026), flèche bleue sur fond transparent, routes voisines
en blanc très léger : PNG RGBA <nom>.png. Une copie JPEG <nom>.jpg (fond gris foncé de la page navigation) sert de
secours si le scooter refusait le PNG. Sortie : app/src/main/assets/guidage/

Lancer depuis kymco-android/ :  python3 creations/gen_fleches_guidage.py
Dépendances : cairocffi, Pillow.
"""
import io
import math
import os

import cairocffi as cairo
from PIL import Image

T = 265
SORTIE = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "guidage")

BLANC = (0.12, 0.64, 0.96)  # la flèche : bleu de l'appli d'origine (le nom est resté)
GRIS = (1, 1, 1, 0.22)  # routes voisines : blanc très transparent
FOND_JPEG = (0.20, 0.21, 0.25)  # fond de la page navigation, pour la copie JPEG
LARGE = 30  # épaisseur de la flèche
ROUTE = 22  # épaisseur des routes voisines


def toile():
    s = cairo.ImageSurface(cairo.FORMAT_ARGB32, T, T)  # fond transparent
    c = cairo.Context(s)
    c.set_line_cap(cairo.LINE_CAP_ROUND)
    c.set_line_join(cairo.LINE_JOIN_ROUND)
    return s, c


def couleur(c, col):
    if len(col) == 4:
        c.set_source_rgba(*col)
    else:
        c.set_source_rgb(*col)


def trait(c, pts, col, largeur):
    couleur(c, col)
    c.set_line_width(largeur)
    c.move_to(*pts[0])
    for p in pts[1:]:
        c.line_to(*p)
    c.stroke()


def pointe(c, bout, angle, taille=62):
    """Tête de flèche pleine, pointe en `bout`, dirigée selon `angle` (radians, 0 = vers la droite, y vers le bas)."""
    x, y = bout
    ax, ay = math.cos(angle), math.sin(angle)
    px, py = -ay, ax
    base = (x - ax * taille, y - ay * taille)
    c.set_source_rgb(*BLANC)
    c.move_to(x + ax * 4, y + ay * 4)
    c.line_to(base[0] + px * taille * 0.62, base[1] + py * taille * 0.62)
    c.line_to(base[0] - px * taille * 0.62, base[1] - py * taille * 0.62)
    c.close_path()
    c.fill()
    return base


def fleche(c, pts):
    """Trait blanc qui suit `pts` et se termine par une pointe dans la direction du dernier segment."""
    (x1, y1), (x2, y2) = pts[-2], pts[-1]
    angle = math.atan2(y2 - y1, x2 - x1)
    base = pointe(c, pts[-1], angle)
    trait(c, pts[:-1] + [base], BLANC, LARGE)


def arc_fleche(c, cx, cy, r, a0, a1, sens_horaire):
    """Arc blanc de a0 à a1 puis pointe tangente."""
    c.set_source_rgb(*BLANC)
    c.set_line_width(LARGE)
    # On arrête l'arc un peu avant la fin pour laisser la place à la pointe.
    recul = 50 / r
    fin = a1 - recul if not sens_horaire else a1 + recul
    if sens_horaire:
        c.arc_negative(cx, cy, r, a0, fin)
    else:
        c.arc(cx, cy, r, a0, fin)
    c.stroke()
    bx, by = cx + r * math.cos(a1), cy + r * math.sin(a1)
    tangente = a1 + (math.pi / 2 if not sens_horaire else -math.pi / 2)
    pointe(c, (bx, by), tangente)


def enregistrer(s, nom):
    os.makedirs(SORTIE, exist_ok=True)
    tampon = io.BytesIO()
    s.write_to_png(tampon)
    im = Image.open(io.BytesIO(tampon.getvalue())).convert("RGBA")
    png = os.path.join(SORTIE, nom + ".png")
    im.save(png, "PNG", optimize=False)
    fond = Image.new("RGBA", im.size, tuple(int(v * 255) for v in FOND_JPEG) + (255,))
    jpg = os.path.join(SORTIE, nom + ".jpg")
    Image.alpha_composite(fond, im).convert("RGB").save(jpg, "JPEG", quality=90, progressive=False, optimize=False, subsampling=0)
    print(nom, os.path.getsize(png), "octets (png)", os.path.getsize(jpg), "octets (jpg)")


BAS = (132, 250)  # départ en bas, au milieu


def tout_droit():
    s, c = toile()
    fleche(c, [BAS, (132, 18)])
    return s


def virage(sens, angle_deg, nom_routes=True):
    """Départ vers le haut puis virage : sens +1 droite, -1 gauche ; angle 45 léger, 90 franc, 135 serré."""
    s, c = toile()
    if angle_deg >= 135:
        # Virage serré : le tronc est décalé du côté opposé pour laisser la place à la flèche qui redescend.
        x = 132 - sens * 40
        coude = (x, 88)
        long = 150
    else:
        x = 132
        coude = (x, 140)
        long = 112
    if nom_routes:
        trait(c, [coude, (x, 12)], GRIS, ROUTE)  # la route qui continue tout droit
    a = math.radians(-90 + sens * angle_deg)
    bout = (coude[0] + long * math.cos(a), coude[1] + long * math.sin(a))
    fleche(c, [(x, 250), coude, bout])
    return s


def demi_tour():
    s, c = toile()
    # Monte à droite, tourne par la gauche (on roule à droite), redescend à gauche.
    cx, cy, r = 132, 105, 52
    trait(c, [(cx + r, 250), (cx + r, cy)], BLANC, LARGE)
    c.set_source_rgb(*BLANC)
    c.set_line_width(LARGE)
    c.arc_negative(cx, cy, r, 0, math.pi)
    c.stroke()
    fleche(c, [(cx - r, cy), (cx - r, 205)])
    return s


def rond_point(sortie):
    """Anneau au centre ; entrée par le bas ; on tourne dans le sens inverse des aiguilles d'une montre (vu du dessus)."""
    s, c = toile()
    cx, cy, r = 132, 118, 48
    # Routes de sortie possibles en gris : droite, haut, gauche.
    for a in (0, -math.pi / 2, math.pi):
        trait(c, [(cx + r * math.cos(a), cy + r * math.sin(a)), (cx + 120 * math.cos(a), cy + 120 * math.sin(a))], GRIS, ROUTE)
    couleur(c, GRIS)
    c.set_line_width(ROUTE)
    c.arc(cx, cy, r, 0, 2 * math.pi)
    c.stroke()
    if sortie is None:
        # Sans numéro : l'anneau entier en blanc (la voix de Google donne la sortie).
        trait(c, [BAS, (cx, cy + r)], BLANC, LARGE)
        c.set_source_rgb(*BLANC)
        c.set_line_width(LARGE)
        c.arc(cx, cy, r, 0, 2 * math.pi)
        c.stroke()
        return s
    entree_x = cx + (14 if sortie == 4 else 0)
    trait(c, [(entree_x, 250), (entree_x, cy + r - 4)], BLANC, LARGE)
    # Angle de la sortie sur l'anneau ; le parcours part du bas (pi/2) et tourne vers la droite d'abord.
    angle_sortie = {1: 0.0, 2: -math.pi / 2, 3: -math.pi}.get(sortie, -math.pi * 1.25)
    depart_arc = math.pi / 2 - (14 / r if sortie == 4 else 0)
    c.set_source_rgb(*BLANC)
    c.set_line_width(LARGE)
    c.arc_negative(cx, cy, r, depart_arc, angle_sortie)
    c.stroke()
    depart = (cx + r * math.cos(angle_sortie), cy + r * math.sin(angle_sortie))
    if sortie == 4:
        # Quatrième sortie (ou plus) : on ressort presque par où on est venu, en bas à gauche.
        fleche(c, [depart, (cx - 78, 250)])
    else:
        bout = (cx + 118 * math.cos(angle_sortie), cy + 118 * math.sin(angle_sortie))
        fleche(c, [depart, bout])
    return s


def sortie_autoroute(sens):
    s, c = toile()
    # Voie principale en gris, bretelle blanche qui part en biais.
    x = 132 - sens * 30
    trait(c, [(x, 255), (x, 10)], GRIS, ROUTE)
    fleche(c, [(x, 250), (x, 150), (x + sens * 95, 40)])
    return s


def arrivee():
    s, c = toile()
    # Drapeau à damier sur un mât (blanc, comme un vrai drapeau ; les cases « noires » restent transparentes).
    c.set_source_rgb(1, 1, 1)
    c.set_line_width(14)
    c.move_to(80, 240)
    c.line_to(80, 30)
    c.stroke()
    x0, y0, l, h, n, m = 87, 32, 120, 84, 6, 4
    for i in range(n):
        for j in range(m):
            if (i + j) % 2 == 0:
                c.rectangle(x0 + i * l / n, y0 + j * h / m, l / n, h / m)
    c.fill()
    c.set_line_width(4)
    c.rectangle(x0, y0, l, h)
    c.stroke()
    return s


DESSINS = {
    "tout_droit": tout_droit,
    "droite": lambda: virage(+1, 90),
    "gauche": lambda: virage(-1, 90),
    "legerement_droite": lambda: virage(+1, 45),
    "legerement_gauche": lambda: virage(-1, 45),
    "franchement_droite": lambda: virage(+1, 135),
    "franchement_gauche": lambda: virage(-1, 135),
    "demi_tour": demi_tour,
    "rond_point": lambda: rond_point(None),
    "rond_point_1": lambda: rond_point(1),
    "rond_point_2": lambda: rond_point(2),
    "rond_point_3": lambda: rond_point(3),
    "rond_point_4": lambda: rond_point(4),
    "sortie_droite": lambda: sortie_autoroute(+1),
    "sortie_gauche": lambda: sortie_autoroute(-1),
    "arrivee": arrivee,
}

if __name__ == "__main__":
    for nom, f in DESSINS.items():
        enregistrer(f(), nom)
