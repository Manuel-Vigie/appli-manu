#!/usr/bin/env python3
"""Compare les films compressés par l'appli aux originaux : formats, durée, son choisi, fidélité de l'image."""
import json, os, re, subprocess, sys

ICI = os.path.dirname(os.path.abspath(__file__))
SOURCES = os.path.join(ICI, "..", "app/src/androidTest/assets")
FILMS = os.path.join(ICI, "sortie", "films")

# fichier : (source, début dans la source, durée attendue, largeur, hauteur, note du son en Hz, image copiée)
ATTENDU = {
    "dolby-fr-1.mp4": ("dolby_dts.mkv", 0, 10, 1920, 1080, 440, False),
    "dts-en-1.mp4": ("dolby_dts.mkv", 0, 10, 1280, 720, 1000, False),
    "truehd-1.mp4": ("truehd.mkv", 0, 6, 1280, 720, 600, False),
    "hevc8-1.mp4": ("hevc8_eac3.mkv", 0, 8, 1920, 804, 700, False),
    "hevc10-1.mp4": ("hevc10_eac3.mkv", 0, 8, 1920, 804, 700, False),
    "copie-1.mp4": ("stereo.mp4", 0, 6, 1280, 720, 800, True),
    "copie-2.mp4": ("stereo.mp4", 6, 6, 1280, 720, 800, True),
    "petit-1.mp4": ("petit.mp4", 0, 6, 480, 270, 500, False),
    "deux-1.mp4": ("dolby_dts.mkv", 0, None, 1920, 1080, 440, False),
    "deux-2.mp4": ("dolby_dts.mkv", None, None, 1920, 1080, 440, False),
}


def sonder(f):
    return json.loads(subprocess.run(["ffprobe", "-v", "error", "-show_streams", "-show_format", "-of", "json", f],
                                     capture_output=True, text=True, check=True).stdout)


def frequence(f):
    """Note jouée, d'après le nombre de passages par zéro au milieu du fichier ; et volume moyen."""
    brut = subprocess.run(["ffmpeg", "-v", "error", "-ss", "1", "-t", "2", "-i", f, "-vn", "-ac", "1", "-ar", "48000", "-f", "s16le", "-"],
                          capture_output=True, check=True).stdout
    import array
    s = array.array("h", brut)
    zeros = sum(1 for a, b in zip(s, s[1:]) if (a < 0) != (b < 0))
    volume = (sum(x * x for x in s) / len(s)) ** 0.5 / 32768
    return zeros / 2 / (len(s) / 48000), volume


def ssim(film, source, debut, largeur, hauteur):
    """Ressemblance image par image (1 = identique). Les images sont appariées par leur numéro."""
    avant = ["-ss", str(debut)] if debut else []
    r = subprocess.run(["ffmpeg", "-hide_banner", "-i", film, *avant, "-i", source, "-lavfi",
                        f"[1:v]scale={largeur}:{hauteur}:flags=bicubic,format=yuv420p,settb=1/1000,setpts=N*40[r];[0:v]format=yuv420p,settb=1/1000,setpts=N*40[f];[f][r]ssim=shortest=1",
                        "-f", "null", "-"], capture_output=True, text=True)
    m = re.search(r"SSIM Y:([\d.]+).*?U:([\d.]+).*?V:([\d.]+)", r.stderr)
    return tuple(float(x) for x in m.groups()) if m else None


def images(f, debut, nombre):
    """Empreinte de chaque image décodée : une copie sans perte donne exactement les mêmes."""
    avant = ["-ss", str(debut)] if debut else []
    r = subprocess.run(["ffmpeg", "-v", "error", *avant, "-i", f, "-map", "0:v", "-frames:v", str(nombre), "-f", "framemd5", "-"],
                       capture_output=True, text=True, check=True).stdout
    return [l.split(",")[-1].strip() for l in r.splitlines() if not l.startswith("#")]


erreurs = []
durees = {}
for nom, (source, debut, duree, l, h, note, copie) in ATTENDU.items():
    chemin = os.path.join(FILMS, nom)
    if not os.path.exists(chemin):
        if nom == "hevc10-1.mp4":
            print(f"{nom} : non lisible par ce téléphone simulé (ignoré)")
            continue
        erreurs.append(f"{nom} : absent")
        continue
    p = sonder(chemin)
    v = [s for s in p["streams"] if s["codec_type"] == "video"]
    a = [s for s in p["streams"] if s["codec_type"] == "audio"]
    d = float(p["format"]["duration"])
    durees[nom] = d
    if len(v) != 1 or len(a) != 1:
        erreurs.append(f"{nom} : {len(v)} image(s), {len(a)} son(s)")
        continue
    if nom == "deux-2.mp4":
        debut = durees.get("deux-1.mp4")
    hz, volume = frequence(chemin)
    s = ssim(chemin, os.path.join(SOURCES, source), debut, l, h) if debut is not None else None
    ecart = abs(float(v[0].get("start_time", 0)) - float(a[0].get("start_time", 0)))
    print(f"{nom:16} {v[0]['codec_name']:5} {v[0]['width']}x{v[0]['height']} {v[0]['avg_frame_rate']:>12} {int(v[0]['nb_frames']):4} images "
          f"{d:6.2f}s {int(p['format']['size'])/1e6:6.2f} Mo | {a[0]['codec_name']} {a[0]['channels']}c {a[0]['sample_rate']} "
          f"{int(a[0].get('bit_rate', 0))//1000}k {hz:6.0f} Hz vol {volume:.2f} | ssim {s} | {v[0].get('color_space')}/{v[0].get('color_range')} décalage {ecart:.3f}s")
    if (v[0]["width"], v[0]["height"]) != (l, h):
        erreurs.append(f"{nom} : {v[0]['width']}x{v[0]['height']} au lieu de {l}x{h}")
    if duree and abs(d - duree) > 0.35:
        erreurs.append(f"{nom} : dure {d:.2f} s au lieu de {duree}")
    if a[0]["codec_name"] != "aac" or a[0]["channels"] != 2:
        erreurs.append(f"{nom} : son {a[0]['codec_name']} {a[0]['channels']} canaux")
    if abs(hz - note) > 15:
        erreurs.append(f"{nom} : son à {hz:.0f} Hz au lieu de {note} (mauvaise piste ?)")
    if volume < 0.05:
        erreurs.append(f"{nom} : son presque muet")
    if nom == "petit-1.mp4" and v[0]["codec_tag_string"] != "hvc1":
        erreurs.append(f"{nom} : H.265 attendu (lisible aussi sur iPhone), obtenu {v[0]['codec_tag_string']}")
    if ecart > 0.1:
        erreurs.append(f"{nom} : son et image décalés de {ecart:.2f} s")
    if copie:
        n = int(v[0]["nb_frames"])
        a_moi, a_lui = images(chemin, 0, n), images(os.path.join(SOURCES, source), debut, n)
        pareilles = sum(x == y for x, y in zip(a_moi, a_lui))
        print(f"{'':16} copie : {pareilles} images identiques sur {n}")
        if pareilles != n:
            erreurs.append(f"{nom} : {n - pareilles} image(s) modifiée(s) alors que la copie doit être sans perte")
    elif s and min(s) < 0.90:
        erreurs.append(f"{nom} : image trop différente (ssim {s})")

if "deux-1.mp4" in durees and "deux-2.mp4" in durees and abs(durees["deux-1.mp4"] + durees["deux-2.mp4"] - 10) > 0.4:
    erreurs.append("deux parties : il manque un morceau")
for e in erreurs:
    print(f"::error title=Vérification des films::{e}")
sys.exit(1 if erreurs else 0)
