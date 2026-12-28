#!/usr/bin/env bash
# Lancé sur GitHub une fois le téléphone simulé démarré : installe l'appli, fait de vraies compressions, récupère tout.
set -uo pipefail
cd "$(dirname "$0")/.."
SORTIE=essais/sortie
mkdir -p $SORTIE
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb logcat -c
timeout 1500 adb shell am instrument -w -r fr.manu.filmleger.test/androidx.test.runner.AndroidJUnitRunner > $SORTIE/instrument.txt 2>&1
adb logcat -d -v time > $SORTIE/logcat.txt
adb pull "/sdcard/Download/Film Leger" $SORTIE/films || true
adb pull /sdcard/Android/data/fr.manu.filmleger/files/captures $SORTIE/captures || true
grep -E "INSTRUMENTATION_STATUS: (test|stack)=|INSTRUMENTATION_STATUS_CODE|^OK|^Tests run|^FAILURES|Error|expected" $SORTIE/instrument.txt | awk '!vu[$0]++' | head -80
grep -E "Essai|FilmLeger" $SORTIE/logcat.txt | head -60
if ! grep -q "^OK (" $SORTIE/instrument.txt; then
  echo "::error title=Essais sur téléphone simulé::au moins un essai a échoué"
  exit 1
fi
