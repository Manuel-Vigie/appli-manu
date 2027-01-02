#!/usr/bin/env python3
"""Lance le contrôle complet de l'appli sur le téléphone simulé et écrit résultats et captures dans le journal."""
import base64, glob, os, subprocess, sys


def adb(*a, t=120):
    return subprocess.run(["adb", *a], capture_output=True, timeout=t).stdout.decode("utf-8", "replace")


adb("logcat", "-G", "16M")
for f in ("/tmp/receveur.apk", "/tmp/essai.apk", "/tmp/controle.apk"):
    print(f, adb("install", "-r", f).strip())
# un vrai dossier de film sur le téléphone, avec des sous-dossiers et des fichiers à laisser de côté
D = "/sdcard/DCIM/Rando Ilonse"
for src, dst in (("DJI_20261230120649_0104_D.mp4", "DJI_20261230120649_0104_D.mp4"), ("DJI_20261230120649_0104_D.mp4", "DJI_20261230120649_0104_D_horizontal_1080p.mp4"), ("VID_20261230_120646.mp4", "DJI_20261230120649_0104_D.LRF"),
                 ("VID_20261230_120646.mp4", "telephone/VID_20261230_120646.mp4"), ("IMG_20261230_123000.jpg", "telephone/IMG_20261230_123000.jpg"), ("VID_20261230_121133.mp4", "telephone/.trashed-1-VID_20261230_121133.mp4"),
                 ("cartesia_2026-12-31T09_25_42Z.wav", "voix/cartesia_2026-12-31T09_25_42Z.wav"), ("cartesia_2026-12-31T09_29_20Z.wav", "voix/cartesia_2026-12-31T09_29_20Z.wav")):
    if os.path.dirname(dst):
        adb("shell", "mkdir -p '%s/%s'" % (D, os.path.dirname(dst)))
    print(dst, adb("push", "/tmp/images/" + src, D + "/" + dst).strip()[-60:])
adb("shell", "mkdir -p /sdcard/DCIM/Vide")
adb("logcat", "-c")
try:
    print(adb("shell", "am", "instrument", "-w", "fr.manu.essai/.Essai", t=1400).strip()[-1500:])
except subprocess.TimeoutExpired:
    print("RATE trop long")
for l in adb("logcat", "-d", "-v", "raw", "-s", "ESSAI").splitlines():
    print("CONTROLE", l)
plante = [l for l in adb("logcat", "-d", "-v", "time").splitlines() if "AndroidRuntime" in l and "E/" in l]
print("PLANTAGES", len(plante), "\n".join(plante[:30]))
subprocess.run(["rm", "-rf", "/tmp/cap"])
adb("pull", "/sdcard/Android/data/fr.manu.decoupeur/files/cap", "/tmp/cap")
for p in sorted(glob.glob("/tmp/cap/**/*.jpg", recursive=True)):
    b = base64.b64encode(open(p, "rb").read()).decode()
    for i in range(0, len(b), 3000):
        print("CAPTURE", os.path.basename(p)[:-4], b[i:i + 3000])
for p in ("fr.manu.essai", "fr.manu.decoupeur"):
    adb("uninstall", p)
sys.stdout.flush()
