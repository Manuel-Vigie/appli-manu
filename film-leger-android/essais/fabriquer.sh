#!/usr/bin/env bash
# Fabrique de petits films d'essai (mires et sons purs) pour les tests automatiques.
set -euo pipefail
cd "$(dirname "$0")/.."
D=app/src/androidTest/assets
mkdir -p "$D"
FF="ffmpeg -hide_banner -loglevel error -y"
printf '1\n00:00:01,000 --> 00:00:04,000\nSous-titre d essai\n' > /tmp/essai.srt
son() { echo "sine=frequency=$1:sample_rate=48000:duration=$2,volume=0.7,pan=$3|$4,aformat=sample_rates=48000:channel_layouts=$3"; }
SIX51='c0=c0|c1=c0|c2=c0|c3=0*c0|c4=c0|c5=c0'

# 1080p H.264 + Dolby 5.1 français (440 Hz) + DTS 5.1 anglais (1000 Hz) + sous-titres.
$FF -f lavfi -i "testsrc2=size=1920x1080:rate=24:duration=10" \
  -f lavfi -i "$(son 440 10 '5.1' "$SIX51")" -f lavfi -i "$(son 1000 10 '5.1(side)' "$SIX51")" -i /tmp/essai.srt \
  -map 0:v -map 1:a -map 2:a -map 3:s -c:v libx264 -preset veryfast -b:v 9M -g 48 -bf 2 -pix_fmt yuv420p \
  -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv \
  -c:a:0 ac3 -b:a:0 448k -c:a:1 dca -strict -2 -b:a:1 1509k -c:s srt \
  -metadata:s:a:0 language=fre -metadata:s:a:1 language=eng -disposition:a:1 default -disposition:a:0 0 "$D/dolby_dts.mkv"

# HEVC en large, Dolby Digital Plus : en 8 bits, puis en 10 bits.
for BITS in 8:yuv420p 10:yuv420p10le; do
  $FF -f lavfi -i "testsrc2=size=1920x804:rate=24000/1001:duration=8" -f lavfi -i "$(son 700 8 '5.1' "$SIX51")" \
    -c:v libx265 -preset ultrafast -x265-params log-level=error -b:v 6M -pix_fmt ${BITS#*:} \
    -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv -c:a eac3 -b:a 640k "$D/hevc${BITS%%:*}_eac3.mkv"
done

# TrueHD.
$FF -f lavfi -i "testsrc2=size=1280x720:rate=25:duration=6" -f lavfi -i "$(son 600 6 '5.1(side)' "$SIX51")" \
  -c:v libx264 -preset veryfast -b:v 4M -pix_fmt yuv420p -c:a truehd -strict -2 "$D/truehd.mkv"

# MP4 ordinaire, son AAC stéréo.
$FF -f lavfi -i "testsrc2=size=1280x720:rate=25:duration=12" -f lavfi -i "sine=frequency=800:duration=12,aformat=channel_layouts=stereo" \
  -c:v libx264 -preset veryfast -b:v 4M -g 50 -bf 2 -pix_fmt yuv420p -c:a aac -b:a 160k "$D/stereo.mp4"

# Petite image : le téléphone simulé ne fabrique du H.265 qu'à cette taille.
$FF -f lavfi -i "testsrc2=size=480x270:rate=25:duration=6" -f lavfi -i "sine=frequency=500:duration=6,aformat=channel_layouts=stereo" \
  -c:v libx264 -preset veryfast -b:v 2M -pix_fmt yuv420p -c:a aac -b:a 160k "$D/petit.mp4"

# « Film entier » : 1 h 58 mais image fixe, pour voir l'écran des choix ; sa taille est gonflée dans le test par un gros fichier creux.
$FF -f lavfi -i "color=c=navy:size=1920x804:rate=1:duration=7080" -f lavfi -i "anullsrc=r=48000:cl=stereo:duration=7080" -f lavfi -i "anullsrc=r=48000:cl=stereo:duration=7080" \
  -map 0:v -map 1:a -map 2:a -c:v libx264 -preset ultrafast -crf 51 -g 250 -pix_fmt yuv420p -c:a ac3 -b:a 32k -ac 1 -ar 32000 \
  -metadata:s:a:0 language=eng -metadata:s:a:1 language=fre "$D/long.mkv"
ls -la "$D"
