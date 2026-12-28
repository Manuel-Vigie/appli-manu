# Film Léger (Android) — journal

Réduit un film pour l'envoyer par WhatsApp sans perte visible, ou le coupe en parties sans aucune perte.

- Téléchargement : https://github.com/Manuel-Vigie/appli-manu/releases (fichier `FilmLeger.apk`).
- Mettre à jour : bouton « Chercher une mise à jour » en bas de l'accueil ; la nouvelle version s'installe par-dessus l'ancienne.
- Rien à sauvegarder : l'appli ne garde aucune donnée. Les films obtenus sont dans `Téléchargements/Film Leger`.

## À savoir
- WhatsApp accepte 2 Go par fichier, à condition de l'envoyer en **document**. Envoyé comme une vidéo ordinaire, il est recompressé et abîmé.
- Compresser enlève toujours un peu d'information : « Qualité maximale » vise une différence invisible. Le seul choix vraiment sans perte est « Sans aucune perte » (image copiée, film coupé en fichiers de moins de 2 Go).
- La note de qualité (5 points) est une estimation d'après la place donnée à chaque image, pas une mesure.
- Le son est converti en stéréo (AAC) ; un son déjà en AAC stéréo est copié tel quel. Les sous-titres ne sont pas gardés.

## Pour Claude
- **Ne jamais donner un film à WhatsApp par « Partager » comme document** (type `application/octet-stream`) : il arrive en `.bin` chez le destinataire (V1, constaté par Manuel). En `video/mp4`, WhatsApp le traite en vidéo et le recompresse. Deux chemins gardent la qualité : « Partager » un `.zip` (`application/zip`, direct), ou trombone puis icône Document (arrive en `.mp4`). Par la galerie de WhatsApp, même en HD, une longue vidéo est réduite à 180 Mo (capture de Manuel, 28/12/2026).
- Pousser d'abord sur une branche `film-leger` : elle lance les essais sans publier. Une fois les essais réussis, publier sur `main` avec « [essais faits] » dans le message du commit : la publication prend alors 3 minutes au lieu de 10. Sans cette mention, `main` relance les essais.
- Les pièces jointes de GitHub Actions ne sont pas téléchargeables depuis une session : les captures d'écran sont écrites en base64 dans le journal du lancement (lignes `CAPTURE`).
- `targetSdk` reste à 34 : à partir de 35, Android coupe le travail en arrière-plan au bout de 6 h.
- Le téléphone simulé ne lit pas le HEVC 10 bits et ne fabrique du H.265 qu'en petite taille : ces deux cas en 1080p ne sont vérifiables que sur un vrai téléphone.

## Historique
- V1 (28/12/2026, 1.0.0) : création. Choix d'un film (ou « Partager » depuis la galerie), quatre qualités (sans perte, maximale, équilibrée, légère 720p), une à trois parties, choix de la piste son (français proposé d'abord), H.265 par la puce du téléphone avec secours en H.264, compression en arrière-plan avec notification, envoi vers WhatsApp comme document. Vérifié sur téléphone simulé : MKV et MP4 1080p, sons Dolby 5.1, Dolby+, DTS, TrueHD et AAC, bonne piste, durée et synchronisation, copie sans perte identique image par image, coupe en deux sans trou, arrêt en cours, partage lu par une autre appli. Pas encore testé sur le téléphone de Manuel, ni avec le vrai WhatsApp.
- V2 (28/12/2026, 1.1.0) : correctif de l'envoi. Retour de Manuel : le contact reçoit un fichier « bin » qu'il n'arrive pas à lire. Cause : le bouton de la V1 donnait le film à WhatsApp avec le type « fichier quelconque ». Maintenant l'appli ouvre WhatsApp et guide en trois étapes (trombone, Document, film), avec le nom du film rappelé par-dessus WhatsApp. Envoi direct en vidéo ordinaire proposé en second jusqu'à 100 Mo (WhatsApp réduit l'image). Accueil : liste « Films prêts à envoyer », pour renvoyer sans recompresser. L'appli attend que le film soit répertorié par Android avant d'afficher « Prêt à envoyer » (sinon la liste « Document » pouvait s'ouvrir vide). Film déjà sous 2 Go : MP4 à envoyer tel quel, autres formats mis en MP4 sans perte. Vérifié sur téléphone simulé avec le sélecteur de documents d'Android (nom, type et taille reçus) ; pas avec le vrai WhatsApp.
- V3 (28/12/2026, 1.2.0) : envoi direct sans perte, idée de Manuel : le film est mis dans un zip (sans compression, `Paquet.kt`) et donné à WhatsApp, qui n'y touche pas. Un zip par partie, réutilisé pendant 6 h pour l'envoyer à plusieurs contacts ; demande autant de place libre que le film. Bouton pour copier l'explication destinée au contact. Un MP4 déjà sous 2 Go part ainsi sans aucune compression. Le chemin par Document reste proposé, avec l'avertissement de ne pas passer par la galerie. L'envoi en vidéo ordinaire est retiré (image réduite). Vérifié : zip relu, extrait et comparé octet par octet ; pas avec le vrai WhatsApp.
- V4 (28/12/2026, 1.3.0) : à la demande de Manuel, l'envoi par Document devient le bouton principal (« Envoyer en Document, sans perte »), avec la limite de 2 Go bien visible et un avertissement quand la vidéo la dépasse : il a constaté avec le vrai WhatsApp que la vidéo part ainsi entière et sans perte, et le contact n'a rien à extraire. Même bouton pour une vidéo MP4 déjà sous 2 Go, sans rien préparer. Le zip passe en second.
