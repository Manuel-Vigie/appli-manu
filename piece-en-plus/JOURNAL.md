# Journal — Ma pièce en plus

## Identité
Appli pour **préparer la fermeture d'une terrasse** afin d'en faire une pièce : on saisit les cotes, l'appli dessine le **plan coté** et la **vue 3D**, calcule la **liste du matériel** et un **prix indicatif** (sans la pose). Maquette choisie par Manuel : **C, « le dossier du projet »** (tout visible sur l'accueil). Structure (V5) : Manuel a choisi les trois maquettes (3D complète, montage pas à pas, mur par mur). Acier (V6) : Manuel voulait comparer bois et acier ; entre « gros tubes et panneaux » (A) et « même dessin que le bois, en profilés acier » (B), il a finalement choisi **B**, avec un **toit en bac acier isolé de 10 cm**. Pensée pour le téléphone.
Version actuelle : **V8 · 30/11/2026** (affichée dans la pastille ↻ en haut de l'appli).

## Adresse
https://manuel-vigie.github.io/appli-manu/piece-en-plus/piece-en-plus.html

## Fichiers (tous dans ce dossier)
| Fichier | Rôle |
|---|---|
| `piece-en-plus.html` | L'appli entière (écrans, calculs, plan, dessins de repli) |
| `piece-3d.js` | La 3D réaliste (three.js r187 inclus, licence MIT en tête), chargée à la demande et gardée pour le hors-ligne |
| `outils-3d/vue3d.js`, `outils-3d/LISEZMOI.md` | Source lisible de `piece-3d.js` et façon de le reconstruire |
| `piece-en-plus-manifest.webmanifest` | Nom, icônes, adresse de démarrage |
| `piece-en-plus-sw.js` | Mode hors connexion. Contient le nom du cache (posé par `outils/poser-pastille.py`) |
| `version.json` | Version et date lues par la pastille ↻ (voir CLAUDE.md) |
| `piece-en-plus-icon-*.png`, `-apple-touch-icon.png` | Icônes |

## Installer sur le téléphone (Android)
1. Ouvrir l'adresse ci-dessus **dans Chrome**.
2. Menu **⋮ → Installer l'application** (ou « Ajouter à l'écran d'accueil »).

## Ce que l'appli fait
- **Accueil** : **3D réaliste** (V8) : **Façade finie** (enduit, tuiles, bac imitation tuile, gouttière, menuiseries anthracite, volets, ombres, jardin), **Structure** (en ossature bois ou acier : vraies pièces, couleurs des familles, cotes posées, touchez une pièce = son nom et sa longueur ; nombre de pièces par famille) et **Dedans** (à hauteur d'yeux, dos au mur opposé : Baie / Gauche / Droite / Côté maison, glisser pour regarder). Un doigt tourne, deux doigts zooment ; boutons Gauche / Face / Droite / Dessus. Sans WebGL : les anciens dessins (SVG et canvas) reviennent tout seuls ; prix, carte **Bois ou acier ?** (les deux prix et le nombre de pièces ; un appui change la matière), tuiles Photos, Cotes, Plan 2D, Montage, Mur par mur, Mairie, extrait du matériel. Au premier lancement : mesures d'exemple génériques (4 × 3 m, toit 2,60 → 2,35 m), signalées par un bandeau.
- **Cotes** : longueur, largeur, **hauteur contre la maison et hauteur devant** (toit en pente, pourcentage affiché) ; toit déjà là ou à faire ; sol ; murs en ossature bois ou acier (finition enduit ou bardage), alu et vitres ou parpaing ; chaque côté « à fermer » ou « mur déjà là » ; ouvertures (baie, porte vitrée, porte, fenêtre) avec taille et position ; **la maison derrière** (façade, portes et fenêtres) dessinée ou non, pièce placée **à gauche, au centre ou à droite** vue de face (largeur de la maison cotée sur le plan et la façade). Signalements : ouvertures qui dépassent ou se chevauchent, devant plus haut que la maison, toit contre une fenêtre de la maison ; conseils : moins de 20 cm au-dessus d'une ouverture de façade, pente sous 5 %.
- **Plan 2D** : vue de dessus + chaque mur à fermer vu de dehors, avec les cotes. Impression / PDF (plans page 1, matériel page 2) et enregistrement du plan en image.
- **Montage pas à pas** (bois ou acier, choix en haut) : 6 étapes en 3D réaliste (pièces de l'étape en doré, touchez une pièce pour son nom) (bas des murs, montants, poutre et haut des murs, panneaux, toit en bac acier, finitions) ; une étape « chevrons » en plus seulement au-delà de 3,50 m de profondeur. La nouveauté en doré, gestes, avertissements, pièces à préparer. Avec un toit existant : 5 étapes, sans poutre ni toit.
- **Mur par mur** (bois ou acier) : chaque mur à fermer dessiné à plat vu de dehors, montants numérotés, distances (depuis la maison, ou le coin gauche pour la façade) et longueurs de coupe, autres pièces du mur.
- **Le matériel expliqué** (V7, maquettes B + A choisies : Manuel n'est pas du métier) : onglets Murs, Toit, Sol, Ouvertures ; dessin en couches (murs bois ou acier, sol) ou toit vu de côté, numéros à toucher ; **une fiche par article** avec dessin, « C'est quoi ? », « À quoi ça sert ? », « Au magasin, demandez », quantité et prix du projet, conseil de pose, lien « Voir des photos sur internet » (recherche d'images, il faut internet), Précédent / Suivant. Accès : tuile large de l'accueil et bouton de l'écran Matériel. Textes simplifiés : ils ne remplacent pas les notices.
- **Matériel** : quantités et prix à l'unité **modifiables**, total, partage de la liste.
- **Photos** : appareil photo ou galerie, réduites à 1600 px. Simple aide-mémoire : **l'appli ne mesure rien sur les photos**.
- **Mairie** : repère selon la surface, cases à cocher (dont zone à risques et câbles, ajouts hors fiche), lien vers la fiche officielle (https://www.justice.fr/fiche/autorisation-urbanisme-deposer-construire-veranda, mise à jour du 11/04/2025, relevée le 30/11/2026 ; l'accord de copropriété ne vient pas de cette fiche).

## Charger un projet par un lien
`…/piece-en-plus.html#projet=<JSON encodé en base64 « URL »>` remplit les mesures sur le téléphone (champs : A, B, H, Hf, fermer, toit, sol, murs, fini, ouvertures, maison ; fonction `nettoyer()` qui contrôle tout). La partie après `#` n'est pas envoyée au serveur. Confirmation demandée si des mesures sont déjà saisies ; prix, cases et photos ne sont pas touchés. **Ne jamais écrire dans ce dépôt les mesures ou le lien d'un projet réel.**

## Où sont les données
**Uniquement dans le téléphone** : `localStorage` (clé `piece-en-plus-v1` : cotes, ouvertures, prix modifiés, cases cochées) et IndexedDB `piece-en-plus` (photos). Rien n'est envoyé en ligne ni stocké dans ce dépôt public. Vider les données de Chrome efface tout. Pas encore de sauvegarde, et un seul projet à la fois.

## Prix relevés (en ligne, le 30/11/2026, TTC, à rafraîchir si on les redemande)
| Poste | Relevé | Prix dans l'appli | Source |
|---|---|---|---|
| Porte-fenêtre alu anthracite 215 × 90 | 509 € | 263 €/m² (510 €) | [Leroy Merlin](https://www.leroymerlin.fr/produits/porte-fenetre-alu-essentiel-h-215xl-90-cm-1-vt-tirant-gauche-gris-anthracite-83512112.html) |
| Baie alu 3 vantaux 4,00 × 2,15 | pas de prix affiché pour cette taille ; env. 2 000 à 3 500 € (estimation) | 290 €/m² (2 500 €) | [Leroy Merlin](https://www.leroymerlin.fr/produits/menuiserie/baie-vitree/baie-vitree-coulissante/baie-vitree-aluminium/baie-vitree-240-x-215-p.html), [Brico-Fenêtre](https://www.brico-fenetre.com/fr_FR/p/baie-coulissante-alu-gamme-titans-3-vantaux-3-rails) |
| Montant 45 × 145, 3 m / 4 m | 18,90 à 20,90 € / 25 € | 20 € / 26 € | [Bricoman](https://www.bricoman.fr/gros-oeuvre/charpentes-ossatures-bois-et-accessoires/ossatures-bois/bois-ossature-classe-2/montant-ossature-bois-45x145-p.html), [Tecnomat](https://www.tecnomat.fr/produits/bois-ossature-sec-long-3-m-45x145-mm-classe-2-sapin-traite-834806.html) |
| Lisse traitée classe 4 | 22,90 € les 3 m | 30 € les 4 m (déduit) | [Tecnomat](https://www.tecnomat.fr/produits/bois-ossature-sec-long-3-m-45x145-mm-classe-4-pin-traite-889910.html) |
| Isolant fibre de bois 145 mm | 15,93 €/m² | 16 € | [Brico Dépôt](https://www.bricodepot.fr/p/3434550684491/lot-de-4-panneaux-d-isolant-en-fibres-de-bois-r-3-80-1220-x-575-mm-ep-145-mm) |
| Pare-pluie / pare-vapeur | 1,59 / 2 €/m² | 2 / 2 € | [Brico Dépôt](https://www.bricodepot.fr/p/3434551864007/ecran-sous-toiture-et-pare-pluie-sop-ecran-et-hpv-r2-50-x-1-5-m), [Castorama](https://www.castorama.fr/pare-vapeur-soprema-20-x-1-5-m-vendu-au-rouleau-/3434550720335_CAFR.prd) |
| Enduit sur ossature bois (matériaux) | 30 à 75 €/m² | 50 € | [Cobemat](http://www.cobemat.fr/enduire-sur-du-bois) |
| Plaque BA13 2,50 × 1,20 | 7,95 € | 8 € | [Brico Dépôt](https://www.bricodepot.fr/p/3334160411374/plaque-de-platre-ba13-250-cm-x-120-cm-epaisseur-1-25-cm-bords-amincis) |
| Poutre lamellé-collé 120 × 320, 6 m | 226,85 € (section à calculer) | env. 40 €/m de long | [Prix de gros](https://www.prix-de-gros.com/fr/p/poutre-120-x-320-mm-x-6-m-lamelle-colle/r/plc120320600) |
| Bac acier isolé de toit (imitation tuile 60-80 mm ; 100 mm) | 60 à 85 €/m² ; 100 mm uni 45 à 47 €/m² ([HelloPro](https://conseils.hellopro.fr/guide-de-prix-d-un-panneau-sandwich-de-toiture-2785.html)) | 60 € | [Savegaia](https://savegaia.fr/panneau-sandwich-toiture-imitation-tuile/), [Isotuiles](https://isotuiles.fr/blogs/conseils-pratiques/prix-toiture-panneaux-sandwich-m2) |
| Gouttière anthracite (profil 4 m, descente, raccords) | 19,90 € le profil | 22 €/m (ensemble estimé) | [Brico Dépôt](https://www.bricodepot.fr/p/8011031257884/profil-de-gouttiere-demi-ronde-pvc-gris-anthracite-developpe-25-4-metres) |
| Lambourde de plancher, 3 m | 9,99 € les 2,40 m en 45 × 70, soit 4,16 €/m | 4 €/m (12 € les 3 m), estimé pour une section 45 × 95 à 50 × 100 | [Brico Dépôt](https://www.bricodepot.fr/p/3663602948575/lambourde-bois-adda-l-2-40-m-section-70-x-45-mm) |
| Dalle OSB de plancher 18 mm | 10,17 €/m² | 10 € | [Castorama](https://www.castorama.fr/dalle-osb3-plancher-250x-62-5cm-ep-18mm-vendu-au-panneau-/5450454466627_CAFR.prd) |
| Stratifié AC4 / sous-couche | 12,90 / 1 €/m² | 13 / 1 € | [Brico Dépôt](https://www.bricodepot.fr/p/5063022038418/sous-couche-2-mm-20-m-l-2000cm-x-l-100cm) |

**Acier (V6)** : aucun prix public français trouvé pour des profilés galvanisés **porteurs** (les montants M48 / M70 des magasins sont pour cloisons de plâtre). Estimations d'après des tubes acier de poids voisin (80 × 40 × 2 à 9,51 €/m, [Le Comptoir du Métal](https://le-comptoir-du-metal.fr/acier/tube-acier/tube-rectangle-acier/)) : montants 150 mm 9 €/m, rails 32 € les 4 m, poutre env. 40 €/m (à calculer), isolant rigide contre les ponts thermiques 12 €/m², visserie 7 €/m² de mur.

**Portée du toit** : panneau isolé 100 mm sur deux appuis, jusqu'à 3,50 m par vent modéré (2,92 m à 100 daN/m² en soulèvement) d'après la [fiche Maukatherm T iQ+](https://medias.bigmat.fr/data_medias/medias_finaux/documents/3700434337983-2gGMaMIMrM.pdf). À confirmer avec la notice du panneau acheté.

Non relevés (estimés) : OSB 12 mm, tasseaux, visserie, lambourde, chevrons, étanchéité, fixations, plinthes, bardage, alu, parpaing, porte pleine, fenêtres. Repère « clé en main » : extension ossature bois 1 200 à 2 500 €/m² ([source](https://simulateur-prix-construction-maison.fr/extension-maison/)).

## Côté technique (pour Claude)
- **Vue 3D (V8)** : `piece-3d.js` = `outils-3d/vue3d.js` + three.js r187 assemblés avec esbuild (voir `outils-3d/LISEZMOI.md`) ; textures dessinées dans le code (aucune image), ombres, rendu seulement quand on bouge. L'appli le charge à la demande (`charger3D`), lui passe `donnees3D()` (cotes, ouvertures ajustées, maison, pièces de `ossature()` avec couleur de famille et nom) et le libère en changeant d'écran (`fermer3D`, un seul contexte WebGL). Repère : x façade, y vers l'avant, z haut → three.js (x, z, y). La maison est dessinée avec 8 m de profondeur et un toit à deux pentes à 32 % (simple décor). Si WebGL ou le fichier manque : dessins de repli ci-dessous.
- Dessins de repli (et Plan) sans bibliothèque. Plan et façade finie : SVG dessinés dans le code (faces peintes de l'arrière vers l'avant). Structure : `ossature()` fabrique les pièces (blocs à 8 sommets, avec étape de montage), `rendu()` les dessine sur un canvas avec un tampon de profondeur ; dessin allégé pendant qu'on tourne. Lacet limité à ±75°.
- Bois et acier (`D.murs`) partagent la géométrie : seules changent couleurs, noms, prix (`bois.*` / `acier.*`) et gestes. Chevrons et plafond en plâtre seulement si le toit est à faire et `B > PORTEE_BAC` (3,50 m).
- Règles de l'ossature dessinée (**principe, pas une étude**) : sections 45 × 145, montants tous les 60 cm, jambages doublés au-delà de 1,20 m d'ouverture, façade avec poutre (hauteur dessinée 12 à 30 cm selon la place) si le toit est à faire, côtés avec double lisse haute en pente, chevrons (le cas échéant) comme dans le matériel, lambourdes tous les 40 cm avec deux planches de rive. Les longueurs de coupe sont théoriques : à vérifier sur place.
- Calculs dans `materiel()`. Règles de départ : montants tous les 60 cm + 2 par ouverture (aucun au milieu des ouvertures de plus de 1,20 m), longueur selon la plus grande hauteur, un panneau et une plaque de plus au-delà de 2,50 m, côtés en trapèze, marge de 10 % sur les surfaces, poteaux alu tous les 1,20 m, 10 parpaings par m² + 5 %.
- Prix de départ : voir « Prix relevés » ci-dessous ; les petites fournitures restent estimées. Sol refait = lambourdes + plancher OSB + isolant + stratifié + sous-couche + plinthes. Les quantités sont une estimation, pas une étude (structure, poutre, fondations, étanchéité et isolation réglementaire non calculées).
- Les mesures enregistrées avec la V1 sont reprises (même clé) : hauteur devant = ancienne hauteur, bardage, maison non dessinée.
- Matériel expliqué : tableau `FICHES` (reliées aux lignes de `materiel()` par `cles`), dessins SVG dans `DESSINS`. **Tout nouvel article du matériel doit avoir sa fiche** (les essais le vérifient).
- `window.__piece` (fiches, lignesDe, planFiches, resume, ossature, materiel, total, donnees, problemes, conseils) sert aux essais automatiques.

## Historique
- 30/11/2026 · V8 : 3D réaliste (three.js en local) : façade finie, structure (toucher une pièce), vue de l'intérieur ; montage pas à pas en 3D ; anciens dessins gardés en repli.
- 30/11/2026 · V7 : « Le matériel expliqué » (dessins en couches et une fiche par article, bois, acier, alu, parpaing, toit, sol, ouvertures).
- 30/11/2026 · V6 : ossature acier (même dessin que le bois) avec comparaison des prix ; toit en bac acier isolé de 10 cm, chevrons et plafond retirés jusqu'à 3,50 m de profondeur (bois comme acier).
- 30/11/2026 · V5 : structure en bois en 3D sur l'accueil, écrans Montage pas à pas et Mur par mur, lambourdes de plancher ajoutées au matériel (elles manquaient).
- 30/11/2026 · V4 : vue 3D de départ prise du côté où la maison dépasse le plus (le bout de façade libre était caché par la pièce).
- 30/11/2026 · V3 : prix relevés en ligne, plancher isolé, place de la pièce (gauche, centre, droite), largeur de la maison cotée sur la façade, liste des postes non compris.
- 30/11/2026 · V2 : toit en pente (deux hauteurs), porte vitrée, grande baie, finition enduit, maison dessinée sur le plan, les vues et la 3D, conseils, projet chargeable par un lien.
- 30/11/2026 · V1 : première version (maquette C).
