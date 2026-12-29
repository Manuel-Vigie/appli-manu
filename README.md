# appli-manu

Mes petites applis. Chaque dossier a son **JOURNAL.md** (adresse, fichiers, comment installer, mettre à jour, sauvegarder, pièges connus) et son **version.json** (version et date affichées par la pastille ↻ en haut de l'appli).
La marche à suivre pour Claude est dans **CLAUDE.md** ; les outils communs dans `outils/`.

| Appli | Adresse | Journal |
|---|---|---|
| Carnet de randonnée | https://manuel-vigie.github.io/appli-manu/carnet-randonnee/carnet-randonnee.html | [JOURNAL](carnet-randonnee/JOURNAL.md) |
| Rando 3D | https://manuel-vigie.github.io/appli-manu/rando-3d/rando-3d.html | [JOURNAL](rando-3d/JOURNAL.md) |
| Carnet de santé (coquille vide, aucune donnée) | https://manuel-vigie.github.io/appli-manu/carnet-sante/carnet-sante.html | [JOURNAL](carnet-sante/JOURNAL.md) |
| Carnet de rando (appli Android, ouvre le carnet et reçoit les photos de Mes Photos par « Partager ») | https://github.com/Manuel-Vigie/appli-manu/releases (fichier `CarnetRando.apk`, pas une page web) | [JOURNAL](carnet-android/JOURNAL.md) |
| Mes Photos (appli Android, remplaçante simple : range par date et regarde) | https://github.com/Manuel-Vigie/appli-manu/releases (fichier `MesPhotos.apk`, pas une page web) | [JOURNAL](mes-photos-android/JOURNAL.md) |
| Film Léger (appli Android : réduit les films pour WhatsApp, ou les coupe sans perte) | https://github.com/Manuel-Vigie/appli-manu/releases (fichier `FilmLeger.apk`, pas une page web) | [JOURNAL](film-leger-android/JOURNAL.md) |
| Découpeur vidéo (appli Android : prépare les vidéos et les photos d'un film et les envoie à Claude, avec la fiche du film) | https://github.com/Manuel-Vigie/appli-manu/tree/main/decoupeur-video (fichier `DecoupeurVideo.apk`, pas une page web) | [JOURNAL](decoupeur-video/JOURNAL.md) |
| Kymco CV3 (outil d'essai Android, non officiel : parle en Bluetooth au tableau de bord du scooter, remplaçante de l'appli Noodoe qui s'arrête le 01/01/2027 ; en essai sur le scooter de Manuel) | https://github.com/Manuel-Vigie/appli-manu/releases (fichier `KymcoCV3.apk`, pas une page web) | [JOURNAL](kymco-android/JOURNAL.md) |
| Suivi GitHub (place restante en pourcentage et bouton Nettoyer ; ne modifie rien) | https://manuel-vigie.github.io/appli-manu/suivi-github/suivi-github.html | [JOURNAL](suivi-github/JOURNAL.md) |
| Congés (compteurs de jours restants, calendrier, liste ; données sur le téléphone seulement) | https://manuel-vigie.github.io/appli-manu/conges/conges.html | [JOURNAL](conges/JOURNAL.md) |
| Mon chalet (courses et matériel pour la maison de montagne : armoire 3D à tiroirs, une liste à cocher dans chaque tiroir ; données sur le téléphone seulement) | https://manuel-vigie.github.io/appli-manu/chalet/chalet.html | [JOURNAL](chalet/JOURNAL.md) |
| Ma pièce en plus (fermer une terrasse : cotes, plan coté, 3D réaliste (dehors, structure, dedans ; terrain plat ou en montagne), structure en bois ou en acier et montage pas à pas, matériel expliqué et fiche d'achat par article (tailles, poids, vis), liste de courses par rayon à cocher, prix indicatif, repères mairie ; données sur le téléphone seulement) | https://manuel-vigie.github.io/appli-manu/piece-en-plus/piece-en-plus.html | [JOURNAL](piece-en-plus/JOURNAL.md) |

## Règles
- Un dossier par appli, noms sans espaces ni accents, adresse du type `…/NOM/NOM.html`.
- **Dépôt public : jamais de données personnelles ni de sauvegardes** (albums, santé).
- Avant de déplacer un fichier : vérifier quelle appli l'utilise, puis corriger les noms dans son `sw.js` et son manifest.
- À chaque mise à jour d'une appli : changer le nom de cache dans son `sw.js`.
- Chaque modification importante : ajouter une ligne à l'**Historique** du journal.

## À ranger
Fichiers encore à la racine, envoyés le 02/10/2026 : copie de Rando 3D (`index.html`, `manifest.webmanifest`, `sw.js`, icônes, `rando-3d-pwa.zip`) et copie V9 du carnet de rando (`carnet-de-rando.html`, `carnet-sw.js`, `carnet-manifest.webmanifest`, icônes `carnet-icone-*`). À supprimer seulement après accord de Manuel.

L'appli **Vigie** est dans un autre dépôt privé (`Vigie-depo`).
