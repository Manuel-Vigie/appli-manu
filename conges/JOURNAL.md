# Journal — Congés

## Identité
Appli pour **suivre mes congés** : combien de jours il reste (un anneau par compteur : congés payés, RTT…), le prochain congé en grand, un calendrier du mois et la liste de ce qui est posé. Pensée pour le téléphone, elle marche aussi sur PC.
Version actuelle : **V28 · 07/12/2026** (affichée dans la pastille ↻ en haut de l'appli).

## Adresse
https://manuel-vigie.github.io/appli-manu/conges/conges.html

## Fichiers (tous dans ce dossier)
| Fichier | Rôle |
|---|---|
| `conges.html` | L'appli entière |
| `conges-manifest.webmanifest` | Nom, icônes, adresse de démarrage (`start_url`) |
| `conges-sw.js` | Mode hors connexion : garde seulement l'enveloppe de l'appli. Contient `CACHE = 'conges-app-v28'` |
| `version.json` | Version et date lues par la pastille ↻ (voir CLAUDE.md) |
| `conges-icon-192.png`, `-512.png`, `-masque-512.png`, `conges-apple-touch-icon.png` | Icônes (soleil sur la mer) |

## Installer sur le téléphone (Android)
1. Ouvrir l'adresse ci-dessus **dans Chrome** (jamais depuis un fichier du dossier Téléchargements : une page ouverte comme fichier ne peut pas s'installer).
2. Menu **⋮ → Installer l'application** (ou « Ajouter à l'écran d'accueil »).

