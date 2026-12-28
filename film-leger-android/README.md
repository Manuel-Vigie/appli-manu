# Film Léger (Android)

Réduit les films (surtout du 1080p) pour qu'ils passent dans WhatsApp, en gardant la meilleure image possible. Tout se fait sur le téléphone, l'original n'est jamais modifié.
Résultats dans `Téléchargements/Film Leger`.
Compilée par GitHub Actions (`.github/workflows/film-leger-android.yml`), publiée dans Releases (`film-leger-v<version>`, `FilmLeger.apk`).

- `logique/Calcul.kt` : tailles, débits, note de qualité, nombre de parties (testé).
- `moteur/` : fiche du film (`Sonde`), compression avec Media3 Transformer et la puce vidéo du téléphone (`Compresseur`), sons Dolby/DTS/TrueHD par FFmpeg (`Codecs`, `SonFfmpeg`).
- `CompressionService` : travail en arrière-plan, écran éteint.
- `Paquet` + `Partage` : met le film dans un zip et le donne à WhatsApp, ou guide vers trombone › Document. Ce sont les deux chemins qui gardent la qualité. `FilmProvider` : lecture d'un film par une autre appli (regarder, envoi direct).
- `essais/` : fabrique de petits films, les compresse vraiment sur un téléphone simulé, compare avec les originaux. Lancé à chaque publication.
