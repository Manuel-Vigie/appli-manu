#!/usr/bin/env python3
"""Essai sur le téléphone simulé de GitHub : une ancienne version trouve la nouvelle, la télécharge et l'installe.
Les captures sont écrites en texte dans le journal (lignes CAPTURE) : c'est le seul endroit que Claude peut lire à distance."""
import base64, re, subprocess, sys, time, xml.etree.ElementTree as ET

PAQUET, ATTENDU = "fr.manu.decoupeur", sys.argv[1]
soucis = []


def adb(*a, brut=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    return r.stdout if brut else r.stdout.decode("utf-8", "replace")


def ecran():
    for _ in range(6):
        adb("shell", "uiautomator", "dump", "/sdcard/e.xml")
        x = adb("exec-out", "cat", "/sdcard/e.xml")
        try:
            return [(n.get("text") or n.get("content-desc") or "", tuple(map(int, re.findall(r"\d+", n.get("bounds"))))) for n in ET.fromstring(x[x.index("<?xml"):]).iter("node")]
        except Exception:
            time.sleep(2)
    return []


def attendre(motif, secondes=60):
    fin = time.time() + secondes
    while time.time() < fin:
        for t, b in ecran():
            if re.search(motif, t):
                return t, b
        time.sleep(1.5)
    return None


def toucher(b):
    adb("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
    time.sleep(1.5)


def capture(nom):
    open("/tmp/c.png", "wb").write(adb("exec-out", "screencap", "-p", brut=True))
    subprocess.run(["convert", "/tmp/c.png", "-resize", "540x", "-quality", "70", "/tmp/c.jpg"], check=False)
    b = base64.b64encode(open("/tmp/c.jpg", "rb").read()).decode()
    for i in range(0, len(b), 3000):
        print(f"CAPTURE {nom} {b[i:i + 3000]}")


def verifier(nom, ok, detail=""):
    print(("REUSSI " if ok else "RATE ") + nom, detail, flush=True)
    if not ok:
        soucis.append(nom)
        print(f"::error title=Essai raté::{nom} {detail}")
        capture("rate_" + re.sub(r"\W+", "_", nom))
        print("ECRAN", [t for t, _ in ecran() if t][:40])


def version():
    return re.findall(r"versionCode=(\d+)|versionName=(\S+)", adb("shell", "dumpsys", "package", PAQUET))[:2]


def ouvrir():
    adb("shell", "am", "start", "-n", PAQUET + "/.MainActivity")
    time.sleep(4)


adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
adb("logcat", "-c")
print(adb("install", "-r", "/tmp/ancienne.apk"))
print("ancienne :", version())
adb("shell", "appops", "set", PAQUET, "REQUEST_INSTALL_PACKAGES", "allow")
ouvrir()
p = attendre(r"^Nouvelle version", 90)
if not p:  # ce que l'application répond quand on cherche à la main
    q = attendre(r"Version 0\.1$", 5)
    if q:
        toucher(q[1])
        time.sleep(20)
        print("REPONSE", [t for t, _ in ecran() if t][:4])
        capture("0_reponse")
verifier("la pastille annonce la nouvelle version", bool(p) and ATTENDU in p[0], str(p))
capture("1_pastille")
if p:
    toucher(p[1])
    i = attendre(r"^Installer la version", 20)
    verifier("le bouton Installer apparaît", bool(i), str(i))
    capture("2_panneau")
    if i:
        toucher(i[1])
        u = attendre(r"(?i)^(update|install|mettre à jour|installer)$", 40)
        verifier("Android demande la confirmation", bool(u), str(u))
        # la fenêtre d'Android doit être ouverte par l'application elle-même, sans passer par Fichiers
        act = adb("shell", "dumpsys", "activity", "activities")
        haut = re.findall(r"(?:topResumedActivity|mResumedActivity|ResumedActivity).*", act)
        verifier("aucune autre application ne s'en mêle", bool(haut) and "packageinstaller" in haut[0] and "documentsui" not in haut[0], str(haut[:2]))
        capture("3_android")
        # on annule une fois, puis on recommence : rien ne doit rester bloqué
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        s = attendre(r"n'a pas été confirmée", 20)
        verifier("après une annulation, l'application l'explique", bool(s), str(s)[:90])
        i = attendre(r"^Installer la version", 10)
        if i:
            toucher(i[1])
        u = attendre(r"(?i)^(update|install|mettre à jour|installer)$", 30)
        verifier("on peut recommencer tout de suite", bool(u), str(u))
        # on quitte sans répondre, puis on recommence encore
        adb("shell", "input", "keyevent", "KEYCODE_HOME")
        time.sleep(2)
        ouvrir()
        i = attendre(r"^Installer la version", 8)
        if not i:
            q = attendre(r"^Nouvelle version", 10)
            if q:
                toucher(q[1])
                i = attendre(r"^Installer la version", 10)
        if i:
            toucher(i[1])
        u = attendre(r"(?i)^(update|install|mettre à jour|installer)$", 30)
        verifier("une demande laissée en plan ne bloque pas la suivante", bool(u), str(u))
        if u:
            toucher(u[1])
            fin = time.time() + 60
            while time.time() < fin and ATTENDU not in str(version()):
                time.sleep(2)
v = version()
verifier("la nouvelle version est installée", ATTENDU in str(v), str(v))
adb("shell", "input", "keyevent", "KEYCODE_HOME")
ouvrir()
p = attendre(r"Version " + re.escape(ATTENDU), 30)
verifier("l'application rouverte affiche sa version", bool(p), str(p))
capture("4_apres")
l, h = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])


