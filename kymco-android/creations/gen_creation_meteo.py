#!/usr/bin/env python3
"""Page météo « Kymco CV3 » : fond, 9 scènes (dessin + mot français), chiffres.

Tout est dessiné ici (rien d'emprunté à Kymco/Noodoe). Polices libres : Anton, Fira Sans (licence OFL).
Sortie : <dossier>/paquet/ (fichiers nommés par MD5, prêts pour l'envoi), <dossier>/maquette_4.png, maquette_9.png.
Usage : python3 gen_creation_meteo.py [dossier_de_sortie]
Page légère (≈ 100 Ko, comme celle d'origine qui pèse 97 Ko) : la page riche de 464 Ko a été refusée par le scooter (« plus de mémoire »).
Rien n'est envoyé au scooter par ce script.
"""
import hashlib, json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

LEGER = os.environ.get("LEGER", "1") == "1"   # page légère par défaut (LEGER=0 : version riche, 464 Ko, trop lourde pour le scooter)
S = 480          # écran du scooter : 480 x 480 (affichage rond)
SS = 4           # sur-échantillonnage pour lisser les formes
OUT = sys.argv[1] if len(sys.argv) > 1 else "sortie"
FONT_DIRS = ["/usr/share/fonts/truetype/google-fonts/ofl/anton", "/usr/share/fonts/truetype/google-fonts/ofl/firasans"]


def police(nom, taille):
    for d in FONT_DIRS:
        p = os.path.join(d, nom)
        if os.path.exists(p):
            return ImageFont.truetype(p, taille)
    raise SystemExit("Police introuvable : " + nom)


def hexa(c):
    c = c.lstrip("#")
    return tuple(int(c[i:i + 2], 16) for i in (0, 2, 4))


def vgrad(c0, c1, y0, y1):
    """Image RGB S x S, dégradé vertical de c0 (en y0) à c1 (en y1)."""
    y = np.clip((np.arange(S) - y0) / max(1.0, (y1 - y0)), 0, 1)[:, None, None]
    a, b = np.array(hexa(c0), float), np.array(hexa(c1), float)
    img = (a + (b - a) * y) * np.ones((1, S, 1))
    return Image.fromarray(img.astype("uint8"), "RGB")


def glow(couleur, cx, cy, rayon, force):
    """Halo doux (RGBA S x S)."""
    yy, xx = np.mgrid[0:S, 0:S]
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / rayon
    a = np.clip(1 - d, 0, 1) ** 2 * force * 255
    img = np.zeros((S, S, 4), "uint8")
    img[..., :3] = hexa(couleur)
    img[..., 3] = a.astype("uint8")
    return Image.fromarray(img, "RGBA")


class Scene:
    """Calque RGBA final ; chaque forme est dessinée en grand puis réduite (bords lisses)."""

    def __init__(self):
        self.img = Image.new("RGBA", (S, S), (0, 0, 0, 0))

    def forme(self, dessin, c0, c1, y0, y1, ombre=0.0, alpha=1.0):
        m = Image.new("L", (S * SS, S * SS), 0)
        dessin(ImageDraw.Draw(m), SS)
        m = m.resize((S, S), Image.LANCZOS)
        if ombre:
            o = m.filter(ImageFilter.GaussianBlur(7)).point(lambda v: int(v * ombre))
            ombre_img = Image.new("RGBA", (S, S), (6, 10, 24, 0))
            ombre_img.putalpha(o.transform((S, S), Image.AFFINE, (1, 0, 0, 0, 1, -7)))
            self.img.alpha_composite(ombre_img)
        if alpha != 1.0:
            m = m.point(lambda v: int(v * alpha))
        col = vgrad(c0, c1, y0, y1).convert("RGBA")
        col.putalpha(m)
        self.img.alpha_composite(col)


# ---------- formes (coordonnées en pixels de l'écran 480 x 480) ----------
def disque(cx, cy, r):
    return lambda d, k: d.ellipse([(cx - r) * k, (cy - r) * k, (cx + r) * k, (cy + r) * k], fill=255)


