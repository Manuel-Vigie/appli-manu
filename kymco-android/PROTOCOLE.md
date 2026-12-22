# Protocole Bluetooth du tableau de bord Kymco CV3 (notes)

Source : lecture du code de l'appli KYMCO Noodoe 2.1.16 (que le propriétaire avait déjà installée). **Rien n'est encore vérifié sur un vrai tableau de bord** : les points marqués (?) restent à confirmer avec le journal de l'appli.
Le CV3 est probablement un tableau de bord « version 2.0 » (?).

## Transport
- Bluetooth classique, socket RFCOMM (profil série SPP), UUID `00001101-0000-1000-8000-00805F9B34FB`.
- Association Android normale (code à 6 caractères). Pas de chiffrement ni de signature vus dans les messages.
- Le tableau de bord ne retient que le dernier téléphone associé.

## Prise de contact (« sync ») : AVANT les paquets 5A FF
Découvert après le premier essai sur un vrai scooter (18/12/2026) : connecté en RFCOMM, le tableau de bord ne répondait à AUCUN paquet `5A FF…`. L'appli d'origine (`SunrayBTSyncProcessor`) commence par une demande dans un **ancien format brut**, sans enveloppe :
- Demande : `05 00 00 00 00` = code de commande 05 (GET_DEVICE_INFO) + longueur 0 sur 4 octets.
- Réponse attendue sous 5 s (3 essais, comme l'appli d'origine) : `85` + longueur sur 4 octets (petit-boutiste, signée ; longueur = octet d'état + infos) + octet d'état + infos. Taille totale = longueur + 5.
- Les infos (lues à partir de l'octet 6 de la réponse) : firmware majeur (16 bits) / mineur (16 bits) ; octet de version de protocole (haut = majeur, bas = mineur) ; version du matériel (1 octet) ; 6 octets d'identifiant ; si au moins 20 octets : chargeur majeur/mineur et ressources majeur/mineur (16 bits chacun) ; si au moins 36 octets : 16 octets de langues. (Octets 16 bits supposés petit-boutistes (?) ; décalage de 6 déduit du code (?) : vérifier avec le journal.)
- Type de tableau de bord : « ancien » si protocole 0.0, matériel 0 et firmware < 4 (l'appli d'origine lui envoie alors des messages de réglage d'usine : **jamais implémentés ici**) ; 1.5 si protocole 0.0 sinon ; 2.0 si protocole majeur ≥ 2.
- Une fois cette étape finie, l'appli d'origine passe aux paquets `5A FF` (c'est là que « Lire infos » en paquet 05 sert de relecture). V4 de Kymco CV3 fait la même chose automatiquement à la connexion (`Accueil.kt`). **VÉRIFIÉ le 18/12/2026 sur un vrai CV3** (firmware 1.24, protocole 2.0, matériel 2, ressources 0.45, chargeur 0.62) : la réponse brute arrive en ~60 ms (`85`, longueur 0x27 = 39, octet d'état `00`, 38 octets d'infos) et les octets 16 bits sont bien petit-boutistes, infos lues à partir de l'octet 6. L'identifiant de 6 octets est l'adresse Bluetooth du tableau de bord, écrite à l'envers. Les deux derniers octets des 38 (`FE FE`) = identifiant de ressources et de pack de langue (0xFE = aucun).

## Couche « paquet » (l'enveloppe)
| Octets | Contenu |
|---|---|
| 0–1 | début `5A FF` |
| 2–3 | longueur totale, 16 bits petit-boutiste : 9 sans charge, sinon charge + 10 |
| 4 | contrôle : `40` si le paquet porte un accusé de réception (numéro > 0), sinon `00` (`10` = remise à zéro, existe) |
| 5 | numéro du paquet |
| 6 | numéro d'accusé de réception |
| 7 | session : `00` commandes, `01` fichiers |
| 8 | `00` (somme d'en-tête, laissée à zéro) |
| 9… | charge, puis 1 octet de somme : `(−somme des octets de la charge) & FF` |

Charge maximale : 11 834 octets.

Numéros : le téléphone utilise 0 à 127, le tableau de bord 128 à 255 (retour à 128 après 255).
- Un seul paquet en vol. Le numéro n'avance qu'une fois le paquet acquitté. Délai d'attente 3 s, un seul renvoi, puis abandon (le numéro n'avance pas).
- Un paquet est acquitté quand le numéro d'accusé reçu égale le numéro du paquet en vol. **Détail de l'appli d'origine** : l'accusé est lu même sans octet de contrôle `40` (valeur 0 par défaut) ; c'est ce qui acquitte le tout premier paquet (numéro 0).
- Paquet reçu avec charge au numéro attendu : livré, puis acquitté, soit dans le prochain paquet envoyé, soit par un paquet « accusé » seul (sans charge) s'il n'y a rien d'autre à envoyer. Même numéro reçu deux fois : ignoré. Notre appli accepte le numéro du premier paquet reçu, quel qu'il soit, pour se recaler.

### Ordre des messages : « Compatible » (IS_VERSION_MATCHED) d'abord. VÉRIFIÉ sur un vrai CV3 (18/12/2026)
- **Le tableau de bord n'écoute la suite que si le 1er message de la liaison est « Compatible » (`0x20`, écriture, 1 octet = `01`).** Tous les essais où le 1er message était autre chose (« Lire infos », « Heure ») : ce 1er message reçoit sa réponse, puis tous les suivants restent sans aucune réponse, pas même un accusé (renvoyés, numéros +1 et +2 essayés, 10 s d'attente ou plus). Essai où « Compatible » part en premier : « Lire infos », « Heure » et « Notification » répondent, un par un, à 10 s d'écart (réponse `0000` à chacun, accusés au bon numéro).
- Après la réponse à « Compatible », le tableau de bord envoie de lui-même `0xCA` NOTIFY_RUNNING_CREATION_V20 (dans le même paquet que la réponse). Il peut donc mettre deux commandes dans un même paquet.
- Messages envoyés à la file (« Démarrage complet » : compatible, infos, heure) passent aussi : le 2e part dès l'accusé du 1er, sans accusé dedans.
- Hypothèse écartée : le numéro de l'accusé seul (le « prochain » ou le « dernier » numéro) n'était pas la cause. Par prudence la V5 met le numéro du dernier paquet envoyé (celui en vol s'il y en a un, 127 si rien n'est parti) ; ça marche. Si rien ne répond après le renvoi, la V5 essaie aussi le numéro +1 puis +2 (une fois par liaison) ; n'a pas servi.
- Octet 8 de l'en-tête : les accusés seuls du tableau de bord portent une vraie somme d'en-tête (style iAP2 : `(256 − somme des 8 premiers octets) & FF`, ex. `DE`), ses paquets avec charge portent `00`. Nos paquets portent toujours `00` et sont acceptés.
- Les accusés seuls du tableau de bord portent le numéro du paquet en vol, ou le prochain s'il n'y en a pas (ex. 129 après sa réponse 128).
- L'appli d'origine interroge `GET_LATEST_STATUS` (`0x22`, lecture) toutes les 10 s (délai de réponse 5 s) : c'est probablement ce qui garde la liaison ouverte. Sans message réussi, la liaison s'est fermée d'elle-même après 50 à 110 s (constaté 4 fois, jamais testé avec « Compatible » en premier).

## Couche « commande » (dans la charge)
| Octets | Contenu |
|---|---|
| 0–1 | début `A5 5A` |
| 2 | identifiant de commande |
| 3 | attribut : lecture `01`, écriture `02`, écriture multiple `06`, réponse `08`, notification `10` (la réponse du tableau de bord à une écriture porte l'attribut avec le bit `08`) |
| 4–5 | `00 00` |
| 6–9 | longueur des données, 32 bits petit-boutiste |
| 10… | données |

Texte : longueur sur 2 octets (petit-boutiste) puis les octets (UTF-8 pour ce qui s'affiche, US-ASCII pour les identifiants). Vide = `00 00`. Une variante à 1 octet de longueur existe (météo, noms de bornes).

## Commandes utilisées par la V1
| Id | Nom | Attribut | Données |
|---|---|---|---|
| `05` | DEVICE_INFO | lecture | aucune (la réponse est à décoder) |
| `02` | MOBILE_STATUS | écriture | heure sur 7 octets + GPS + Internet + précision GPS + batterie du téléphone + cartes (1 octet chacun ; `FF` = inconnu) |
| `15` | APP_NOTIFICATION | écriture | texte(id appli, ASCII) + texte(nom appli) + texte(message) |
| `20` | IS_VERSION_MATCHED | écriture | 1 octet (`01` = compatible) ; tableau de bord 2.0 seulement |
| `13` | CALL_STATUS | écriture | 1 octet d'état (`01` appel entrant, `02` fin de sonnerie, `03` appel manqué) + texte(appelant, UTF-8) (V7, format lu dans l'appli d'origine, pas encore vérifié sur le scooter) |
| `14` | SMS | écriture | texte(expéditeur) + texte(message), UTF-8 (V7, idem) |
| `22` | GET_LATEST_STATUS | lecture | aucune ; la réponse (pression des pneus, températures…) reste à décoder. L'appli d'origine l'envoie toutes les 10 s : V7 s'en sert pour garder la liaison ouverte |
| `09` | UPDATE_WEATHER | écriture | lieu (1 octet de longueur + 32 octets UTF-8, complété de zéros) + qualité de l'air (court : 50, 100, 150, 200, 300 ou 500 ; 255 = inconnu) + maintenant (température en °F, type de ciel) + 3 prévisions (température °F, type de ciel). Courts = 2 octets petit-boutistes. Types de ciel : 0 dégagé, 1 peu nuageux, 2 nuageux, 3 pluie légère, 4 pluie, 5 très nuageux, 6 orage, 7 brouillard, 8 neige, 9 inconnu. Lu dans l'appli d'origine (V13, pas encore vérifié sur le scooter). |

Heure : année − 2000, mois (1–12), jour, heure, minute, seconde, jour de la semaine (lundi = 1 … dimanche = 7).
Au démarrage, l'appli d'origine envoie : IS_VERSION_MATCHED (2.0 seulement), DEVICE_INFO, MOBILE_STATUS, PREFERENCE_SETTING, BREATHING_LIGHT, puis demande l'état de conduite.

## Autres commandes connues (non utilisées)
`03` FILE_QUERY · `04` PREFERENCE_SETTING (unité de distance, de température, format de l'heure, lumière, luminosité, tableau par défaut, langue…) · `06` UPDATE_POI · `07` UPDATE_GROUP_MEMBER · `08` UPDATE_NAVIGATION · `09` UPDATE_WEATHER · `0A`/`0B`/`0D` transfert de fichiers · `0C` RIDING_STATUS · `0E` BREATHING_LIGHT · `16` à `1E`, `21`, `23` à `26` : mesures, musique, SOS, entretien, état, diagnostic, bornes de recharge…
Envoyées par le tableau de bord (notifications) : `C1` à `CE` (démarrage de trajet, conduite, clé, demande de l'heure `C5`, batterie `C6`, SOS `C7`, lecteur de musique `C8`, changement de réglages `C9`, blocage `CB`, recharge `CE`…).

**À ne jamais envoyer depuis cette appli** : réglages d'usine, mise à jour du firmware, commandes de contrôle qualité d'usine (OQC). Elles ne sont pas dans le code d'envoi.

## À découvrir
- Longueur de texte acceptée par l'écran pour un SMS, un appel ou une notification (V7 coupe à 160 caractères pour le texte, 40 pour un nom) ; ce que l'écran montre ; contenu de la réponse GET_LATEST_STATUS ; format de la météo, de la navigation et du transfert de photos.
- Ce que fait vraiment le tableau de bord quand on lui envoie l'heure ou une notification sans les autres commandes de démarrage (?).
- Ce qui, dans l'appli d'origine, passait par les serveurs du constructeur (météo, cartes, thèmes, mises à jour) : à remplacer ou à laisser de côté. Le Bluetooth seul n'a pas besoin du compte.

## Images et « créations » sur le tableau de bord (lu dans l'appli d'origine le 18/12/2026, rien essayé sur le scooter)
- Le tableau de bord ne dessine pas tout lui-même : chaque page (défaut, navigation, horloge, **météo**, compteur, lieux, galerie, groupe, musique…) a une « destination » pour des fichiers. Valeurs : 0 défaut, 0x100 navigation, 0x200 horloge, 0x300 météo, 0x400 compteur, 0x500 lieux, 0x600 galerie, 0x700 groupe, 0x900 ressources, 0xA00 musique. **Il existe aussi une destination « firmware » (0x800) : ne jamais l'utiliser.**
- Transfert : `0A` FILE_TRANSFER_NEGOTIATE (type donnée ou fichier, destination, taille totale, attribut : début / suite / fin / supprimer / remise à zéro / annuler, identifiant du contenu) → réponse ; `0B` FILE_TRANSFER_CONTROL ; `0D` FILE_TRANSFER (morceaux de 11 818 octets au plus, entête de 6 octets, somme MD5 du fichier). Dix fichiers au plus en même temps côté installation. `03` FILE_QUERY : **ne sert pas** avec ce tableau de bord (l'appli d'origine ne l'utilise que pour d'anciens modèles). Le « nombre de fichiers disponibles » de l'appli est un compteur interne (taille maximale de la file moins les fichiers en cours), pas une question posée au scooter. Ce qui tourne sur l'écran est annoncé par le tableau de bord lui-même (`C1` / `CA`, NOTIFY_RUNNING_CREATION : page et type en cours).
- Une « création » = un petit paquet : un fichier de réglages `creation.cfg` (JSON : « configuration », « files », « widgets ») + des images (PNG converties en JPG). Toile de 480 × 480. La page météo se compose de : fond (`WeatherBackgroundWidget`, une image par type de temps ou par température), icône du temps (`WeatherConditionWidget`, une image par type : `img_<type>.png`), température (images des chiffres 0–9 et du degré), prévisions (`ForecastWidget`, images `img_forecast_…`), **lieu (`LocationWidget`, texte)**, texte du temps, qualité de l'air. La page météo de série n'affiche pas le lieu, mais une création personnalisée peut en avoir un.
- Retour au réglage d'origine : l'appli d'origine sait supprimer une création (attribut « supprimer » / `startDeleteCreationTask`).
- À découvrir avant d'envoyer quoi que ce soit : format exact de `creation.cfg` pour chaque widget, noms et tailles des images, déroulé exact de la négociation et des accusés (les créations venaient aussi des serveurs de Noodoe, qui ferment). Il n'y a pas d'essai en lecture seule pour savoir ce qui est installé. Marche prudente : 1) lire `C1` / `CA` (déjà reçus, ils disent quelle page tourne) ; 2) lire le détail exact de la négociation `0A` et de ses accusés ; 3) seulement avec l'accord de Manuel, une suppression de création sur la destination météo (retour à l'écran d'origine) ; 4) un paquet minimal copié sur la création d'origine ; 5) nos propres images.

### Transfert de fichiers : format des messages (décodé le 18/12/2026, lu dans l'appli d'origine, rien essayé)
Tous les nombres sont **petit-boutistes**. « u16 » = 2 octets, « s32 » = 4 octets. Les données suivent l'entête habituelle `A5 5A id attr 00 00 longueur(4)`.

**`0A` FILE_TRANSFER_NEGOTIATE (écriture), 27 octets de données**
| octets | contenu |
|---|---|
| 2 | numéro de tâche (u16) |
| 2 | type : 1 = données, 2 = fichier |
| 2 | destination (0x0300 = météo, voir plus haut) |
| 4 | taille totale (s32) si type fichier ; 4 zéros si type données |
| 1 | action : 1 début, 2 suite, 3 fin, 4 supprimer, 5 remise à zéro, 6 annuler |
| 16 | identifiant du contenu : texte hexadécimal converti en octets, complété de zéros ; s'il est vide : un délai en secondes (s32 puis 12 zéros), ou région · affichage du réseau · type d'interface de navigation (1 octet chacun puis 13 zéros), ou 16 zéros |
Réponse du tableau de bord (`0A`) : numéro de tâche (u16) puis état de la tâche (1 octet).

**`0B` FILE_TRANSFER_CONTROL (écriture)** : numéro de tâche (u16) · opération (1 mise à jour, 2 fin de mise à jour, 3 suppression, 4 annulation ; sur 2 octets) · numéro de transfert du fichier (u16) · 16 octets : la somme MD5 du fichier, ou, sans MD5, le numéro du fichier (u16) suivi de 14 zéros · somme CRC32 du fichier entier (4 octets) · taille du fichier (s32) · nom de fichier de destination (texte avec sa longueur ; 2 octets à zéro s'il n'y en a pas).
Réponse du tableau de bord (`0B`) : numéro de tâche (u16), numéro de transfert (u16), nombre d'octets reçus (s32).

**`0D` FILE_TRANSFER (écriture)** : entête de 6 octets = numéro de tâche (u16) · numéro de transfert (u16) · la valeur 1 (u16), puis les données du fichier. Morceaux de 11 816 octets au plus (11 818 arrondis au multiple de 4 inférieur) ; au plus 6 fichiers en même temps ; l'appli attend l'accusé du tableau de bord avant d'envoyer la suite.

À confirmer : l'ordre exact (négociation « début » → contrôle « mise à jour » par fichier → morceaux → contrôle « fin » → négociation « fin »), le sens du délai de 20 s sans réponse, le nom des fichiers d'une création, et le contenu exact de chaque widget dans `creation.cfg` (le JSON est écrit par Gson à partir de chaque widget : position `centerX`/`centerY`, `width`/`height`, `scale`, `alpha`, `visible`, couleur et police pour les textes, liste d'images…).

### Une « création » météo : contenu exact (lu dans l'appli d'origine le 18/12/2026, rien essayé sur le scooter)
Source : l'exemple météo fourni avec l'appli d'origine (non recopié ici, pour ne pas publier les fichiers de Kymco/Noodoe).

**Un dossier de fichiers** : un fichier de réglages `.cfg` (JSON) et des images. Chaque fichier est nommé par **la somme MD5 de son contenu, en 32 caractères hexadécimaux, suivie de l'extension** (vérifié sur l'exemple). Ces 32 caractères servent aussi d'identifiant du fichier lors de l'envoi. **Taille totale annoncée = somme des tailles de tous les fichiers** (réglages + images).

**Le fichier de réglages** a deux parties : `files` (liste de tous les noms d'images, sans le `.cfg`) et `configuration.widgets` (liste d'éléments, dans l'ordre d'empilement). Chaque élément a `name` = nom du widget. Éléments de l'exemple météo :
| `name` | réglages vus | rôle |
|---|---|---|
| `BackgroundWidget` | `images` (1 JPG **480 × 480**), `imageType` = `single` | image de fond |
| `WeatherEffectsWidget` | `weatherEffectsType` (1) | animation du scooter (pluie, nuages…), pas d'image envoyée |
| `WeatherConditionWidget` | `weatherIconType` (1 à 6), `weatherIconColor` (`#rrggbb`) | grande icône : **dessinée par le scooter** (jeux d'icônes intégrés, teintés), pas d'image envoyée |
| `ConditionTextWidget` | `images` (9 images de mots), `centerX`, `centerY` | texte du ciel : l'image est choisie par le **code de ciel** déjà envoyé dans la commande `09` (0 clair, 1 peu nuageux, 2 nuageux, 3 pluie faible, 4 pluie, 5 très nuageux, 6 orage, 7 brouillard, 8 neige) |
| `TemperatureWidget` | `images` (11 images : chiffres 0 à 9, puis « ° »), `centerX`, `centerY` | température : le scooter assemble les chiffres avec **nos** images |
Images de l'exemple : chiffres 25 × 36 px, « ° » 12 × 36, mots 55 px de haut (largeur selon le mot, 52 à 220), fond 480 × 480. Les images de texte sont des PNG avec transparence.

Autres widgets météo qui existent dans l'appli (réglages d'après les noms de champs, **pas vus dans un exemple**) : `ForecastWidget` (`forecastType`, `forecastColor`, `centerX/Y`, `width/height` ; images prédéfinies « haut/bas » × 6 types), `AirQualityWidget` (6 niveaux 50…500), `LocationWidget` (`fontName`, `fontColor`, `fontSize`, `centerX/Y`, `width/height`, `visible`), `WeatherBackgroundWidget` (`weatherType` = `condition` ou `temperature`, `backgroundColor`, `images` : un fond par situation ?).

**Ce que cela permet (à vérifier sur le scooter)** : fond joli à notre goût, chiffres et mots à notre style, choix de l'icône (6 types) et de sa couleur. **Pas sûr** : le nom du lieu (aucun exemple de `LocationWidget` avec ce scooter ; les textes de l'exemple sont des images toutes faites, donc un nom de ville libre est peut-être impossible), le signe « − » des températures négatives (pas d'image prévue dans l'exemple), les prévisions des heures suivantes.

Échanges, ce qui est établi : envoi de `0A` « début » avec la taille totale (type fichier) ; la réponse `0A` doit porter l'état « suite » (sinon échec) ; ensuite, **pour chaque fichier** : `0B` (opération « mise à jour », numéro de transfert, MD5, CRC32, taille, nom) → réponse `0B` (octets reçus) → morceaux `0D` → `0B` « fin de mise à jour ». Suppression d'une création : tâche « supprimer » sur la même destination. À lire encore : l'état exact attendu dans chaque réponse du scooter, la gestion des erreurs et des reprises, la fin (`0A` « fin »), et ce que le scooter répond quand il active la création (`C1`/`CA`).

### Première page météo « maison » (18/12/2026, préparée chez nous, **jamais envoyée**)
Le script `creations/gen_creation_meteo.py` dessine tout (aucune image de Kymco/Noodoe) : fond rond 480 × 480, 9 scènes (dessin + mot en français, une par code de ciel), 11 images de chiffres. Il écrit le paquet (fichiers nommés par MD5, fichier de réglages, taille totale ≈ 464 Ko, 22 fichiers) et deux images de maquette. Il vérifie les noms MD5, la liste `files`, les clés de chaque widget (mêmes que l'exemple d'origine), les formats (fond JPG, le reste PNG RGBA).
Choix : le dessin de chaque situation est mis dans les images de `ConditionTextWidget` (le scooter choisit l'image selon le code de ciel) ; on n'utilise donc ni `WeatherConditionWidget` (icône du scooter) ni `WeatherEffectsWidget`.
**Hypothèses à vérifier au premier essai sur le scooter** : le scooter accepte des images de 480 × 480 pour `ConditionTextWidget` (l'exemple n'a que des mots de 55 px de haut) ; il dessine chaque image à sa taille, centrée sur `centerX/centerY` ; les chiffres sont posés côte à côte sans écart ajouté ; il n'y a pas de signe « − » (température négative : inconnu) ; le temps de transfert (≈ 464 Ko) reste raisonnable. Si l'essai échoue : réduire les images (rogner autour du dessin) avant de douter du format.

**Prévisions des heures suivantes (`ForecastWidget`)**, lu dans l'exportateur de l'appli d'origine : le widget exporté contient seulement `name` = `ForecastWidget`, `type` (`bottom` si `centerY` > 240, sinon `top`), `weatherIconType` (1 à 6), `weatherIconColor` (`#rrggbb`), `centerX`, `centerY`. Aucune image n'est envoyée : le scooter dessine lui-même une bande de 3 prévisions (icône + température, avec le texte « 3H FORECAST »), à partir des 3 prévisions de la commande `09` (depuis la V16 notre appli envoie +2 h, +4 h, +6 h ; avant : +1 h, +2 h, +3 h). Bande d'environ 220 × 98 px ; variante « bottom » = étiquette au-dessus des icônes. Pas d'heure affichée sous les icônes. La page maison la place en bas (`centerY` 402, type 6, blanc) ; le dessin des chiffres, du mot et de l'icône est réduit et remonté pour lui laisser la place. **À vérifier au premier essai** : que ce widget s'affiche sans les autres réglages (taille, `forecastColor` non exporté), sa position réelle et son encombrement.

### Envoi de la page par l'appli (V17, `Transfert.kt`) : ce qui est codé, **rien encore essayé sur le scooter**
- Canal du paquet (octet 7) : la **négociation (`0A`) part sur le canal 0** (commandes), le **contrôle (`0B`) et les données (`0D`) sur le canal 1** (fichiers). Lu dans `CommandPacketUtils` de l'appli d'origine (type de commande « contrôle » = canal 0, « données » = canal 1 ; `FILE_QUERY`, `FILE_TRANSFER_CONTROL` et `FILE_TRANSFER` sont des commandes « données »). Attribut de commande : écriture (`02`) ; le scooter répond avec l'attribut réponse.
- Réponse : le **code de réussite est dans l'en-tête de la commande, octets 4 et 5** (0 = réussi ; 2 introuvable, 4 état incorrect, 21 existe déjà, 25 le scooter roule). Réponse `0A` : tâche (2 octets) puis l'attribut auquel il répond (1 octet). Réponse `0B` : tâche, numéro de transfert (2 octets chacun), octets déjà reçus (4 octets).
- Contrôle `0B` : tâche (2) · opération (2 : 1 envoyer, 2 terminé) · numéro de transfert (2) · MD5 du fichier (16 octets) · CRC32 du fichier entier (4) · taille (4) · nom du fichier en ASCII précédé de sa longueur (2). Le nom est `<MD5>.<extension>` (lu : le « chemin » donné par l'appli d'origine est le nom du fichier, l'empreinte ses 32 premiers caractères). Tous les nombres sont petit-boutistes.
- Ordre d'envoi choisi : les images d'abord, le fichier `.cfg` en dernier (l'ordre de l'appli d'origine est celui du dossier, sans importance apparente ; non vérifié sur le scooter). Un seul fichier à la fois, un seul morceau de 11 816 octets à la fois (le suivant part quand le paquet précédent est acquitté). Message « suite » toutes les 10 s, délai de réponse 20 s, arrêt si plus aucun avancement pendant 40 s.
- À l'échec (autre que au tout début) : une négociation « annuler » (attribut 6) est envoyée. « Fichier déjà présent » (21) : l'appli demande de commencer par « Remettre l'écran d'origine ».
- Garde-fous : `Transfert.negociation` n'a pas de paramètre « emplacement » (toujours `0300`) ; l'attribut 5 (remise à zéro) n'existe pas dans l'énumération ; `Liaison.envoyerTransfert` refuse tout message autre que `0A` (canal 0) et `0B`/`0D` (canal 1) ; `Creation.verifier` refuse les noms qui ne sont pas une empreinte MD5, les extensions autres que png/jpg/cfg (donc pas de `.ROM`), une configuration qui cite d'autres images, des éléments de page non prévus et plus de 1,5 Mo.
- Inconnues pour le premier essai : réponses réelles à chaque étape ; si le scooter montre la page tout de suite après la fin ou seulement après un redémarrage de l'écran ; si le canal 1 demande son propre compteur de paquets (ici : le même compteur que le canal 0, comme l'appli d'origine semble le faire) ; durée de l'envoi (~450 Ko).

### Message d'état `0x22` GET_LATEST_STATUS : octets constatés sur un vrai CV3 (21/12/2026, V19, `EtatScooter.kt`)
Le « garde-liaison » (lecture toutes les 10 s) reçoit une réponse de 27 octets de données. Positions (dans les données, à partir de 0), vérifiées contre l'écran du scooter sur deux relevés (contact mis moteur arrêté, puis moteur en marche) :
- 5-6, 7-8, 9-10 : pression des pneus avant gauche, avant droit, arrière (2 octets, petit bout d'abord). 10 bits de pression en **kPa** (`& 0x3FF`) + 4 bits d'état (`& 0x3C00 >> 10`). `FFFF` = pas de capteur. 195 kPa s'affiche 2,0 kgf/cm² (1 kgf/cm² = 98,0665 kPa). États (énumération de l'appli d'origine) : 0 normal, 1 trop haute, 2 trop basse, 3 pile du capteur faible, 4 dégonflage rapide, 5 dégonflage lent, 6 pas de données, 7 appairage, 8 non valable.
- 11-12 : quatrième pneu (`FFFF`, il n'y en a que 3).
- 13-14 et 15-16 : trajets A et B en dixièmes de km (0x0044 = 6,8 km ; 0x4D = 7,7 km ; 0x66 = 10,2 km, comme sur l'écran), 14 bits (`& 0x3FFF`). Utilisés depuis la V21 pour faire avancer le compteur du carnet (`SuiviKm`).
- 17 : tension de la batterie en dixièmes de volt (0x75 = 11,7 V moteur arrêté ; 0x8A = 13,8 V moteur en marche).
- 18 : température du moteur en °C **sans décalage** (0x0A = 10 °C à froid ; 0x30 à 0x33 pendant la montée en température, 54 °C affichés ensuite). L'appli d'origine retranche 40 aux températures sur 1 octet : ça ne colle pas avec ce CV3.
- 19-22 : `D8 D8 D8 D8` (sens inconnu), 23-24 : `FFFF`, 25-26 : `0000`. Les 5 premiers octets (consommation moyenne ?) sont nuls à l'arrêt ; le kilométrage total n'est **pas** dans ce message.
Pressions du manuel du CV3 550 (à froid) : avant 2,0, arrière 2,70 kgf/cm² ; limites d'alarme du système : avant < 1,6 ou ≥ 3,2, arrière < 1,65 ou ≥ 3,75. Batterie : le manuel dit de recharger à 11,8 V.
Notifications `0xCA` NOTIFY_RUNNING_CREATION_V20 reçues pendant la conduite : 1 octet de données qui change (0x10, 0x08, 0x20, 0x80, 0x00) ; sens non décodé (sans doute la page affichée).

### Premier essai réel de l'envoi de la page (21/12/2026 07:52, V19) : ce qu'on a vu
- Réponse du scooter à la négociation « début » (`0x0A`) : paquet de 15 octets `A55A 0A 0A 0000 0500 0000 | 0000 0200 01`. Les **données** (5 octets, après 2 octets intercalés) sont : code de réponse (2 octets, 0 = réussi), **tâche** (2 octets, ici 2), **attribut** (1 octet, ici 1 = début). La V17-V19 lisait la tâche aux octets 0-1 (donc 0) : la réponse était ignorée (« autre tâche (0) ») et l'envoi s'arrêtait au bout de 20 s. Corrigé en V20 (`Transfert.lireNegociation`, `lireControle`, `codeReponse`) ; décalage identique lu dans l'appli d'origine pour le contrôle `0x0B` (tâche en 2, numéro de transfert en 4, octets reçus en 6), pas encore vu sur le scooter.
- Le scooter accepte donc bien le « début » (22 fichiers, 463 917 octets). Un second « début » (tâche 3) envoyé 26 s après n'a reçu aucune réponse de commande (seulement l'accusé de réception du paquet) : le scooter gardait sans doute la tâche 2 ouverte. V20 envoie maintenant une négociation « annuler » (attribut 6) aussi quand le délai est dépassé au tout début.
- Les messages d'alerte (`0x15`) sont bien refusés pendant l'envoi : « mis de côté ».

### Diagnostic : `GET_DIAGNOSTIC_RESULT` 0x23 (lu dans l'appli d'origine, **confirmé sur un vrai CV3 le 21/12/2026** ; V23)
Demande : lecture (attribut 1), sans données. Réponse : les données commencent par 2 octets de code (0 = réussi), puis 7 octets (données 2 à 8) : alimentation, ECU, clé sans contact, moteur électrique, batterie (BMS), VCU, moteur thermique. Valeurs : 0 en ordre, 1 en défaut, 255 non concerné. L'appli d'origine exige au moins 16 octets de données (les 7 derniers sont réservés). Le décalage « code, puis champs » est le même que celui vu pour la négociation de fichier et l'état. Inconnues : le CV3 répond-il ? quelles valeurs donne un moteur thermique (le BMS et le moteur électrique devraient être « non concerné ») ?
Réponse réelle (contact mis, moteur arrêté) : données = `00 00 | 00 00 00 00 00 00 00 | FF FF FF FF FF FF FF`, soit code 0, sept modules à 0 (en ordre), sept octets réservés à 255. Le CV3 répond « en ordre » même pour le moteur électrique et le BMS (qu'il n'a pas) : l'appli les cache. Ce n'est qu'une auto-vérification de base, pas la lecture des codes défauts du moteur.

### Premiers vrais essais d'envoi de page (21/12/2026, 3 essais identiques, V20 à V25)
Données des réponses (après les 2 octets de code, tous petit-boutistes) : négociation `0A` = code · tâche · attribut ; contrôle `0B` = code · tâche · numéro de fichier · octets reçus (s32) ; données `0D` = code · tâche · 1 · 1 · octets reçus · octets reçus.
Ce qui s'est passé : « début » accepté (`00 00 | tâche | 01`) ; contrôle « mise à jour » du fichier 1 accepté (reçus 0) ; un seul paquet de données (4 723 octets = 0x1273) accepté, le scooter dit avoir tout reçu ; contrôle « fin de mise à jour » : **code 1 = ERROR_NO_MEMORY**, octets reçus 0x1273. Annulation (`06`) acceptée (`00 00 | tâche | 06`). Le premier fichier envoyé est un PNG de 4 723 octets (ordre alphabétique des noms), pas le fichier de réglages.
**Suppression d'une création** (attribut 4 sur la destination 0x300) : réponse « réussi » (`00 00 | tâche | 04`), pas « introuvable » → quelque chose existait et a été supprimé. **Le tableau de bord n'a plus de page météo ensuite** : la page de série était une création installée (probablement par l'appli d'origine à partir de ses `default_creations`), sans repli intégré. Ne plus envoyer cette suppression.
Après la suppression, l'envoi donne la même erreur : ce n'est pas un manque de place laissé par l'ancienne page. Pistes : taille annoncée (463 917 octets, 22 fichiers) trop grande pour la zone de stockage ; le fichier de réglages doit peut-être arriver en premier ; format PNG (RGBA 480 × 480) non accepté ; destination ou identifiant de contenu à revoir. Non essayé : lire dans l'appli d'origine quelle taille et quel ordre elle utilise pour sa propre page météo.

### Page légère (V27)
- Essai prévu : mêmes messages qu'avant (début 0x0A/1, contrôle 0x0B « envoyer » puis « terminer », données 0x0D), mais avec 22 fichiers pour 100 535 octets au total. Le seul changement est la taille : si le scooter répond encore « plus de mémoire » (code 1) dès le premier fichier, il faudra regarder l'ordre (fichier de réglages en premier ?) et le format des images (PNG à palette, sans transparence ?).
- Ne jamais utiliser « supprimer » (négociation, attribut 4) sur la destination 0x300 : sur le vrai scooter, cela enlève la page météo de série (elle n'est pas intégrée, c'est une création installée).

### Essai V27 : même refus avec 100 Ko
Quatre envois de la page légère (22 fichiers, 100 535 octets) : début accepté, premier fichier (849 octets) reçu en entier, puis « terminer » répond code 1 (« plus de mémoire »). Même résultat qu'avec la page de 464 Ko : la taille n'est pas la cause. Les formats d'octets du début, du contrôle et des données ont été relus dans l'appli d'origine : identiques. Pistes restantes, non testées : état du scooter (moteur arrêté, contact mis, autre mode), droits ou signature exigés par le micrologiciel 1.24, ou enregistrement du trafic de l'appli d'origine pendant une vraie installation (journal HCI Bluetooth du téléphone). Sur ce téléphone, le bouton « Sélectionner un design » de l'appli d'origine ne faisait rien le 21/12/2026.

### Notifications sur l'écran du scooter (essais du 21/12/2026, firmware 1.24)
- **Aucun retour à la ligne n'est possible dans le texte d'une notification (`0x15`).** Essai V29 (une note « Ligne A … Ligne F » collée avec 5 séparateurs) : `\n` et `\r` sont affichés comme une espace, `\r\n` comme deux espaces, U+2028 comme rien du tout ; U+2029 non concluant (le texte passait à la ligne par manque de place). Le texte est seulement coupé selon la largeur du rond (environ 30 caractères par ligne, les doubles espaces sont conservés).
- **Les notes s'empilent** : chaque notification (même appli, même nom) est une page « n / N » ; la plus récente porte le n° 1. Trois notes « Pile » envoyées à 4 s d'intervalle donnent 4 pages avec la première ; on les feuillette au guidon. La page montrée n'est pas toujours la dernière reçue : d'après les photos de 12:28 et 12:37 (météo 2/2 affichée alors qu'une alerte arrivait 10 s plus tard), le scooter semble garder affichée la première note reçue. Hypothèse à confirmer.
- Il n'existe pas de commande pour effacer une notification (liste des commandes 1.5 de l'appli d'origine). Les notes disparaissent probablement avec la liaison (au contact coupé).
- Choix V31 : la météo part en une note par moment (maintenant, puis 2 h, 4 h, 6 h), « maintenant » en premier, puis 6 h, 4 h, 2 h pour qu'on les lise dans l'ordre en feuilletant.

### Guidage GPS : `08` UPDATE_NAVIGATION (lu dans l'appli d'origine le 21/12/2026, **pas encore essayé sur le scooter** ; V33)
L'appli d'origine calculait le trajet avec ses propres cartes (serveurs Noodoe) et envoyait des **images** (carte 2D, noms de rues, virage) par le transfert de fichiers sur la destination navigation (0x0100), puis des mises à jour `08` qui citent ces images par leur numéro. Le scooter a aussi des **flèches intégrées** (`NavigationIcon`, valeur = rang) : 0 navigation impossible, 1 calcul, 2 nouveau calcul, 3 tout droit, 4 à droite, 5 à gauche, 6 demi-tour. Pas d'icône de rond-point.
Données de `08` (écriture, 42 octets, petit-boutiste, `OutputCommandProcessor`) :
| octets | contenu |
|---|---|
| 0–3 | distance au prochain virage en mètres (s32) |
| 4–5 | nombre de blocs (s16) |
| 6 | **numéro de symbole de virage** (`AnnotationTurnSymbol`, voir plus bas ; pas l'énumération `NavigationIcon`) |
| 7–30 | 12 valeurs s16 : image du virage, route actuelle, route suivante, vue d'ensemble, vue « best fit » (n°, x, y), vue 2D (n°, x, y), position du virage (x, y). 0 = pas d'image (`ID_UNSET`) |
| 31 | conduite à gauche (0/1) |
| 32 | mode nuit (0/1) |
| 33–35 | limitation de vitesse : « pas de donnée » = 0 (s16) + unité 0 ; « limite » = valeur (s16) + unité ; « sans limite » = 0xFFFF + 0 |
| 36–38 | radar proche (0/1) + distance du radar (s16) |
| 39–40 | angle de la vue « best fit » (s16) |
| 41 | icône après le virage (0xFF = aucune) |
Avant ses mises à jour, l'appli d'origine ouvre une tâche « navigation » : négociation `0A` type **données** (1), destination 0x0100, taille 0, action début (1), identifiant = région (0 monde) · affichage du réseau (0/1) · type d'écran (0 ordinaire), ou 16 zéros quand tout vaut 0. Elle installe aussi une « création » de navigation (`installCreationWithNavType`), sans doute déjà présente sur le scooter.
V33 : la consigne vient de la notification de navigation de **Google Maps** (titre, texte, sous-texte ; formes « 200 m » + « Tournez à droite », ou « 150 m · Tournez à gauche sur … »), lue par `Guidage.lire` ; rond-point → flèche la plus proche selon le numéro de sortie (1 droite, 2 tout droit, 3 gauche, 4 et plus demi-tour). Deux essais : `08` seul, ou `0A` début → `08` → `0A` fin. À noter au premier essai : la réponse du scooter à `08` et à `0A` (journal), et ce que montre l'écran.

**Correction (21/12/2026, après l'essai V33 sur le scooter)** : l'octet 6 n'est pas l'énumération `NavigationIcon` (0 à 6). L'appli d'origine y met `ControlTask.navigationIcon` = `AnnotationTurnSymbol.getSymbolId(nom, loin)`, le numéro du symbole dans sa liste de virages : 0 bac, 1/2 arrivée (loin/près), 3 pont, 4/5 entrée de bac gauche/droite, 6/7 entrée d'autoroute gauche/droite, 8 tunnel, 9/10 sortie de bac, 11/12 sortie d'autoroute gauche/droite, 13/14 franchement à gauche, 15/16 franchement à droite, 17/18 serrez à gauche, 19/20 serrez à droite, 21/22 à gauche, 23/24 à droite, 25 rond-point, 26/27 rond-point gauche/droite, 28/29 légèrement à gauche, 30/31 légèrement à droite, 32/33 départ, 34/35 tout droit, 36/37 bretelle gauche/droite, 38 péage, 39 passage souterrain, 40/41 demi-tour à gauche, 42/43 demi-tour à droite, 44 à 57 étapes 1 à 7 (loin/près), 58 étape, 59 entrée de rond-point, 60 sortie de rond-point, 61 aire de repos, 62 ralentir, 103 inconnu (« pas de réseau »), 106 but. Le premier de chaque paire est « loin », le second « près ».
Essai V33 (Manuel, 13:33) : `08` seul → rien sur l'écran ; `0A` début (type données, 0x0100) puis `08` → le scooter ouvre sa page navigation et montre **un point qui clignote** (les numéros envoyés, 1 à 6, voulaient dire arrivée, pont, bac…). La page navigation s'ouvre donc bien avec la négociation. V34 : vrais numéros (loin au-delà de 100 m, près en dessous), ouverture toujours faite.

**Essai V34 (Manuel, 15:22)** : avec les vrais numéros de symboles, toujours une cible qui clignote au milieu de l'écran. Le scooter accepte tout : réponse à l'ouverture `0A` = `0000 0140 01` (réussi, tâche 0x4001, début) **9 s après** la demande, accusé pour chaque `08`, fermeture acceptée (`0000 0140 03`). Pendant ce temps, `CA` NOTIFY_RUNNING_CREATION annonce la page 0x04 avec un octet qui passe à 1, 2, 4, 8 (comme NAV_MAIN, NAV_STOP1, NAV_STOP2, NAV_STOP3 de l'appli d'origine).
**Images de navigation (lu dans l'appli d'origine)** : la page navigation ne dessine pas les symboles toute seule. L'appli d'origine fabrique l'image du virage (vue de carrefour de 265 x 265, JPEG, ou image de symbole PNG ; 40 960 octets au plus) et l'envoie **dans la tâche navigation déjà ouverte** (`TaskSender.sendImageToDevice` → `addNavigationFile`) avec un **numéro d'image** (`cacheId`, 72 places : `DEVICE_CACHE_SIZE`) à la place de la somme MD5 dans `0B` (numéro sur 2 octets + 14 zéros), sans nom de fichier ; puis `08` cite ce numéro dans « image du prochain virage » (octets 7-8). Seuils d'origine : symbole « près » à 500 m et moins (`NEAR_SYMBOL_METER`), vue de carrefour à 150 m (`FAR_JUNCTION_METER`). V35 : 16 flèches dessinées par nous (`creations/gen_fleches_guidage.py` → `assets/guidage/*.jpg`, 265 x 265, JPEG de base, 5 à 9 Ko), numéros 1 à 16, envoyées une fois par navigation : `0B` envoyer → réponse → `0D` → `0B` terminer → réponse, puis `08`.

**État du téléphone (`02` MOBILE_STATUS), relu le 21/12/2026 pour le guidage** : après l'heure (7 octets) viennent GPS (0 pas d'autorisation, 1 limitée, 2 complète), Internet (mêmes valeurs), précision du GPS **en mètres** (`TrackingService.onAccuracyChanged` → `updateGPSAccuracy` ; 10 en démonstration ; 0xFF inconnue), batterie du téléphone (%), cartes (0 indisponibles, 1 disponibles). Jusqu'à la V35 nous envoyions GPS 0, Internet 0, précision 0xFF, cartes 0 : la page navigation pouvait donc croire que le téléphone n'avait ni GPS ni cartes (cible qui clignote = recherche du GPS ?). V36 : état réel à chaque connexion (comme l'appli d'origine au démarrage), et avant puis toutes les 15 s pendant le guidage (précision réelle, ou 10 m pendant l'essai).

**Essai V37 (Manuel, 15:46) et somme de contrôle** : l'ouverture de la page navigation est acceptée (4,5 s), `0B` envoyer → réponse « réussi » (0 octet déjà reçu), `0D` → réponse `0000 0140 0100 0100 7512 0000 7512 0000` (4 725 octets reçus sur 4 725), puis `0B` terminer → **code 8**. Table des codes de réponse (`Sunray_1_5_Commands$REPLY_STATUS`) : 0 réussi, 1 plus de mémoire, 2 introuvable, 3 non pris en charge, 4 état incorrect, 6 longueur incorrecte, **8 données incorrectes**, 10 délai dépassé, 13 occupé, 14 erreur de l'appareil, 15 erreur de suppression, 16 annulé, 21 existe déjà, 23 numéro incorrect, 24 données abîmées, 25 le scooter roule, 255 invalide (valeurs lues dans l'énumération : nom, rang, valeur). Cause : l'appli d'origine calcule le **CRC32 sur le fichier complété par des zéros jusqu'à un multiple de 4 octets** (lecture par blocs de 1 024, `Arrays.fill` des octets manquants), la taille annoncée restant la taille réelle. Nos images (4 725 et 5 710 octets) n'étaient pas des multiples de 4. V38 : `Guidage.crcScooter`. Remarque : l'envoi de la page météo (V26-V27, `FichierCreation.crc32`) calculait aussi le CRC sans ce complément ; le refus y était « plus de mémoire » (code 1), sans doute vérifié avant le CRC.

**Essai V38 (Manuel, 17:10) et photos de l'appli d'origine (17:11-17:16)** : toutes les images sont acceptées, mais l'écran de guidage reste vide (le cadre de la page principale est là, avec seulement la cible au centre, sans distance ni vitesse). Photos de la navigation d'origine : 4 écrans (points en bas) : 1) principal : nom de la prochaine rue en haut (image), grande flèche bleue au centre (image du virage), distance à gauche (« 72 m », dessinée par le scooter, avec une icône rouge « GPS ? »), un « 0 » à droite (vitesse ?), rue actuelle en bas (image) ; 2) « Destination » : heure d'arrivée, durée, distance, météo, batterie du téléphone (image de récapitulatif) ; 3) carte du trajet entier avec départ (rond bleu) et arrivée (repère vert) ; 4) carte de près avec les noms de rues et le rond « vous êtes ici ». La cible de nos essais est ce rond.
**Cause** : dans l'appli d'origine, `UPDATE_NAVIGATION` (0x08) est déclarée avec l'attribut **NOTIFY (0x10)** et le type « commande de contrôle » (`Sunray_1_5_Commands$COMMAND_CODE_1_5`), alors que nous l'envoyions en écriture (0x02) : accusé de réception, mais consigne ignorée. V39 : 0x08 en 0x10. Pour mémoire : MOBILE_STATUS, UPDATE_WEATHER, FILE_TRANSFER_NEGOTIATE = écriture + réponse, contrôle ; FILE_TRANSFER_CONTROL et FILE_TRANSFER = écriture + réponse, données. V39 : flèches en PNG RGBA (bleu sur fond transparent, comme l'original), copies JPEG en secours sous les numéros 21 à 36 si le PNG était refusé (code 8).

**Essai V39 (Manuel, 17:34)** : les flèches défilent enfin sur l'écran 1. Les écrans 2 à 4 (points en bas) montrent encore la cible : ils attendent des images que nous n'envoyions pas. Dans `UPDATE_NAVIGATION`, les octets 9-10 (rue actuelle), 11-12 (prochaine rue), 13-14 (récapitulatif = écran 2), 15-16 (carte du trajet = écran 3) et 21-22 (carte de près = écran 4) citent chacun un numéro d'image envoyé comme les flèches. Images d'origine (`ImageGenerator`) : nom de rue en PNG sur fond transparent, 265 x 92 pour la prochaine rue (texte de 36 à 24 px, 2 lignes), 251 x 77 pour la rue actuelle, fichier nettoyé de ses blocs IDAT vides (`ImageUtils.pngRemoveEmptyIdatChunk`) ; récapitulatif (`summary_half_way_layout` : titre, heure d'arrivée, temps restant, distance restante, météo, batterie du téléphone) en 480 x 480, découpé en disque, JPEG qualité 35. Les numéros d'images (72 places, `DEVICE_CACHE_SIZE`) sont recyclés par l'appli d'origine (`QueueProcessor`, `SynchronizedAvailSet`) sans effacement.
**V40** : prochaine rue (octets 11-12, numéros 40 à 55, tirée de la consigne de Google Maps : « … sur / vers / direction … ») et écran « Destination » (octets 13-14, numéros 60 à 71, tiré du sous-texte de la notification : « 8 min · 2,1 km · Arrivée à 17:16 », météo de l'appli, batterie du téléphone ; renvoyé au plus toutes les 30 s s'il a changé). Dessins : `GuidageDessin`. Refus de ces images comptés à part (3 au plus) : les flèches continuent sans elles. Pas de carte (écrans 3 et 4) : il faudrait dessiner des cartes sur le téléphone.
**V41, page météo** : la somme de contrôle oubliée (fichier complété par des zéros jusqu'à un multiple de 4 avant le CRC32) se trouve dans le gestionnaire de transfert commun de l'appli d'origine (`SunrayTransferFileTaskHandler$1`) : elle vaut donc aussi pour les créations. Nos fichiers de page (4 723 et 849 octets aux essais V26-V27) n'étaient pas des multiples de 4 et ont tous été refusés à « terminer » (code 1, « plus de mémoire », là où le guidage répondait 8). `FichierCreation.crc32` utilise maintenant `Guidage.crcScooter`. À confirmer par un essai.
**Météo, essai du 22/12/2026** : commande `09` envoyée avec le code de ciel 5 (très nuageux) pour maintenant, 5 · 3 · 5 pour les prévisions. Sur la page météo de série, le scooter a dessiné une grande icône de **pluie**, et dans la bande « 3H FORECAST » : soleil et nuage (5), averse (3), soleil et nuage (5). La bande suit donc l'ordre de la commande (celui de `WeatherType` dans l'appli d'origine : 0 dégagé, 1 peu nuageux, 2 nuageux, 3 pluie faible, 4 pluie, 5 très nuageux, 6 orage, 7 brouillard, 8 neige), mais la grande icône semble suivre l'ordre des pages (`WeatherConditionType` : 0 dégagé, 1 peu nuageux, 2 plutôt nuageux, 3 couvert, 4 pluie faible, 5 pluie, 6 orage, 7 neige, 8 brouillard). Les mots de la page Kymco (`ConditionTextWidget`) sont rangés dans l'ordre de la commande. **V43** : pour maintenant, on n'envoie que des codes justes dans les deux ordres (très nuageux → 2, pluie faible → 4) ; pour les prévisions, très nuageux → 2. Brouillard et neige (7 et 8, peut-être inversés pour la grande icône) : non vérifiés.
