#!/usr/bin/env python3
"""Lance le contrôle complet de l'appli sur le téléphone simulé et écrit résultats et captures dans le journal.
En deux temps : le choix d'un dossier complet avec de vrais fichiers sur le téléphone, puis le contrôle général."""
import base64, glob, os, subprocess, sys, time


def adb(*a, t=120):
    try:
        return subprocess.run(["adb", *a], capture_output=True, timeout=t).stdout.decode("utf-8", "replace")
    except subprocess.TimeoutExpired:
        print("RATE sans réponse :", " ".join(a)[:80])
        return ""


def partie(nom, duree):
    """Le journal est suivi en direct : si le téléphone simulé s'arrête, on garde ce qui est déjà fait."""
    print("== " + nom)
    for p in ("fr.manu.essai", "fr.manu.decoupeur"):
        adb("uninstall", p)
    for f in ("/tmp/receveur.apk", "/tmp/essai.apk", "/tmp/controle.apk"):
        print(f, adb("install", "-r", f).strip())
    adb("logcat", "-G", "16M")
    adb("logcat", "-c")
    j = "/tmp/journal_" + nom + ".txt"
    with open(j, "wb") as s:
        suivi = subprocess.Popen(["adb", "logcat", "-v", "raw", "-s", "ESSAI"], stdout=s, stderr=subprocess.DEVNULL)
        print(adb("shell", "am", "instrument", "-w", "-e", "partie", nom, "fr.manu.essai/.Essai", t=duree).strip()[-1500:])
        time.sleep(2)
        suivi.kill()
    lignes = open(j, encoding="utf-8", errors="replace").read().splitlines()
    for l in lignes:
        print("CONTROLE", l)
    if "FINI" not in lignes:
        print("CONTROLE RATE la partie « " + nom + " » s'est arrêtée avant la fin")
    plante = [l for l in adb("logcat", "-d", "-v", "time").splitlines() if "AndroidRuntime" in l and "E/" in l]
    print("PLANTAGES", len(plante), "\n".join(plante[:30]))
    subprocess.run(["rm", "-rf", "/tmp/cap"])
    adb("pull", "/sdcard/Android/data/fr.manu.decoupeur/files/cap", "/tmp/cap")
    for p in sorted(glob.glob("/tmp/cap/**/*.jpg", recursive=True)):
        b = base64.b64encode(open(p, "rb").read()).decode()
        for i in range(0, len(b), 3000):
            print("CAPTURE", os.path.basename(p)[:-4], b[i:i + 3000])
    sys.stdout.flush()


# un vrai dossier de film sur le téléphone, avec des sous-dossiers et des fichiers à laisser de côté
def dossier():
    d = "/sdcard/DCIM/Rando Ilonse"
    for src, dst in (("DJI_20261230120649_0104_D.mp4", "DJI_20261230120649_0104_D.mp4"), ("DJI_20261230120649_0104_D.mp4", "DJI_20261230120649_0104_D_horizontal_1080p.mp4"), ("VID_20261230_120646.mp4", "DJI_20261230120649_0104_D.LRF"),
                     ("VID_20261230_120646.mp4", "telephone/VID_20261230_120646.mp4"), ("IMG_20261230_123000.jpg", "telephone/IMG_20261230_123000.jpg"), ("VID_20261230_121133.mp4", "telephone/.trashed-1-VID_20261230_121133.mp4"),
                     ("cartesia_2026-12-31T09_25_42Z.wav", "voix/cartesia_2026-12-31T09_25_42Z.wav"), ("cartesia_2026-12-31T09_29_20Z.wav", "voix/cartesia_2026-12-31T09_29_20Z.wav")):
        # juste après le démarrage, la mémoire du téléphone simulé n'est pas toujours prête : on vérifie chaque copie
        for essai in range(20):
            adb("shell", "mkdir -p '%s/%s'" % (d, os.path.dirname(dst)))
            e = subprocess.run(["adb", "push", "/tmp/images/" + src, d + "/" + dst], capture_output=True, timeout=120)
            if adb("shell", "stat -c %%s '%s/%s'" % (d, dst)).strip() == str(os.path.getsize("/tmp/images/" + src)):
                break
            if essai == 0:
                print("COPIE A REFAIRE", dst, (e.stdout + e.stderr).decode("utf-8", "replace")[-200:])
            time.sleep(3)
        else:
            print("CONTROLE RATE copie impossible :", dst)
    adb("shell", "mkdir -p /sdcard/DCIM/Vide")
    print(adb("shell", "ls -laR '%s'" % d))
    time.sleep(15)  # Android range les nouveaux fichiers


if "dossier" in sys.argv or len(sys.argv) < 2:
    dossier()
    partie("dossier", 500)
if "general" in sys.argv or len(sys.argv) < 2:
    partie("general", 1000)
for p in ("fr.manu.essai", "fr.manu.decoupeur"):
    adb("uninstall", p)
sys.stdout.flush()