def trait(d, k, x0, y0, x1, y1, larg):
    d.line([x0 * k, y0 * k, x1 * k, y1 * k], fill=255, width=int(larg * k))
    for x, y in ((x0, y0), (x1, y1)):
        r = larg / 2
        d.ellipse([(x - r) * k, (y - r) * k, (x + r) * k, (y + r) * k], fill=255)


def nuage(cx, cy, w):
    u = w / 100.0

    def f(d, k):
        d.rounded_rectangle([(cx - 50 * u) * k, (cy - 6 * u) * k, (cx + 50 * u) * k, (cy + 16 * u) * k], radius=11 * u * k, fill=255)
        for dx, dy, r in ((-24, -6, 16), (4, -16, 26), (30, -4, 17)):
            disque(cx + dx * u, cy + dy * u, r * u)(d, k)
    return f, cy - 42 * u, cy + 16 * u


def rayons(cx, cy, r, n=8, debut=14, fin=32, larg=9):
    def f(d, k):
        for i in range(n):
            a = math.radians(i * 360 / n + 22.5)
            trait(d, k, cx + math.cos(a) * (r + debut), cy + math.sin(a) * (r + debut),
                  cx + math.cos(a) * (r + fin), cy + math.sin(a) * (r + fin), larg)
    return f


def gouttes(points, long, larg=8):
    def f(d, k):
        for x, y in points:
            trait(d, k, x, y, x - long * 0.36, y + long, larg)
    return f


def flocon(cx, cy, r):
    def f(d, k):
        for i in range(3):
            a = math.radians(i * 60 + 90)
            trait(d, k, cx - math.cos(a) * r, cy - math.sin(a) * r, cx + math.cos(a) * r, cy + math.sin(a) * r, 4.2)
    return f


def barre(cx, cy, w, h=10):
    return lambda d, k: d.rounded_rectangle([(cx - w / 2) * k, (cy - h / 2) * k, (cx + w / 2) * k, (cy + h / 2) * k], radius=h / 2 * k, fill=255)


def eclair(dx=0, dy=0):
    pts = [(250, 158), (221, 206), (241, 206), (226, 252), (270, 193), (249, 193), (264, 158)]
    return lambda d, k: d.polygon([((240 + (x - 240 + dx) * 0.82) * k, (150 + (y - 156 + dy) * 0.82) * k) for x, y in pts], fill=255)


# ---------- couleurs ----------
SOLEIL = ("#FFE27A", "#FF9F1C")
RAYON = ("#FFC93C", "#FFB02E")
NUAGE_CLAIR = ("#FAFCFF", "#B9C7DB")
NUAGE_GRIS = ("#CDD7E6", "#8493AD")
NUAGE_SOMBRE = ("#9AA8C0", "#566279")
GOUTTE = ("#7CC4FF", "#2F86EA")
BRUME = ("#CBD5E2", "#CBD5E2")
NEIGE = ("#FFFFFF", "#CBE8FF")

MOTS = ["CIEL DÉGAGÉ", "PEU NUAGEUX", "NUAGEUX", "PLUIE FAIBLE", "PLUIE", "TRÈS NUAGEUX", "ORAGE", "BROUILLARD", "NEIGE"]
# ordre = codes de ciel envoyés au scooter (commande 09) : 0 clair, 1 peu nuageux, 2 nuageux, 3 pluie faible,
# 4 pluie, 5 très nuageux, 6 orage, 7 brouillard, 8 neige
HALOS = ["#FFB02E", "#FFB02E", "#9FB4D0", "#4C8DFF", "#4C8DFF", "#9FB4D0", "#5B7CFF", "#9FB4D0", "#BFE6FF"]

