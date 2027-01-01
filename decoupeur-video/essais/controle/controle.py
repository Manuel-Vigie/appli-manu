#!/usr/bin/env python3
"""Lance le contrôle complet de l'appli sur le téléphone simulé et écrit résultats et captures dans le journal."""
import base64, glob, os, subprocess, sys


def adb(*a, t=120):
    return subprocess.run(["adb", *a], capture_output=True, timeout=t).stdout.decode("utf-8", "replace")


adb("logcat", "-G", "16M")
for f in ("/tmp/receveur.apk", "/tmp/essai.apk", "/tmp/controle.apk"):
    print(f, adb("install", "-r", f).strip())
adb("logcat", "-c")
try:
    print(adb("shell", "am", "instrument", "-w", "fr.manu.essai/.Essai", t=1000).strip()[-1500:])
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
