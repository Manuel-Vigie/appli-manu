# Découpeur vidéo (Android) — journal

Prépare les vidéos et les photos d'un film et les envoie à Claude avec toutes les explications : découpe sans perte en fichiers .zip, fiche du film, texte de la voix, et maintenant les animaux.

- Téléchargement (première installation) : `DecoupeurVideo.apk`, dans ce dossier.
- Mettre à jour : la pastille « ↻ Version … » en haut à droite. Quand une version est publiée ici, elle devient verte (« Nouvelle version »). Un appui, puis « Installer » ; Android demande toujours de confirmer. La fiche est gardée.
- Rien n'est envoyé par l'application toute seule : Internet ne sert qu'à lire `version.json` et `DecoupeurVideo.apk` de ce dossier.

## Fichiers
- `src/`, `res/`, `AndroidManifest.xml` : l'application (Java, sans bibliothèque). `Fiche.java` contient la demande envoyée à Claude, `MiseAJour.java` les mises à jour, `Relief.java` les boutons en 3D, `Ciel.java` le haut de page, `Dossier.java` la lecture d'un dossier complet.
- `build.sh` : fabrique `DecoupeurVideo.apk` et remplit `taille` et `sha256` dans `version.json`.
- `decoupeur.keystore` : la clé qui signe l'application (mot de passe dans `build.sh`). Sans elle, une nouvelle version ne s'installerait plus par-dessus l'ancienne : **ne jamais la changer ni la supprimer**.
- `essais/controle/` : contrôle complet sur un téléphone simulé (ajouts, préparation, envois, voix, nouveau film). `essais/essai.py` : essai de la mise à jour.

## Pour Claude : publier une version
1. Modifier le code ; monter `versionCode` et `versionName` dans `AndroidManifest.xml`, et les mêmes `code` et `version` dans `version.json` (date du jour, nouveauté en tête, 4 au plus).
2. Lancer `bash build.sh` (outils à installer : voir la première ligne du script).
3. Pousser d'abord sur la branche `decoupeur-video` : elle lance les essais sans rien publier. Les captures sont dans le journal du lancement (lignes `CAPTURE`).
4. Essais réussis : pousser sur `main`. L'application trouve la nouvelle version toute seule.
- Ne jamais mettre de prénom, de photo ni de vidéo personnelle ici : le dépôt est public.

