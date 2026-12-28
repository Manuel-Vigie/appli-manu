#!/usr/bin/env bash
# Lancé sur GitHub une fois le téléphone simulé démarré : installe l'appli, fait de vraies compressions, récupère tout.
set -uo pipefail
cd "$(dirname "$0")/.."
SORTIE=essais/sortie
mkdir -p $SORTIE
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
# L'accueil du téléphone simulé est lent : ses fenêtres « ne répond pas » cacheraient l'appli.
adb shell settings put global hide_error_dialogs 1
adb logcat -c
timeout 1500 adb shell am instrument -w -r fr.manu.filmleger.test/androidx.test.runner.AndroidJUnitRunner > $SORTIE/instrument.txt 2>&1
adb logcat -d -v time > $SORTIE/logcat.txt
adb pull "/sdcard/Download/Film Leger" $SORTIE/films || true
adb pull /sdcard/Android/data/fr.manu.filmleger/files/captures $SORTIE/captures || true
grep -E "INSTRUMENTATION_STATUS: (test|stack)=|INSTRUMENTATION_STATUS_CODE|^OK|^Tests run|^FAILURES|Error|expected" $SORTIE/instrument.txt | awk '!vu[$0]++' | head -80
grep -E "Essai|FilmLeger" $SORTIE/logcat.txt | head -60
grep -E "ActivityTaskManager.*(manu|START|Displayed)|AndroidRuntime|ANR in|Force finishing|hevc|C2Soft|CCodec.*(rror|ail)" $SORTIE/logcat.txt | cut -c1-260 | tail -90
# Captures dans le journal (en texte) : c'est le seul endroit que Claude peut lire à distance.
for f in $SORTIE/captures/*.png; do
  [ -f "$f" ] || continue
  ffmpeg -v error -y -i "$f" -vf scale=540:-1 -q:v 6 /tmp/capture.jpg
  base64 -w 3000 /tmp/capture.jpg | sed "s|^|CAPTURE $(basename "$f" .png) |"
done
# Temporaire : le film copié sans perte, pour l'examiner.
base64 -w 3000 $SORTIE/films/copie-1.mp4 | sed "s|^|CAPTURE film-copie |"
if ! grep -q "^OK (" $SORTIE/instrument.txt; then
  echo "::error title=Essais sur téléphone simulé::au moins un essai a échoué"
  exit 1
fi