def glisser(bas=True):
    y = (h * 3 // 4, h * 2 // 5) if bas else (h * 2 // 5, h * 3 // 4)
    adb("shell", "input", "swipe", str(l // 2), str(y[0]), str(l // 2), str(y[1]), "400")
    time.sleep(0.8)


def chercher(motif, bas=True, fois=26):
    """Fait défiler la page jusqu'au texte voulu, bien visible."""
    for _ in range(fois):
        for t, b in ecran():
            if re.search(motif, t) and b[1] > h * 0.08 and b[3] < h * 0.92 and b[3] - b[1] > 20:
                return t, b
        glisser(bas)
    return None


def sous(label, texte, marge=260):
    """Le bouton « texte » juste sous une question."""
    q = chercher(label)
    if not q:
        return None
    if q[1][3] + marge > h * 0.92:
        glisser()
        q = chercher(label)
    c = [(t, b) for t, b in ecran() if t == texte and q[1][3] <= b[1] <= q[1][3] + marge]
    return c[0] if c else None


def choisir(quoi, nom, attendu):
    """Ajoute un fichier, un par un, depuis la fenêtre d'Android."""
    # le bouton est sous la pause ou sous la liste : on cherche vers le bas, puis vers le haut
    b = chercher(r"^(Choisir|Ajouter|Rajouter) des " + quoi, bas=True, fois=10) or chercher(r"^(Choisir|Ajouter|Rajouter) des " + quoi, bas=False)
    if not b:
        capture("bouton_" + re.sub(r"\W+", "_", quoi))
        print("ECRAN", [t for t, _ in ecran() if t][:60])
        return False
    toucher(b[1])
    time.sleep(2)
    # le fichier peut être en bas de la liste : on fait défiler jusqu'à lui
    p = chercher("^" + re.escape(nom) + "$", bas=True, fois=12)
    if not p:
        capture("introuvable_" + re.sub(r"\W+", "_", nom))
        print("ECRAN", [t for t, _ in ecran() if t][:40])
        return False
    toucher(p[1])
    return bool(attendre(attendu, 30))


def dialogue(titre, bouton, secondes=15):
    """Attend une fenêtre et appuie sur un de ses boutons."""
    t = attendre(titre, secondes)
    b = attendre(r"(?i)^" + bouton + "$", 6) if t else None
    if b:
        toucher(b[1])
    return bool(b)


def preparer():
    """Lance la préparation, puis attend le récapitulatif « 5. L'envoi »."""
    b = chercher(r"^Préparer les fichiers$")
    if not b:
        return None
    toucher(b[1])
    fin = time.time() + 150
    while time.time() < fin:
        time.sleep(3)
        r = chercher(r"^5\. ", fois=3)
        if r:
            return r
    return None


def recu():
    """Ce que l'application a donné à la fausse appli Claude (le journal RECU)."""
    if not attendre(r"^Bien recu", 25):
        return 0, 0, ""
    lignes = [x.split("RECU", 1)[1].split(": ", 1)[-1] for x in adb("logcat", "-d", "-v", "time", "-s", "RECU").splitlines() if "RECU" in x and ": " in x]
    d = max(k for k, x in enumerate(lignes) if x.startswith("DEBUT"))
    n = list(map(int, re.findall(r"\d+", lignes[d])))
    m = "\n".join(x[2:] for x in lignes[d + 1:] if x.startswith("| "))
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(2)
    return n[0], n[1], m


def verts():
    return sum(1 for t, _ in ecran() if t == "✓")


if "court" in sys.argv:  # le reste est vérifié par controle/
    print("BILAN", "tout est bon" if not soucis else soucis)
    sys.exit(0)
print(adb("install", "-r", "/tmp/essai.apk"))
ouvrir()

# le village
o = sous(r"^Présenter un village", "Oui")
verifier("la question du village est dans la fiche", bool(o), str(o))
if o:
    toucher(o[1])
    verifier("les cases du village s'ouvrent", bool(chercher(r"^Nom du village$", fois=4)) and bool(chercher(r"^Durée de cette partie$", fois=5)))
    capture("5_village")
verifier("l'option des animaux est dans la fiche", bool(chercher(r"^Montrer les animaux")))

# de vraies petites vidéos (l'appli les lit pour de bon) et deux photos
for i in (1, 2):
    subprocess.run(["convert", "-size", "900x600", "plasma:", f"/tmp/essai{i}.jpg"], check=True)
for i in range(1, 7):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "testsrc=size=640x360:rate=25",
                    "-f", "lavfi", "-i", "sine=frequency=440", "-t", "3", "-c:v", "libx264", "-pix_fmt", "yuv420p",
                    "-c:a", "aac", "-shortest", f"/tmp/film{i}.mp4"], check=True)
for f in ["essai1.jpg"] + [f"film{i}.mp4" for i in range(1, 7)]:
    adb("push", "/tmp/" + f, "/sdcard/Download/" + f)
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file:///sdcard/Download/" + f)
time.sleep(5)

# première étape : trois vidéos, puis pause
verifier("trois vidéos sont ajoutées", all(choisir("vidéos", f"film{i}.mp4", rf"^film{i}\.mp4") for i in (1, 2, 3)))
r = preparer()
verifier("les trois vidéos sont prêtes", bool(r) and "3 fichiers" in r[0], str(r))
b = chercher(r"^Mettre en pause$", bas=False)
if b:
    toucher(b[1])
verifier("la pause est expliquée", dialogue(r"^Le film est en pause$", "compris"))
adb("shell", "am", "force-stop", PAQUET)
ouvrir()
verifier("après fermeture, le film est en pause", bool(attendre(r"^Film en pause$", 40)) or bool(attendre(r"3 vidéos", 40)))
capture("6_pause")
verifier("les vidéos sont retrouvées, déjà prêtes", bool(chercher(r"^film1\.mp4", fois=4)) and bool(chercher(r"^Prête à envoyer$", fois=4)))

# deuxième étape : les vidéos de l'autre téléphone, et une photo
verifier("deux autres vidéos sont ajoutées", all(choisir("vidéos", f"film{i}.mp4", rf"^film{i}\.mp4") for i in (4, 5)))
verifier("une photo est ajoutée", choisir("photos", "essai1.jpg", r"^1 photo "))
r = preparer()
verifier("tout est prêt, sans refaire le début", bool(r) and "6 fichiers" in r[0], str(r))
q = chercher(r"^Fichiers par envoi")  # visible seulement à partir de 6 fichiers
verifier("le réglage des envois est là", bool(q), str(q))
if q:
    # le choix « 5 » est le premier bouton sous la question ; on le touche directement
    c = sorted([(b[1], t, b) for t, b in ecran() if t == "5" and b[1] > q[1][3] and b[1] < q[1][3] + 200])
    if c:
        toucher(c[0][2])
    else:
        capture("choix_5_introuvable")
        print("ECRAN", [t for t, _ in ecran() if t][:60])
verifier("on met 5 fichiers au plus par envoi", bool(c) if q else False)
verifier("l'envoi est partagé en deux (3 et 3)", bool(chercher(r"^Envoi 1 : 3 fichiers$", fois=5)) and bool(chercher(r"^Envoi 2 : 3 fichiers$", fois=5)))
capture("7_deux_envois")

for k in (1, 2):
    b = chercher(rf"^Envoyer à Claude : envoi {k} sur 2$")
    verifier(f"le bouton de l'envoi {k}", bool(b))
    if not b:
        break
    toucher(b[1])
    if k == 1:
        dialogue(r"^La fiche n'est pas complète$", "envoyer quand même", 5)
    verifier(f"la fenêtre de l'envoi {k}", dialogue(rf"^Envoi {k} sur 2$", "envoyer" if k == 1 else "oui, tout est là"))
    n, lus, m = recu()
    verifier(f"l'envoi {k} contient trois fichiers lisibles", (n, lus) == (3, 3), f"{n} {lus}")
    if k == 1:
        verifier("le message 1 décrit le film et demande d'attendre", m.startswith("Fais un montage professionnel, comme un vrai film, avec ces 5 vidéos et cette photo.") and "LE VILLAGE" in m and "l'envoi 1 sur 2" in m and "Ne commence pas encore" in m, m[-300:])
    else:
        verifier("le message 2 annonce la fin", m.startswith("Voici la suite") and "tu as maintenant tout" in m, m[-300:])
    verifier(f"l'application demande si l'envoi {k} est parti", dialogue(r"^C'est bien parti", "oui, c'est parti"))
    verifier(f"les fichiers de l'envoi {k} ont un voyant vert", bool(chercher(rf"^Déjà envoyés : {3 * k} fichiers$")) and verts() >= 1, f"voyants : {verts()}")
    capture(f"8_envoi{k}")
verifier("tout est envoyé", bool(chercher(r"^5\. Tout est envoyé$", bas=False)))
verifier("les vidéos ont leur voyant « Envoyée »", bool(chercher(r"^Envoyée$", bas=False)))
capture("9_tout_envoye")

# plus tard, une vidéo de plus
verifier("une vidéo de plus", choisir("vidéos", "film6.mp4", r"^film6\.mp4"))
r = preparer()
verifier("seule la nouvelle est à envoyer", bool(r) and "il reste 1 fichier" in r[0], str(r))
b = chercher(r"^Relire le message", fois=6)
if b:
    toucher(b[1])
attendre(r"^Message pour Claude$", 10)
m = " ".join(t for t, _ in ecran() if len(t) > 150)
verifier("le message parle des nouvelles images", m.startswith("Voici de nouvelles images pour mon film : 1 vidéo."), m[:120])
dialogue("^Message pour Claude$", "fermer", 5)
z = sorted(x for x in adb("shell", "ls", "/sdcard/Download/Decoupeur").split() if x.endswith(".zip"))
verifier("sept fichiers au total", len(z) == 7, str(z))
plante = [x for x in adb("logcat", "-d", "-v", "time").splitlines() if "AndroidRuntime" in x and "E/" in x]
verifier("aucun plantage", not plante, "\n".join(plante[:20]))
print("BILAN", "tout est bon" if not soucis else soucis)