CY_ICONE = 140                       # centre du dessin tel qu'il est tracé (il est ensuite réduit et remonté)
ICONE_ECHELLE, ICONE_CY = 0.80, 104
CY_TEMP, CY_MOT, CY_PREV = 232, 318, 402   # chiffres, mot du ciel, bande des 3 prévisions (dessinée par le scooter)


def mot_image(texte, largeur_max=310, hauteur=40):
    k = 3
    taille = 34
    while True:
        f = police("FiraSans-SemiBold.ttf", taille * k)
        esp = 4 * k
        larg = sum(f.getlength(c) for c in texte) + esp * (len(texte) - 1)
        if larg / k <= largeur_max or taille <= 20:
            break
        taille -= 1
    im = Image.new("L", (int(larg) + 20 * k, 70 * k), 0)
    d = ImageDraw.Draw(im)
    x = 10 * k
    for c in texte:
        d.text((x, 10 * k), c, font=f, fill=255)
        x += f.getlength(c) + esp
    bb = im.getbbox()
    im = im.crop((bb[0], 0, bb[2], 70 * k))
    return im.resize((im.width // k, im.height // k), Image.LANCZOS)


def dessiner_icone(n):
    """Le dessin seul (sans halo ni mot), tracé autour de (240, 140)."""
    sc = Scene()
    cx, cy = 240, CY_ICONE

    def nu(cx_, cy_, w, coul, ombre=0.35):
        f, y0, y1 = nuage(cx_, cy_, w)
        sc.forme(f, coul[0], coul[1], y0, y1, ombre=ombre)

    if n == 0:
        sc.forme(rayons(cx, cy, 50), *RAYON, 0, S)
        sc.forme(disque(cx, cy, 50), *SOLEIL, cy - 50, cy + 50, ombre=0.3)
    elif n in (1, 5):
        sx, sy, sr = (205, 112, 36) if n == 1 else (200, 104, 38)
        sc.forme(rayons(sx, sy, sr, debut=10, fin=24, larg=8), *RAYON, 0, S)
        sc.forme(disque(sx, sy, sr), *SOLEIL, sy - sr, sy + sr, ombre=0.3)
        if n == 1:
            nu(262, 170, 150, NUAGE_CLAIR)
        else:
            nu(250, 152, 196, NUAGE_CLAIR)
    elif n == 2:
        nu(205, 128, 130, NUAGE_GRIS)
        nu(262, 162, 172, NUAGE_CLAIR)
    elif n == 3:
        nu(240, 125, 172, NUAGE_CLAIR)
        sc.forme(gouttes([(205, 182), (240, 188), (275, 182)], 20), *GOUTTE, 175, 215)
    elif n == 4:
        nu(240, 116, 184, NUAGE_GRIS)
        sc.forme(gouttes([(188, 170), (214, 180), (240, 170), (266, 180), (292, 170)], 34), *GOUTTE, 165, 220)
    elif n == 6:
        nu(240, 100, 184, NUAGE_SOMBRE)
        sc.forme(gouttes([(188, 160), (296, 160)], 26), *GOUTTE, 150, 200)
        sc.forme(eclair(), "#FFF0A0", "#FFB300", 150, 222, ombre=0.3)
    elif n == 7:
        nu(240, 104, 172, NUAGE_GRIS)
        for i, (w, dx) in enumerate(((150, 0), (104, -22), (128, 16))):
            sc.forme(barre(240 + dx, 166 + i * 20, w), *BRUME, 0, S, alpha=1 - 0.2 * i)
    elif n == 8:
        nu(240, 104, 172, NUAGE_GRIS)
        for x, y in ((198, 166), (240, 176), (282, 166), (219, 204), (261, 204)):
            sc.forme(flocon(x, y, 13), *NEIGE, 0, S)
    return sc.img


def dessiner_scene(n, icone):
    """Une image 480 x 480 par situation : halo + dessin réduit + mot en français."""
    sc = Scene()
    if not LEGER:
        sc.img.alpha_composite(glow(HALOS[n], 240, ICONE_CY + 4, 175, 0.30))
    t = round(S * ICONE_ECHELLE)
    petit = icone.resize((t, t), Image.LANCZOS)
    cal = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    cal.paste(petit, (round(240 - 240 * ICONE_ECHELLE), round(ICONE_CY - CY_ICONE * ICONE_ECHELLE)))
    sc.img.alpha_composite(cal)
    mi = mot_image(MOTS[n])
    ombre = Image.new("RGBA", (S, S), (6, 10, 24, 0))
    pos = (240 - mi.width // 2, CY_MOT - mi.height // 2)
    sh = Image.new("L", (S, S), 0)
    sh.paste(mi.point(lambda v: int(v * 0.6)), (pos[0], pos[1] + 2))
    ombre.putalpha(sh.filter(ImageFilter.GaussianBlur(3)))
    if not LEGER:
        sc.img.alpha_composite(ombre)
    txt = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    col = Image.new("RGBA", mi.size, hexa("#EEF3FA") + (255,))
    col.putalpha(mi)
    txt.paste(col, pos)
    sc.img.alpha_composite(txt)
    return sc.img


def dessiner_fond():
    yy, xx = np.mgrid[0:S, 0:S]
    d = np.sqrt((xx - 240) ** 2 + (yy - 215) ** 2) / 260.0
    t = np.clip(d, 0, 1)[..., None]
    c0, c1 = np.array(hexa("#25385F"), float), np.array(hexa("#080C18"), float)
    img = Image.fromarray((c0 + (c1 - c0) * t).astype("uint8"), "RGB")
    sup = Image.new("RGBA", (S * SS, S * SS), (0, 0, 0, 0))
    dr = ImageDraw.Draw(sup)
    k = SS
    dr.ellipse([(240 - 232) * k, (240 - 232) * k, (240 + 232) * k, (240 + 232) * k], outline=(120, 150, 200, 110), width=int(2 * k))
    for i in range(72):
        a = math.radians(i * 5)
        long = 12 if i % 6 == 0 else 6
        r0, r1 = 222 - long, 222
        dr.line([(240 + math.cos(a) * r0) * k, (240 + math.sin(a) * r0) * k, (240 + math.cos(a) * r1) * k, (240 + math.sin(a) * r1) * k],
                fill=(150, 175, 215, 150 if i % 6 == 0 else 70), width=int((2.5 if i % 6 == 0 else 1.5) * k))
    sup = sup.resize((S, S), Image.LANCZOS)
    img = img.convert("RGBA")
    img.alpha_composite(sup)
    masque = Image.new("L", (S * SS, S * SS), 0)
    ImageDraw.Draw(masque).ellipse([0, 0, S * SS - 1, S * SS - 1], fill=255)
    img.putalpha(masque.resize((S, S), Image.LANCZOS))
    noir = Image.new("RGB", (S, S), (0, 0, 0))
    noir.paste(img.convert("RGB"), (0, 0), img.getchannel("A"))
    return noir


def dessiner_chiffres(hauteur=96):
    """11 images de même hauteur : 0 à 9, puis « ° » (comme dans l'exemple d'origine)."""
    k = 3
    taille = 100
    while True:
        f = police("Anton-Regular.ttf", taille * k)
        bb = f.getbbox("0")
        if (bb[3] - bb[1]) / k >= hauteur or taille > 400:
            break
        taille += 2
    haut = min(f.getbbox(c)[1] for c in "0123456789")
    bas = max(f.getbbox(c)[3] for c in "0123456789")
    H = (bas - haut) // k + 2 * 8
    images = []
    for c in "0123456789°":
        larg = int(f.getlength(c) / k) + 2 * 8
        m = Image.new("L", (larg * k, H * k), 0)
        ImageDraw.Draw(m).text((8 * k, (8 * k) - haut), c, font=f, fill=255)
        m = m.resize((larg, H), Image.LANCZOS)
        im = Image.new("RGBA", (larg, H), (6, 10, 24, 0))
        if not LEGER:
            ombre = m.filter(ImageFilter.GaussianBlur(4)).point(lambda v: int(v * 0.55))
            im.putalpha(ombre)
        col = Image.new("RGBA", (larg, H), hexa("#FFC93C" if c == "°" else "#FFFFFF") + (255,))
        col.putalpha(m)
        im.alpha_composite(col)
        images.append(im)
    return images


def ecrire(chemin_dossier, nom_base, contenu_ou_image, ext, **kw):
    """Enregistre un fichier puis le renomme par son MD5 ; renvoie le nom final."""
    tmp = os.path.join(chemin_dossier, "_tmp." + ext)
    if isinstance(contenu_ou_image, bytes):
        open(tmp, "wb").write(contenu_ou_image)
    else:
        contenu_ou_image.save(tmp, **kw)
    md5 = hashlib.md5(open(tmp, "rb").read()).hexdigest()
    final = md5 + "." + ext
    os.replace(tmp, os.path.join(chemin_dossier, final))
    return final


def assembler(fond, scenes, chiffres, dossier, centre=(240, 240)):
    os.makedirs(dossier, exist_ok=True)
    for f in os.listdir(dossier):
        os.remove(os.path.join(dossier, f))
    n_fond = ecrire(dossier, "fond", fond, "jpg", **({"quality": 76, "subsampling": 2} if LEGER else {"quality": 92, "subsampling": 0}))
    n_scenes = [ecrire(dossier, "scene", s, "png") for s in scenes]
    n_chiffres = [ecrire(dossier, "chiffre", c, "png") for c in chiffres]
    cfg = {
        "files": [n_fond] + n_scenes + n_chiffres,
        "configuration": {"widgets": [
            {"name": "BackgroundWidget", "images": [n_fond], "imageType": "single"},
            {"name": "ConditionTextWidget", "images": n_scenes, "centerX": centre[0], "centerY": centre[1]},
            {"name": "TemperatureWidget", "images": n_chiffres, "centerX": 240, "centerY": CY_TEMP},
            # 3 prévisions dessinées par le scooter (icônes intégrées, type 6, teinte blanche).
            # « type » = bottom si centerY > 240, sinon top (règle de l'appli d'origine).
            {"name": "ForecastWidget", "type": "bottom" if CY_PREV > 240 else "top", "weatherIconType": 6,
             "weatherIconColor": "#ffffff", "centerX": 240, "centerY": CY_PREV},
        ]},
    }
    n_cfg = ecrire(dossier, "creation", json.dumps(cfg, ensure_ascii=False, separators=(",", ":")).encode("utf-8"), "cfg")
    return cfg, n_cfg


def verifier(cfg, n_cfg, dossier):
    """Contrôles de forme (d'après l'exemple d'origine lu) : rien n'est envoyé."""
    erreurs = []
    noms = os.listdir(dossier)
    for n in noms:
        base, ext = n.rsplit(".", 1)
        if hashlib.md5(open(os.path.join(dossier, n), "rb").read()).hexdigest() != base or len(base) != 32:
            erreurs.append("nom ≠ MD5 : " + n)
    if sorted(noms) != sorted(cfg["files"] + [n_cfg]):
        erreurs.append("liste « files » ≠ fichiers du dossier")
    attendu = {"BackgroundWidget": {"name", "images", "imageType"}, "ConditionTextWidget": {"name", "images", "centerX", "centerY"},
               "TemperatureWidget": {"name", "images", "centerX", "centerY"},
               "ForecastWidget": {"name", "type", "weatherIconType", "weatherIconColor", "centerX", "centerY"}}
    for w in cfg["configuration"]["widgets"]:
        if set(w) != attendu[w["name"]]:
            erreurs.append("clés inattendues : " + w["name"])
        if w["name"] == "ForecastWidget" and w["type"] != ("bottom" if w["centerY"] > 240 else "top"):
            erreurs.append("ForecastWidget : type ≠ position")
        for im in w.get("images", []):
            if im not in cfg["files"]:
                erreurs.append("image absente de files : " + im)
    w = {x["name"]: x for x in cfg["configuration"]["widgets"]}
    if len(w["ConditionTextWidget"]["images"]) != 9 or len(w["TemperatureWidget"]["images"]) != 11:
        erreurs.append("il faut 9 scènes et 11 chiffres")
    fond = Image.open(os.path.join(dossier, w["BackgroundWidget"]["images"][0]))
    if fond.size != (480, 480) or fond.format != "JPEG":
        erreurs.append("le fond doit être un JPG 480 x 480")
    for n in w["ConditionTextWidget"]["images"] + w["TemperatureWidget"]["images"]:
        im = Image.open(os.path.join(dossier, n))
        if im.format != "PNG" or im.mode != "RGBA":
            erreurs.append("PNG RGBA attendu : " + n)
    total = sum(os.path.getsize(os.path.join(dossier, n)) for n in noms)
    return erreurs, total, noms


# ---------- maquette : ce que montrerait l'écran rond du scooter ----------
def silhouette(icone, hauteur=46):
    """Icône blanche réduite (approximation de ce que le scooter dessine pour ses prévisions)."""
    bb = icone.getbbox()
    im = icone.crop(bb)
    k = hauteur / max(im.height, im.width * 0.9)
    im = im.resize((max(1, round(im.width * k)), max(1, round(im.height * k))), Image.LANCZOS)
    blanc = Image.new("RGBA", im.size, (255, 255, 255, 0))
    blanc.putalpha(im.getchannel("A").point(lambda v: min(255, int(v * 1.0))))
    return blanc


def bande(icones, previsions):
    """Les 3 prévisions du scooter : APPROXIMATION (le vrai dessin est celui du scooter)."""
    cal = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(cal)
    f1 = police("FiraSans-Medium.ttf", 13)
    f2 = police("FiraSans-Medium.ttf", 23)
    et = "3H FORECAST"
    larg = sum(d.textlength(c, font=f1) + 1.5 for c in et) - 1.5
    x = 240 - larg / 2
    for c in et:
        d.text((x, CY_PREV - 49), c, font=f1, fill=(255, 255, 255, 215))
        x += d.textlength(c, font=f1) + 1.5
    for i, (ciel, temp) in enumerate(previsions):
        cx = 240 + (i - 1) * 74
        cy = CY_PREV - (6 if i == 1 else 14)
        ic = silhouette(icones[ciel])
        cal.alpha_composite(ic, (round(cx - ic.width / 2), round(cy - ic.height / 2)))
        t = f"{temp}°"
        d.text((cx - d.textlength(t, font=f2) / 2, cy + 26), t, font=f2, fill=(255, 255, 255, 255))
    return cal


def rendu(fond, scenes, chiffres, icones, ciel, temp, previsions):
    im = fond.convert("RGBA")
    im.alpha_composite(scenes[ciel])
    suite = [chiffres[int(c)] for c in str(temp)] + [chiffres[10]]
    larg = sum(i.width for i in suite)
    x = 240 - larg // 2
    y = CY_TEMP - suite[0].height // 2
    for i in suite:
        im.alpha_composite(i, (x, y))
        x += i.width
    im.alpha_composite(bande(icones, previsions))
    masque = Image.new("L", (S * SS, S * SS), 0)
    ImageDraw.Draw(masque).ellipse([0, 0, S * SS - 1, S * SS - 1], fill=255)
    out = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    out.paste(im, (0, 0), masque.resize((S, S), Image.LANCZOS))
    return out


def planche(cases, colonnes, taille, etiquettes=True, pied=""):
    marge, haut_et = 24, (34 if etiquettes else 0)
    lignes = (len(cases) + colonnes - 1) // colonnes
    W = colonnes * taille + (colonnes + 1) * marge
    H = lignes * (taille + haut_et) + (lignes + 1) * marge + (40 if pied else 0)
    feuille = Image.new("RGB", (W, H), (22, 24, 30))
    d = ImageDraw.Draw(feuille)
    f = police("FiraSans-Medium.ttf", 22)
    for i, (img, et) in enumerate(cases):
        c, l = i % colonnes, i // colonnes
        x = marge + c * (taille + marge)
        y = marge + l * (taille + haut_et + marge)
        petite = img.resize((taille, taille), Image.LANCZOS)
        feuille.paste(petite, (x, y), petite)
        if etiquettes:
            w = d.textlength(et, font=f)
            d.text((x + (taille - w) / 2, y + taille + 6), et, font=f, fill=(200, 208, 222))
    if pied:
        f3 = police("FiraSans-Regular.ttf", 17)
        d.text(((W - d.textlength(pied, font=f3)) / 2, H - 38), pied, font=f3, fill=(140, 150, 168))
    return feuille


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    fond = dessiner_fond()
    icones = [dessiner_icone(n) for n in range(9)]
    scenes = [dessiner_scene(n, icones[n]) for n in range(9)]
    chiffres = dessiner_chiffres(90 if LEGER else 96)
    centre, envoi = (240, 240), scenes
    if LEGER:
        # on n'envoie que le rectangle utile des scènes, quantifié (peu de couleurs) : mêmes positions à l'écran
        boites = [sc.getchannel("A").point(lambda v: 255 if v > 6 else 0).getbbox() for sc in scenes]
        x0, y0 = min(b[0] for b in boites), min(b[1] for b in boites)
        x1, y1 = max(b[2] for b in boites), max(b[3] for b in boites)
        if (x1 - x0) % 2: x1 += 1
        if (y1 - y0) % 2: y1 += 1
        centre = ((x0 + x1) // 2, (y0 + y1) // 2)
        COULEURS = int(os.environ.get("COULEURS", "36"))
        envoi = [sc.crop((x0, y0, x1, y1)).quantize(colors=COULEURS, method=Image.FASTOCTREE, dither=Image.Dither.NONE).convert("RGBA") for sc in scenes]
        scenes = []
        for e in envoi:
            cal = Image.new("RGBA", (S, S), (0, 0, 0, 0))
            cal.paste(e, (x0, y0))
            scenes.append(cal)
        print("rectangle envoyé :", (x0, y0, x1, y1), "centre :", centre)
    cfg, n_cfg = assembler(fond, envoi, chiffres, os.path.join(OUT, "paquet"), centre)
    erreurs, total, noms = verifier(cfg, n_cfg, os.path.join(OUT, "paquet"))
    print("fichiers :", len(noms), "· taille totale :", total, "octets", "· erreurs :", erreurs or "aucune")
    pied = "Les 3 petites prévisions du bas sont dessinées par le scooter lui-même : ici une approximation."
    # (situation actuelle, température, [(ciel, température) à +2 h, +4 h, +6 h])
    quatre = [
        (0, 21, [(0, 22), (1, 22), (2, 20)], "Ciel dégagé · 21°"),
        (4, 12, [(4, 11), (3, 11), (2, 10)], "Pluie · 12°"),
        (5, 8, [(5, 8), (3, 8), (4, 7)], "Très nuageux, pluie qui arrive · 8°"),
        (6, 17, [(6, 16), (4, 15), (3, 14)], "Orage · 17°"),
    ]
    planche([(rendu(fond, scenes, chiffres, icones, c, t, pv), e) for c, t, pv, e in quatre], 2, 480, pied=pied).save(os.path.join(OUT, "maquette_4.png"))
    temps = [21, 17, 14, 12, 11, 9, 17, 6, 0]
    planche([(rendu(fond, scenes, chiffres, icones, c, temps[c], [(c, temps[c]), (c, temps[c]), (c, max(0, temps[c] - 1))]), "") for c in range(9)],
            3, 300, etiquettes=False, pied=pied).save(os.path.join(OUT, "maquette_9.png"))
    print("maquettes écrites dans", OUT)
