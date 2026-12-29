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
trouve = None
for k in range(14):
    trouve = attendre(r"^Montrer les animaux", 2)
    if trouve:
        break
    adb("shell", "input", "swipe", str(l // 2), str(h * 3 // 4), str(l // 2), str(h // 3), "400")
    time.sleep(1)
verifier("l'option des animaux est dans la fiche", bool(trouve), str(trouve))
capture("5_animaux")
plante = [x for x in adb("logcat", "-d", "-v", "time").splitlines() if "AndroidRuntime" in x and "E/" in x]
verifier("aucun plantage", not plante, "\n".join(plante[:20]))
print("BILAN", "tout est bon" if not soucis else soucis)
sys.exit(1 if soucis else 0)
