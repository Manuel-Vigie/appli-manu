#!/bin/bash
# Fabrique DecoupeurVideo.apk et complète version.json (taille et empreinte). À lancer depuis n'importe où.
# Outils : apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 default-jdk
set -eo pipefail
cd "$(dirname "$0")"; unset JAVA_TOOL_OPTIONS
J=/usr/lib/android-sdk/platforms/android-23/android.jar; T=$(mktemp -d); mkdir -p $T/gen $T/cl $T/assets
python3 - "$T" <<'P'
import json,re,sys
v=json.load(open('version.json',encoding='utf-8'));m=open('AndroidManifest.xml',encoding='utf-8').read()
c,n=re.search(r'versionCode="(\d+)" android:versionName="([^"]+)"',m).groups()
assert (int(c),n)==(v['code'],v['version']),'version.json et AndroidManifest.xml ne disent pas la même version'
json.dump({k:v[k] for k in('version','code','date','nouveautes')},open(sys.argv[1]+'/assets/version.json','w',encoding='utf-8'),ensure_ascii=False)
P
aapt package -f -m -J $T/gen -M AndroidManifest.xml -S res -I $J
javac -nowarn -source 8 -target 8 -bootclasspath $J -encoding UTF-8 -d $T/cl $(find src $T/gen -name '*.java') 2>&1 | { grep -vE "Picked up|warning|^Note" || true; }
dalvik-exchange --dex --min-sdk-version=26 --output=$T/classes.dex $T/cl 2>&1 | { grep -v "Picked up" || true; }
aapt package -f -M AndroidManifest.xml -S res -A $T/assets -I $J -0 arsc -F $T/u.apk
(cd $T && aapt add u.apk classes.dex >/dev/null)
zipalign -f -p 4 $T/u.apk $T/a.apk
apksigner sign --ks decoupeur.keystore --ks-pass pass:decoupeur --min-sdk-version 29 --v2-signing-enabled true --v3-signing-enabled true --out DecoupeurVideo.apk $T/a.apk
rm -f DecoupeurVideo.apk.idsig
apksigner verify --print-certs --min-sdk-version 29 DecoupeurVideo.apk 2>/dev/null | grep "SHA-256" | head -1
zipalign -c -p 4 DecoupeurVideo.apk && echo aligne
python3 - <<'P'
import json,hashlib
b=open('DecoupeurVideo.apk','rb').read();v=json.load(open('version.json',encoding='utf-8'))
v.update(apk='DecoupeurVideo.apk',taille=len(b),sha256=hashlib.sha256(b).hexdigest());json.dump(v,open('version.json','w',encoding='utf-8'),ensure_ascii=False,indent=2)
print(v['version'],v['code'],v['taille'],v['sha256'])
P
rm -rf $T
