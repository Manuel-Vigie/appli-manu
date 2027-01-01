#!/bin/bash
# Fabrique l'appli de contrôle. Arguments : dossier des classes ou apk de l'appli (sources), fichier à écrire.
set -eo pipefail
cd "$(dirname "$0")"; J=/usr/lib/android-sdk/platforms/android-23/android.jar; T=$(mktemp -d); mkdir $T/cl
javac -nowarn -source 8 -target 8 -bootclasspath $J -encoding UTF-8 -d $T/cl $(find src -name '*.java') 2>&1 | { grep -vE "Picked up|warning|^Note" || true; }
dalvik-exchange --dex --min-sdk-version=26 --output=$T/classes.dex $T/cl 2>&1 | { grep -v "Picked up" || true; }
aapt package -f -M AndroidManifest.xml -I $J -F $T/u.apk
(cd $T && aapt add u.apk classes.dex >/dev/null)
zipalign -f -p 4 $T/u.apk $T/a.apk
apksigner sign --ks ../../decoupeur.keystore --ks-pass pass:decoupeur --min-sdk-version 29 --out "$1" $T/a.apk
rm -rf $T "$1.idsig"
