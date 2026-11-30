# Journal — Ma pièce en plus

## Identité
Appli pour **préparer la fermeture d'une terrasse** afin d'en faire une pièce : on saisit les cotes, l'appli dessine le **plan coté** et la **vue 3D**, calcule la **liste du matériel** et un **prix indicatif** (sans la pose). Maquette choisie par Manuel : **C, « le dossier du projet »** (tout visible sur l'accueil). Pensée pour le téléphone.
Version actuelle : **V2 · 30/11/2026** (affichée dans la pastille ↻ en haut de l'appli).

## Adresse
https://manuel-vigie.github.io/appli-manu/piece-en-plus/piece-en-plus.html

## Fichiers (tous dans ce dossier)
| Fichier | Rôle |
|---|---|
| `piece-en-plus.html` | L'appli entière (écrans, calculs, plan, 3D) |
| `piece-en-plus-manifest.webmanifest` | Nom, icônes, adresse de démarrage |
| `piece-en-plus-sw.js` | Mode hors connexion. Contient `CACHE = 'piece-en-plus-app-v2'` |
| `version.json` | Version et date lues par la pastille ↻ (voir CLAUDE.md) |
| `piece-en-plus-icon-*.png`, `-apple-touch-icon.png` | Icônes |

## Installer sur le téléphone (Android)
1. Ouvrir l'adresse ci-dessus **dans Chrome**.
2. Menu **⋮ → Installer l'application** (ou « Ajouter à l'écran d'accueil »).

## Ce que l'appli fait
- **Accueil** : vue 3D (glisser pour tourner ; Gauche / Face / Droite / Voir dedans), prix, tuiles Photos, Cotes, Plan 2D, Mairie, extrait du matériel. Au premier lancement : mesures d'exemple génériques (4 × 3 m, toit 2,60 → 2,35 m), signalées par un bandeau.
- **Cotes** : longueur, largeur, **hauteur contre la maison et hauteur devant** (toit en pente, pourcentage affiché) ; toit déjà là ou à faire ; sol ; murs en ossature bois (finition enduit ou bardage), alu et vitres ou parpaing ; chaque côté « à fermer » ou « mur déjà là » ; ouvertures (baie, porte vitrée, porte, fenêtre) avec taille et position ; **la maison derrière** (façade, portes et fenêtres) dessinée ou non. Signalements : ouvertures qui dépassent ou se chevauchent, devant plus haut que la maison, toit contre une fenêtre de la maison ; conseils : moins de 20 cm au-dessus d'une ouverture de façade, pente sous 5 %.
- **Plan 2D** : vue de dessus + chaque mur à fermer vu de dehors, avec les cotes. Impression / PDF (plans page 1, matériel page 2) et enregistrement du plan en image.
- **Matériel** : quantités et prix à l'unité **modifiables**, total, partage de la liste.
- **Photos** : appareil photo ou galerie, réduites à 1600 px. Simple aide-mémoire : **l'appli ne mesure rien sur les photos**.
- **Mairie** : repère selon la surface, cases à cocher (dont zone à risques et câbles, ajouts hors fiche), lien vers la fiche officielle (https://www.justice.fr/fiche/autorisation-urbanisme-deposer-construire-veranda, mise à jour du 11/04/2025, relevée le 30/11/2026 ; l'accord de copropriété ne vient pas de cette fiche).

## Charger un projet par un lien
`…/piece-en-plus.html#projet=<JSON encodé en base64 « URL »>` remplit les mesures sur le téléphone (champs : A, B, H, Hf, fermer, toit, sol, murs, fini, ouvertures, maison ; fonction `nettoyer()` qui contrôle tout). La partie après `#` n'est pas envoyée au serveur. Confirmation demandée si des mesures sont déjà saisies ; prix, cases et photos ne sont pas touchés. **Ne jamais écrire dans ce dépôt les mesures ou le lien d'un projet réel.**

## Où sont les données
**Uniquement dans le téléphone** : `localStorage` (clé `piece-en-plus-v1` : cotes, ouvertures, prix modifiés, cases cochées) et IndexedDB `piece-en-plus` (photos). Rien n'est envoyé en ligne ni stocké dans ce dépôt public. Vider les données de Chrome efface tout. Pas encore de sauvegarde, et un seul projet à la fois.

## Côté technique (pour Claude)
- Aucune bibliothèque : plan et 3D sont des SVG dessinés dans le code (3D : projection maison, faces peintes de l'arrière vers l'avant, valable pour une pièce rectangulaire vue de devant, lacet limité à ±75°).
- Calculs dans `materiel()`. Règles de départ : montants tous les 60 cm + 2 par ouverture (aucun au milieu des ouvertures de plus de 1,20 m), longueur selon la plus grande hauteur, un panneau et une plaque de plus au-delà de 2,50 m, côtés en trapèze, marge de 10 % sur les surfaces, poteaux alu tous les 1,20 m, 10 parpaings par m² + 5 %.
- **Les prix de départ sont des ordres de grandeur écrits dans le code, non relevés en magasin.** Les quantités sont une estimation, pas une étude (structure, poutre, fondations, étanchéité et isolation réglementaire non calculées).
- Les mesures enregistrées avec la V1 sont reprises (même clé) : hauteur devant = ancienne hauteur, bardage, maison non dessinée.
- `window.__piece` (materiel, total, donnees, problemes, conseils) sert aux essais automatiques.

## Historique
- 30/11/2026 · V2 : toit en pente (deux hauteurs), porte vitrée, grande baie, finition enduit, maison dessinée sur le plan, les vues et la 3D, conseils, projet chargeable par un lien.
- 30/11/2026 · V1 : première version (maquette C).
