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
        capture("3_android")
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


def choisir_photo(nom):
    b = chercher(r"^(Choisir|Ajouter) des photos$", bas=False)
    if not b:
        return False
    toucher(b[1])
    p = attendre("^" + re.escape(nom), 25)
    if not p:
        capture("photos_introuvables")
        print("ECRAN", [t for t, _ in ecran() if t][:40])
        return False
    toucher(p[1])
    return bool(attendre(r"^1 photo ", 25))


# le village
o = sous(r"^Présenter un village", "Oui")
verifier("la question du village est dans la fiche", bool(o), str(o))
if o:
    toucher(o[1])
    verifier("les cases du village s'ouvrent", bool(chercher(r"^Nom du village$", fois=4)) and bool(chercher(r"^Durée de cette partie$", fois=5)))
    capture("5_village")
verifier("l'option des animaux est dans la fiche", bool(chercher(r"^Montrer les animaux")))

# un premier envoi, puis la suite
for i in (1, 2):
    subprocess.run(["convert", "-size", "900x600", "plasma:", f"/tmp/essai{i}.jpg"], check=True)
    adb("push", f"/tmp/essai{i}.jpg", f"/sdcard/Download/essai{i}.jpg")
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", f"file:///sdcard/Download/essai{i}.jpg")
time.sleep(4)


def preparer():
    b = chercher(r"^Préparer les fichiers$")
    if not b:
        return None
    toucher(b[1])
    time.sleep(3)
    return chercher(r"^5\. L'envoi", fois=8)


def message():
    b = chercher(r"^Relire le message", fois=6)
    if not b:
        return ""
    toucher(b[1])
    m = " ".join(t for t, _ in ecran() if len(t) > 200)
    f = attendre(r"(?i)^fermer$", 5)
    if f:
        toucher(f[1])
    return m


verifier("une photo est choisie", choisir_photo("essai1.jpg"))
r1 = preparer()
verifier("le premier envoi est prêt", bool(r1) and "1 fichier" in r1[0], str(r1))
m1 = message()
verifier("le premier message parle du village", m1.startswith("Fais un montage") and "LE VILLAGE" in m1, m1[:80])
b = chercher(r"^Rajouter des vidéos ou des photos$")
verifier("le bouton Rajouter est là", bool(b))
capture("6_rajouter")
if b:
    toucher(b[1])
    c = attendre(r"(?i)^continuer$", 10)
    verifier("l'explication s'affiche", bool(c))
    if c:
        toucher(c[1])
    s2 = attendre(r"^2e envoi du même film$", 15)
    verifier("le deuxième envoi commence, en haut de la page", bool(s2), str(s2))
    capture("7_suite")
    verifier("la nouvelle photo est choisie, seule", choisir_photo("essai2.jpg"))
    r2 = preparer()
    verifier("seule la suite est à envoyer", bool(r2) and "suite" in r2[0] and "1 fichier" in r2[0], str(r2))
    capture("8_envoi")
    m2 = message()
    verifier("le message annonce la suite", m2.startswith("Voici la suite de mon film (2e envoi) : 1 photo."), m2[:90])
    z = sorted(x for x in adb("shell", "ls", "/sdcard/Download/Decoupeur").split() if x.endswith(".zip"))
    verifier("les fichiers du premier envoi sont gardés", len(z) == 2 and any("envoi_2" in x for x in z), str(z))
    adb("shell", "am", "force-stop", PAQUET)
    ouvrir()
    verifier("la suite est retrouvée après fermeture", bool(attendre(r"^2e envoi du même film$", 15)))
    x = chercher(r"^Annuler cette suite$", fois=4)
    if x:
        toucher(x[1])
        y = attendre(r"(?i)^annuler la suite$", 10)
        if y:
            toucher(y[1])
    r3 = chercher(r"^5\. L'envoi")
    verifier("annuler ramène à l'envoi d'avant", bool(r3) and "suite" not in r3[0], str(r3))
plante = [x for x in adb("logcat", "-d", "-v", "time").splitlines() if "AndroidRuntime" in x and "E/" in x]
verifier("aucun plantage", not plante, "\n".join(plante[:20]))
print("BILAN", "tout est bon" if not soucis else soucis)
sys.exit(1 if soucis else 0)
