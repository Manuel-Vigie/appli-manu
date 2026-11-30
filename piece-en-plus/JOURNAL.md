# Journal — Ma pièce en plus

## Identité
Appli pour **préparer la fermeture d'une terrasse** afin d'en faire une pièce : on saisit les cotes, l'appli dessine le **plan coté** et la **vue 3D**, calcule la **liste du matériel** et un **prix indicatif** (sans la pose). Maquette choisie par Manuel : **C, « le dossier du projet »** (tout visible sur l'accueil). Pensée pour le téléphone.
Version actuelle : **V1 · 30/11/2026** (affichée dans la pastille ↻ en haut de l'appli).

## Adresse
https://manuel-vigie.github.io/appli-manu/piece-en-plus/piece-en-plus.html

## Fichiers (tous dans ce dossier)
| Fichier | Rôle |
|---|---|
| `piece-en-plus.html` | L'appli entière (écrans, calculs, plan, 3D) |
| `piece-en-plus-manifest.webmanifest` | Nom, icônes, adresse de démarrage |
| `piece-en-plus-sw.js` | Mode hors connexion. Contient `CACHE = 'piece-en-plus-app-v1'` |
| `version.json` | Version et date lues par la pastille ↻ (voir CLAUDE.md) |
| `piece-en-plus-icon-*.png`, `-apple-touch-icon.png` | Icônes |

## Installer sur le téléphone (Android)
1. Ouvrir l'adresse ci-dessus **dans Chrome**.
2. Menu **⋮ → Installer l'application** (ou « Ajouter à l'écran d'accueil »).

## Ce que l'appli fait
- **Accueil** : vue 3D (glisser pour tourner ; Gauche / Face / Droite / Voir dedans), prix, tuiles Photos, Cotes, Plan 2D, Mairie, extrait du matériel. Au premier lancement : mesures d'exemple (4 × 3 × 2,50 m), signalées par un bandeau.
- **Cotes** : largeur, profondeur, hauteur ; toit déjà là ou à faire ; sol ; murs en ossature bois, alu et vitres ou parpaing ; chaque côté « à fermer » ou « mur déjà là » ; ouvertures (baie, fenêtre, porte) avec taille et position. Les ouvertures qui dépassent ou se chevauchent sont signalées.
- **Plan 2D** : vue de dessus + chaque mur à fermer vu de dehors, avec les cotes. Impression / PDF (plans page 1, matériel page 2) et enregistrement du plan en image.
- **Matériel** : quantités et prix à l'unité **modifiables**, total, partage de la liste.
- **Photos** : appareil photo ou galerie, réduites à 1600 px. Simple aide-mémoire : **l'appli ne mesure rien sur les photos**.
- **Mairie** : repère selon la surface, cases à cocher, lien vers la fiche officielle (https://www.justice.fr/fiche/autorisation-urbanisme-deposer-construire-veranda, mise à jour du 11/04/2025, relevée le 30/11/2026 ; l'accord de copropriété ne vient pas de cette fiche).

## Où sont les données
**Uniquement dans le téléphone** : `localStorage` (clé `piece-en-plus-v1` : cotes, ouvertures, prix modifiés, cases cochées) et IndexedDB `piece-en-plus` (photos). Rien n'est envoyé en ligne ni stocké dans ce dépôt public. Vider les données de Chrome efface tout. Pas encore de sauvegarde, et un seul projet à la fois.

## Côté technique (pour Claude)
- Aucune bibliothèque : plan et 3D sont des SVG dessinés dans le code (3D : projection maison, faces peintes de l'arrière vers l'avant, valable pour une pièce rectangulaire vue de devant, lacet limité à ±75°).
- Calculs dans `materiel()`. Règles de départ : montants tous les 60 cm + 2 par ouverture, marge de 10 % sur les surfaces, poteaux alu tous les 1,20 m, 10 parpaings par m² + 5 %.
- **Les prix de départ sont des ordres de grandeur écrits dans le code, non relevés en magasin.** Les quantités sont une estimation, pas une étude (structure, fondations, étanchéité et isolation réglementaire non calculées).
- `window.__piece` (materiel, total, donnees, problemes) sert aux essais automatiques.

## Historique
- 30/11/2026 · V1 : première version (maquette C).