## Historique
- V1.34 (02/01/2027) : bouton « Choisir un dossier complet » à l'étape 1 (`Dossier.java`) : vidéos, photos et fichiers audio du dossier et de ses sous-dossiers. Une fenêtre montre ce qui a été trouvé, avec des cases à décocher. Laissés de côté : ce qui est déjà dans le film (même nom, même taille), les fichiers cachés ou vides, les copies .LRF du drone, et les vidéos converties dont l'original est là. Un même fichier audio n'est plus ajouté deux fois.
- V1.33 (02/01/2027) : nouvelle apparence. Boutons en 3D qui s'enfoncent (`Relief.java`), haut de page avec la montagne et une étoile qui tombe à l'ouverture (`Ciel.java`), une couleur par étape, un ✓ quand elle est faite, et le chemin des 5 étapes en haut. Boutons « Continuer » d'une étape à l'autre. L'aperçu est rangé avec la liste des vidéos (ou à l'étape 4 quand il faut cadrer). Belle intro demandée à Claude pour chaque film, signalée dans l'appli, avec une case « Une idée pour l'intro ». Le bouton Retour pendant une préparation ne l'arrête plus. Contrôle complété : textes coupés, boutons trop petits, grands caractères, petit écran.
- V1.32 (02/01/2027) : la mise à jour est donnée directement à Android par l'application (session `PackageInstaller`, réponse dans `RetourInstallation.java`). Avant, elle était ouverte par l'appli qui gère les .apk, chez Manuel « Fichiers », qui restait bloquée et qu'il fallait arrêter de force. Une demande laissée en plan est abandonnée avant la suivante ; annulation et refus sont expliqués dans le panneau de la pastille.
- V1.31 (02/01/2027) : contrôle complet, puis corrections. Écran en 5 cartes indépendantes (classe `Etape`, chacune avec son contenu et un mot sur où on en est) ; messages et avancement dans un bandeau fixe en bas ; une ligne par vidéo à l'étape 5 (un appui montre ses fichiers). Voix : suivie fichier par fichier, rangée par heure, oubliée avec « Nouveau film », renvoyée si l'envoi est à refaire, annoncée dans le message (Claude n'écrit plus de texte quand elle est prête). Ordre ▲ ▼ gardé et donné à Claude. 1080p à 10 Mb/s au lieu de 16 (environ un tiers d'envois en moins). Retirés : réglage « 25 Mo », essai avec un seul fichier, bouton du texte en double. Essai : `essais/controle/` pilote l'appli de l'intérieur sur le téléphone simulé (une soixantaine de vérifications).
- V1.30 (02/01/2027) : bouton « Tout est là : créer le film » en haut de la liste des fichiers envoyés, avec confirmation ; il demande d'abord d'envoyer la voix si elle ne l'est pas.
- V1.29 (02/01/2027) : correction : la voix ajoutée après le dernier envoi ne pouvait pas partir. Bouton « Envoyer la voix à Claude » (puis « Renvoyer ») sous les fichiers audio quand il ne reste aucun .zip à envoyer.
- V1.28 (01/01/2027) : les fichiers audio s'affichent avec leur vrai nom (et non un identifiant msf:…).
- V1.27 (01/01/2027) : plusieurs fichiers audio possibles pour la voix, rangés avec ▲ ▼ (ordre d'envoi) et Retirer, dans la liste des fichiers envoyés. Ils partent tous ensemble avec le dernier envoi. Message si l'ajout est fait pendant une préparation.
- V1.26 (01/01/2027) : la demande à Claude l'autorise à ajouter de lui-même les explications, cartes, textes à l'écran ou images utiles, en restant fidèle aux faits, et à dire ce qu'il a ajouté.
- V1.25 (01/01/2027) : la voix est placée en haut de la liste des fichiers envoyés, en rouge, au lieu du bas.
- V1.24 (01/01/2027) : l'écran est découpé en 5 étapes plus courtes : 1 vidéos et photos, 2 voix et texte, 3 fiche du film, 4 préparer les fichiers, 5 envoyer. La voix figure dans la liste des fichiers envoyés, en rouge. Couleurs du 1.22 et voix dans la liste du 1.23 gardées.
- V1.23 (01/01/2027) : la voix figure dans la liste des fichiers, en rouge, « Partira avec le dernier envoi » puis « Envoyée » avec le voyant ✓.
- V1.22 (01/01/2027) : fichier audio de la voix en rouge (nom du fichier et boutons). Écran plus net : fond clair, titres de section en cartes blanches, bloc du haut en blanc. Versions 1.9 à 1.21 : pause, voyants, aperçu et miniatures, ordre par date de prise, ▲ ▼, étapes 1-2-3 repliables, liste des vidéos repliable, tout replié au départ. Pas encore testé sur un téléphone réel au moment de la publication.
- V1.8 (30/12/2026) : option « Présenter un village visité ce jour-là » (avant ou après la randonnée, durée au choix, la voix le raconte en un court passage) ; « Film en pause » : on garde les vidéos et photos déjà choisies, on ferme l'appli, et on ajoute le reste plus tard avec « Rajouter des vidéos ou des photos » ; « Fichiers par envoi » (5, 10 ou 20) : le film part en plusieurs fois, Claude attend le dernier envoi avant de commencer ; chaque fichier envoyé porte un voyant vert ✓ (un rond gris vide sinon), et un appui sur un fichier permet de le marquer à la main. Essai : `essais/essai.py` pilote l'appli sur le téléphone simulé avec de vraies petites vidéos (ffmpeg) et un faux destinataire (`essais/receveur/`, à la place de l'appli Claude) : il vérifie les messages, les envois de 3 et 3, les voyants et la pause.
- V1.7 (29/12/2026) : première version publiée ici. Nouvelle option « Montrer les animaux dont parle la voix » (photo libre de droits, dans la saison du film, fondue dans le paysage, auteurs cités), et mises à jour directement depuis l'application.
- V1.0 à V1.6 (décembre 2026) : envoyées directement à Manuel. Découpe sans perte, plusieurs vidéos à la fois, photos, fiche du film, bouton « Créer le texte pour l'audio », générique court.
