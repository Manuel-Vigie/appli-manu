# Découpeur vidéo (Android) — journal

Prépare les vidéos et les photos d'un film et les envoie à Claude avec toutes les explications : découpe sans perte en fichiers .zip, fiche du film, texte de la voix, et maintenant les animaux.

- Téléchargement (première installation) : `DecoupeurVideo.apk`, dans ce dossier.
- Mettre à jour : la pastille « ↻ Version … » en haut à droite. Quand une version est publiée ici, elle devient verte (« Nouvelle version »). Un appui, puis « Installer » ; Android demande toujours de confirmer. La fiche est gardée.
- Rien n'est envoyé par l'application toute seule : Internet ne sert qu'à lire `version.json` et `DecoupeurVideo.apk` de ce dossier.

## Fichiers
- `src/`, `res/`, `AndroidManifest.xml` : l'application (Java, sans bibliothèque). `Fiche.java` contient la demande envoyée à Claude, `MiseAJour.java` les mises à jour.
- `build.sh` : fabrique `DecoupeurVideo.apk` et remplit `taille` et `sha256` dans `version.json`.
- `decoupeur.keystore` : la clé qui signe l'application (mot de passe dans `build.sh`). Sans elle, une nouvelle version ne s'installerait plus par-dessus l'ancienne : **ne jamais la changer ni la supprimer**.
- `essais/essai.py` : essai de la mise à jour sur un téléphone simulé.

## Pour Claude : publier une version
1. Modifier le code ; monter `versionCode` et `versionName` dans `AndroidManifest.xml`, et les mêmes `code` et `version` dans `version.json` (date du jour, nouveauté en tête, 4 au plus).
2. Lancer `bash build.sh` (outils à installer : voir la première ligne du script).
3. Pousser d'abord sur la branche `decoupeur-video` : elle lance les essais sans rien publier. Les captures sont dans le journal du lancement (lignes `CAPTURE`).
4. Essais réussis : pousser sur `main`. L'application trouve la nouvelle version toute seule.
- Ne jamais mettre de prénom, de photo ni de vidéo personnelle ici : le dépôt est public.

## Historique
- V1.8 (30/12/2026) : option « Présenter un village visité ce jour-là » (avant ou après la randonnée, durée au choix, recherches sur le village) ; bouton « Rajouter des vidéos ou des photos » pour un film déjà envoyé (seuls les nouveaux fichiers partent, avec un message de suite, les anciens sont gardés) ; option « D'autres images arriveront plus tard » pour que Claude attende avant le montage.
- V1.7 (29/12/2026) : première version publiée ici. Nouvelle option « Montrer les animaux dont parle la voix » (photo libre de droits, dans la saison du film, fondue dans le paysage, auteurs cités), et mises à jour directement depuis l'application.
- V1.0 à V1.6 (décembre 2026) : envoyées directement à Manuel. Découpe sans perte, plusieurs vidéos à la fois, photos, fiche du film, bouton « Créer le texte pour l'audio », générique court.