## Ce que l'appli fait
- **Apparence (maquette « A : compacte », choisie par Manuel)** : en-tête « Mes congés » avec, à droite, l'année (‹ 2026 ›) et les réglages ; bandeau « prochain congé » bas ; compteurs en **tuiles 2 par 2** (petit anneau, nom, « sur N », une ligne par info, en trois couleurs : « N pris » en orange, « N prévus » en couleur d'accent, « N au CET » dans la couleur du compteur CET) ; la tuile CET prend la couleur du compteur CET (bordure, fond léger, nom et note ; l'anneau plein = jours disponibles) ; liens « Mon bilan » et « Verser dans le CET » sous les tuiles ; calendrier visible dès l'ouverture (jours un peu moins hauts).
- **Compteurs** : au départ « Congés annuels » (22,5 jours), « RTT » (6) et « Ancienneté » (3), les vrais chiffres de Manuel ; nom, couleur, jours acquis et report réglables, jusqu'à 8 compteurs. Anneau = pris (plein) + prévus (clair) + reste.
- **Poser des congés** (bouton en bas, ou sur le calendrier : toucher le premier jour — il se colore et un bandeau apparaît —, puis le dernier jour, même dans un autre mois ; « Un seul jour » ou retoucher le même jour = un jour ; « Annuler » efface le choix ; un jour déjà posé rouvre ce congé) : compteur, dates du/au, demi-journée possible (après-midi du premier jour, matinée du dernier), note. Le nombre de jours décomptés et le solde restant s'affichent en direct. **Partager entre deux compteurs** (case dans la fenêtre) : on choisit le compteur du début du congé, le 2e compteur de la fin et le nombre de jours pris sur ce 2e compteur (par pas d'un demi-jour). Exemple : une semaine = 2 jours « Congés annuels » puis 3 jours « Ancienneté ». Le calendrier montre chaque jour dans la couleur de son compteur (jour coupé en deux couleurs si un jour est partagé), la liste montre « Congés annuels 2 j + Ancienneté 3 j ». Dans les données : `c2` (2e compteur) et `n2` (jours sur le 2e). Un congé de moins d'1 jour ne peut pas être partagé. Un congé qui chevauche un autre ou qui ne contient que des week-ends/fériés ne peut pas être enregistré ; un dépassement du solde est signalé mais permis.
- **Semaine de 4,5 jours** (Réglages › « Ta semaine de travail », ex. « 4,5 jours : vendredi à demi ») : on choisit le jour où l'on ne travaille qu'une demi-journée ; ce jour-là ne compte que pour 0,5 dans les congés (calendrier en demi-teinte). Réglage global : il s'applique aussi aux congés déjà posés. 1,5 jour = du lundi au mardi avec « Premier jour : seulement l'après-midi » (ou mardi « seulement la matinée »).
- **CET (compte épargne temps)** : compteur « épargne » (case « Compte épargne temps (CET) » sur chaque compteur, réglages). Son solde est un stock qui ne repart pas à zéro chaque année : « Jours déjà dans le CET » = solde de départ ; chaque congé posé sur le CET est déduit, toutes années confondues. Ajouté une seule fois aux données existantes (clé `cetAjoute`), à 0 jour ; un compteur déjà nommé « CET » est reconnu.
- **Verser des jours dans le CET** (bouton sur la carte CET de l'accueil ; clé `versements` : `{id, de, vers, n, date}`) : on choisit combien de jours prendre sur chaque compteur annuel (bouton « Tout » = tout ce qui reste). Ces jours sont retirés du compteur source (année de la date du versement, affichés « versés au CET ») et ajoutés au CET (cumul toutes années). Les versements s'annulent depuis la même fenêtre (confirmation en deux touches) et sont listés sur l'accueil (« Versés au CET »).
- **Déjà pris avant l'appli** (Réglages, par compteur et par année, clé `periodes[année][compteur].dejaPris`) : jours déjà consommés avant d'utiliser l'appli ; ils comptent dans « pris » sans toucher aux jours acquis des autres années.
- **Mon bilan** (lien sous les compteurs de l'accueil, ou toucher une ligne « Pris avant l'appli » / « Déjà dans le CET » de la liste) : une feuille unique pour l'année affichée avec, par compteur, « Déjà pris » et « Versés au CET », plus « Jours déjà dans le CET ». Rien n'est posé sur le calendrier. Le versement créé par le bilan a un identifiant fixe (`b` + compteur + année) : on le modifie sans jamais créer de doublon, et on ne peut pas descendre sous ce qui a été versé à la main. **Lien de pré-remplissage** : `conges.html#bilan&p.<id>=<jours déjà pris>&v.<id>=<jours versés>&cet=<jours déjà dans le CET>` (ex. `#bilan&p.cp=14&p.rtt=0.5&cet=33&v.cp=4.5`, ids = `cp`, `rtt`, `anc`) ouvre la feuille remplie pour l'année en cours ; rien n'est enregistré avant « Enregistrer ». Les chiffres ne sont jamais dans le dépôt, seulement dans le lien donné à Manuel.
- **Liste sous le calendrier**, en **menus déroulants** (`<details class="bloc">`, fermés au départ, l'état ouvert/fermé est gardé tant que l'appli reste ouverte) : « À venir », « Déjà pris » (congés posés), « Pris avant l'appli » (une ligne par compteur) et « CET » (chaque versement + les jours de départ), chacun avec son résumé à droite (nombre de congés ou de jours) et **sa couleur** (liseré à gauche, fond et bord teintés, flèche : variable `--tc` posée sur le `<details>`) : « À venir » = couleur d'accent, « Déjà pris » = rose `#d4659d`, « Pris avant l'appli » = orange (`--sun`), « CET » = la couleur du compteur CET.
- **Calcul** : dimanches et jours fériés français (Pâques, Ascension, Pentecôte calculés) jamais comptés ; samedis comptés seulement en mode « jours ouvrables » (Réglages). « Pris » = jusqu'à aujourd'hui inclus, « prévus » = après aujourd'hui.
- **Année de congés** : civile par défaut ; réglable (ex. juin → mai) dans Réglages. Les flèches du haut passent d'une année à l'autre. Le report est saisi par année (lien « Reprendre le solde de l'année précédente » quand l'année d'avant contient des congés).
- **Calendrier du mois** (fond toujours gris clair `#d6dadf`, même si le téléphone est en mode sombre : variables CSS redéfinies sur `#calendrier`) : jours de congé en couleur (demi-journée = moitié), week-end/fériés d'un congé en teinte claire, case rouge remplie = jour férié (avec une barre de la couleur du congé en bas s'il tombe pendant un congé), cercle = aujourd'hui.
- **Relief 3D (V27, renforcé en V28)** : tout en CSS, sans bibliothèque 3D, dans le bloc « V28 : relief 3D prononcé » à la fin du `<style>` : dessus bombé et brillant (`--dome` : reflet en haut, ombre en bas), forte épaisseur sous les cartes/tuiles/boutons/tiroirs (celle des tiroirs prend leur couleur), anneaux avec disque bombé, champs en creux, jours du calendrier en tuiles bombées (`--ext` = épaisseur ; les jours vides restent à plat) et calendrier couché en perspective (`.cal` rotateX 8°). Au toucher les cartes s'enfoncent et s'inclinent (`:active`) ; tout est désactivé si le téléphone demande moins d'animations. Les couleurs et les fonctions n'ont pas changé. Pour atténuer : réduire les `0 6px 0` / `0 7px 0` (épaisseur) et `.cal { transform }`.
- **Plafond du CET : 60 jours** (`PLAFOND_CET`) : on ne peut pas verser plus que la place libre (60 − jours restants dans le CET) ni dans « Verser dans le CET » (le bouton « Tout » s'arrête à la place libre) ni dans « Mon bilan » (enregistrement bloqué avec un message) ; le réglage « Jours déjà dans le CET » est limité à 60. La tuile CET affiche « limite 60 j » (ou « plein »). Les jours consommés libèrent de la place.
- **Nouvelle année de congés** (Réglages › « Nouvelle année de congés », bouton « Démarrer la nouvelle année », confirmation en deux touches) : on choisit le mois de début (par défaut le mois où commence déjà l'année de congés) ; la nouvelle année commence le 1er de ce mois le plus proche de demain. Le bouton règle `debut` (mois de début de l'année de congés) et mémorise `anneeEnCours` (clé de la nouvelle année) pour afficher tout de suite la nouvelle année, même si son premier jour n'est pas encore arrivé (`cleCourante()` = la plus grande de cette clé et de l'année d'aujourd'hui). Les compteurs annuels repartent de leurs jours acquis, sans report ni « déjà pris » ; le CET n'est pas touché (stock cumulé, sans date de fin). Changer le mois de début dans les réglages remet `anneeEnCours` à vide.
- **Sauvegarde** (Réglages) : « Sauvegarder » télécharge un fichier `conges-sauvegarde-AAAA-MM-JJ.json` ; « Restaurer » le relit ; « Tout effacer » (confirmation en deux touches).

## Où sont les données
**Uniquement dans le navigateur du téléphone** (`localStorage`, clé `conges-donnees-v1`). Rien n'est envoyé en ligne et **rien n'est dans ce dépôt public**. Conséquence : vider les données de Chrome efface les congés → faire une sauvegarde de temps en temps. Les données ne se partagent pas entre téléphone et PC (passer par la sauvegarde).

## Mettre à jour
1. Modifier `conges.html`.
2. Mettre à jour `version.json` (version, date, nouveautés, `sw.cache`) puis lancer `python3 outils/poser-pastille.py conges`.
3. Sur le téléphone : toucher la pastille ↻ en haut → **Actualiser**.

## Pièges connus
- La pastille ↻ est en haut à droite : la page laisse 52 px de marge en haut pour qu'elle ne cache aucun bouton.
- Les jours fériés d'Alsace-Moselle (Vendredi saint, 26 décembre) ne sont pas pris en compte.
- Le nombre de jours acquis saisi sert aussi de valeur de départ pour les années suivantes ; les années déjà réglées gardent leur propre valeur.

## Historique
- 26/11/2026 — V1 : première version (compteurs, calendrier, liste, réglages, sauvegarde). Cache conges-app-v1.
- 26/11/2026 — V2 : compteurs de départ réglés sur les vrais chiffres de Manuel (22,5 / 6 / 3). Si l'appli avait déjà été ouverte avec les anciens compteurs de départ (25 / 0), jamais modifiés et sans congé posé, ils sont remplacés automatiquement. Cache conges-app-v2.
- 26/11/2026 — V3 : à la demande de Manuel (« différencier les annuels avec l'ancienneté »), un congé peut être partagé entre deux compteurs (jours du début sur le 1er, jours de la fin sur le 2e). Cache conges-app-v3.
- 26/11/2026 — V4 : dans « Poser des congés » (et dans le choix du deuxième compteur), chaque compteur affiche son solde (« reste 22,5 j »). Cache conges-app-v4.
- 26/11/2026 — V5 : semaine de 4,5 jours (demi-journée libre au choix dans les réglages, comptée 0,5). Cache conges-app-v5.
- 26/11/2026 — V6 : jours fériés en case remplie (jaune) au lieu d'un point ; teinte des week-ends/fériés d'un congé plus marquée. Cache conges-app-v6.
- 26/11/2026 — V7 : calendrier toujours blanc (couleurs du mode clair), même quand le téléphone est en mode sombre, à la demande de Manuel. Cache conges-app-v7.
- 26/11/2026 — V8 : jours fériés du calendrier en rouge (`--ferie` #d6303f, texte blanc) au lieu du jaune. Cache conges-app-v8.
- 26/11/2026 — V9 : fond du calendrier en gris clair (`--panel` #e4e7ea, week-ends #d4d9dd) au lieu du blanc, moins éblouissant. Cache conges-app-v9.
- 26/11/2026 — V10 : bouton « Poser des congés » plus petit et plus discret (44 px, ombre légère, teinte adoucie en mode sombre) ; gris du calendrier un peu plus foncé (`--panel` #d6dadf, week-ends #c4cacf). Cache conges-app-v10.
- 26/11/2026 — V11 : compteur CET (compte épargne temps), solde cumulé sans remise à zéro annuelle, ajouté automatiquement (0 jour) aux données existantes. Cache conges-app-v11.
- 26/11/2026 — V12 : versement de jours dans le CET (compteurs annuels → CET, annulable) et champ « Déjà pris avant l'appli » dans les réglages. Cache conges-app-v12.
- 26/11/2026 — V13 : « Mon bilan » (jours déjà pris, CET et versements sur une feuille, avec lien de pré-remplissage) ; la liste affiche « Pris avant l'appli » et le CET avec son total. Cache conges-app-v13.
- 26/11/2026 — V14 : poser un congé directement sur le calendrier en touchant le premier puis le dernier jour. Cache conges-app-v14.
- 26/11/2026 — V15 : la liste sous le calendrier est rangée dans des menus déroulants ; correction d'une balise en trop qui faisait sortir « 1 j » de la carte d'un congé. Cache conges-app-v15.
- 26/11/2026 — V16 : nouvelle apparence (maquette A choisie par Manuel) : compteurs en tuiles, année à côté des réglages, bandeau plus bas, calendrier visible dès l'ouverture. Cache conges-app-v16.
- 26/11/2026 — V17 : « N pris » affiché sur chaque tuile de compteur, en orange (demande de Manuel). Cache conges-app-v17.
- 26/11/2026 — V18 : le CET a sa propre couleur sur sa tuile (demande de Manuel) ; la couleur suit celle choisie dans Réglages. Cache conges-app-v18.
- 26/11/2026 — V19 : sur les tuiles, pris / prévus / au CET chacun sur sa ligne et dans sa couleur (orange / accent / couleur du CET) pour les distinguer (demande de Manuel). Cache conges-app-v19.
- 26/11/2026 — V20 : calendrier en teinte « lin » (maquette 6 choisie par Manuel) : fond beige, jours de congé en teintes sourdes (couleur du compteur mélangée au lin), jours fériés rose poudré, texte sombre. Cache conges-app-v20.
- 26/11/2026 — V21 : calendrier dans le même bleu turquoise que le panneau principal (maquette 16 choisie par Manuel) : week-ends en tuiles blanches à chiffres noirs, jours de congé dans la couleur « lumineuse » de leur compteur (calcul oklch, repli color-mix) avec liseré blanc, férié rose, aujourd'hui en double anneau, premier jour choisi en jaune soleil, pastilles de la légende dans les mêmes couleurs. Cache conges-app-v21.
- 26/11/2026 — V22 : cases de congé du calendrier dans la couleur EXACTE du cercle de leur compteur (maquette 22 choisie par Manuel) ; seule une couleur trop proche du turquoise du fond (distance RVB < 80, classes pc/pc2) est éclaircie ; texte noir ou blanc choisi selon le contraste ; jours fériés en rouge plus franc (#e0454f, texte blanc). Cache conges-app-v22.
- 30/11/2026 — V23 : bandeau « À poser avant le 31 décembre » sous le panneau principal (maquette A choisie par Manuel) : total des jours restants après ce qui est déjà posé (Congés annuels + RTT + Ancienneté, sans le CET) et détail par compteur avec sa couleur ; masqué pour une période passée ; dépassement affiché en rouge. Cache conges-app-v23.
- 02/12/2026 — V24 : l'écran ne se met plus en veille tant que l'appli est ouverte (API Screen Wake Lock, reprise automatique au retour sur l'appli ; sans effet sur un navigateur qui ne la gère pas). Cache conges-app-v24.
- 02/12/2026 — V25 : les tiroirs sous le calendrier ont chacun leur couleur pour se différencier (demande de Manuel) : À venir = accent, Déjà pris = rose, Pris avant l'appli = orange, CET = couleur du compteur CET. Cache conges-app-v25.
- 07/12/2026 — V26 : plafond du CET à 60 jours (versements, bilan, réglage, tuile) et bouton « Démarrer la nouvelle année » dans les réglages (compteurs à zéro, CET conservé) à la demande de Manuel. Cache conges-app-v26.
- 07/12/2026 — V27 : relief 3D partout (épaisseur, ombres, reflets, enfoncement au toucher), uniquement en CSS, à la demande de Manuel. Cache conges-app-v27.
- 07/12/2026 — V28 : relief 3D plus prononcé, dessus bombé et arrondi, calendrier en perspective (demande de Manuel). Cache conges-app-v28.
