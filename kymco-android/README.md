# Kymco CV3 (Android)

Outil d'essai, **non officiel**, pour parler au tableau de bord d'un Kymco CV3 en Bluetooth, sans passer par l'appli KYMCO Noodoe (qui s'arrête le 1er janvier 2027).

**État : version 0.17.0. La partie Bluetooth marche sur un vrai CV3 (essais du 18/12/2026) : connexion, prise de contact, « Compatible », « Lire infos », « Heure » reçoivent leur réponse, et la notification d'essai s'affiche sur l'écran du scooter. Nouveau en V7, pas encore essayé sur le scooter : appels, SMS et notifications réels, liaison gardée en arrière-plan** (les trois fonctions du téléphone ci-dessous n'en ont pas besoin). Tout vient de la lecture de l'appli d'origine (voir `PROTOCOLE.md`). Le journal de l'écran sert justement à voir ce que le tableau de bord répond vraiment, pour corriger la suite.

## Apparence
Fond de tableau de bord sombre, grand compteur animé (l'aiguille balaie le cadran à l'ouverture et à la connexion, bondit à chaque message échangé avec le scooter), boutons en relief 3D qui s'enfoncent quand on les touche, journal en couleurs. Tout est dessiné dans l'appli, sans bibliothèque (seule exception : les 22 images de ma page météo pour le scooter, voir plus bas).

## Mon scooter (V3) : fonctions du téléphone
Trois tuiles sous le compteur, qui marchent sans être connecté au scooter :
- **Infos du scooter** (V19) : batterie, température du moteur et pression des 3 pneus lues dans le message d'état que le scooter envoie toutes les 10 s (voir `PROTOCOLE.md`), ce qu'il y a à savoir (batterie ≤ 11,8 V, pneu sous la pression du manuel moins 0,3 ou sous la limite du scooter, fuite, entretien bientôt ou en retard) et la prochaine révision. Les alertes sont dites une fois sur le téléphone (notification) et sur le tableau de bord (message « Alerte scooter » ; depuis la V32 les rappels d'entretien « bientôt » et « en retard » y vont aussi, sous le nom « Entretien », avec 🔧 devant et les km restants), puis rappelées seulement si elles durent (6 h) ou s'aggravent. Réglable dans l'écran.
- **Entretien** : carnet des pièces (huile, filtres, courroie, freins, pneus…) avec rappel par kilométrage et/ou par durée, « Fait aujourd'hui » (avec le prix, facultatif) et historique groupé par passage au garage avec son total. Cadre « Prochaine révision » (la vidange : km et date limite, le premier atteint compte), total dépensé par année, et bouton « Importer un fichier » (fichier texte `KM;` / `P;` / `H;` / `S;`, fusion sans rien effacer ni doubler ; les vraies données de Manuel ne vont **jamais** dans le dépôt public). Les intervalles sont à régler d'après le carnet d'entretien du scooter (rien n'est inventé). Le kilométrage se recopie du tableau de bord.
- **Trajets GPS** : enregistre la route avec le GPS du téléphone, même écran éteint (une notification reste affichée). Vitesse, distance et durée en direct ; trace dessinée et colorée selon la vitesse ; partage en fichier GPX (Komoot, Strava, Google Earth…).
- **Connexion automatique** (V30) : un petit service discret guette le scooter en arrière-plan et connecte l'appli tout seul quand il est en route (interrupteur et bouton « Autoriser en arrière-plan » dans l'écran principal). Redémarre avec le téléphone.
- **Où est-il ?** : la place du scooter est notée à la fin d'un trajet, quand le Bluetooth se coupe, ou à la main (« Je me gare ici »). Affiche la distance et une boussole ; ouvre Maps ou l'itinéraire à pied ; V30 : bouton « Envoyer la dernière place » (texte avec lien de carte). Le scooter n'a pas de GPS lisible : c'est toujours la dernière place vue par le téléphone.

Les autorisations demandées : position (précise) et notifications. Tout reste sur le téléphone ; Internet ne sert qu'à la mise à jour de l'appli (voir plus bas). Les cartes ne sont pas téléchargées par l'appli : Maps s'ouvre à part si on le demande.

## Téléphone → tableau de bord (V7)
Bouton « Notifications, SMS et appels » :
- **Appels** : appel entrant (avec le nom du contact, sinon le numéro), fin de sonnerie quand on décroche, appel manqué.
- **SMS** : les messages reçus dans l'appli SMS du téléphone.
- **Applis** : les notifications des applis cochées dans la liste (WhatsApp, Messenger, Telegram et Signal cochées au départ).
- Option « Cacher le texte » : le tableau de bord ne montre que qui écrit (l'écran du scooter se voit de l'extérieur).
- La liaison reste ouverte écran éteint ou appli fermée, grâce à une petite notification « Liaison active » (bouton Déconnecter) ; un message de lecture toutes les 10 s la garde en vie, comme l'appli d'origine.
- Autorisations : « Accès aux notifications » (réglage Android à donner à la main ; avec une appli installée à la main, Android 13 demande d'abord « Autoriser les paramètres restreints » dans les infos de l'appli), téléphone + journal d'appels + contacts (pour l'appelant), notifications. Tout reste sur le téléphone : Bluetooth seulement, jamais d'Internet. Les textes des messages ne sont jamais écrits au journal.

## Météo (V13, complétée en V14)
Bouton « Météo » : température, ciel et 3 prévisions (dans 2 h, 4 h et 6 h depuis la V16), plus la qualité de l'air et le nom de la commune. Lue sur Open-Meteo (gratuit, sans compte) à partir de la position du téléphone, envoyée au tableau de bord 8 secondes après la connexion puis toutes les 20 minutes (V15) (interrupteur dans l'écran « Météo »). Seule la position arrondie (~1 km) part sur Internet. Format de la commande lu dans l'appli d'origine (voir `PROTOCOLE.md`) ; vérifié sur le scooter le 18/12/2026 (température, icône, 3 prévisions ; le lieu n'y est pas affiché). V14 : l'écran « Météo » du téléphone montre le lieu, une grande icône et les 12 prochaines heures (température, risque de pluie), avec une phrase utile à moto (pluie vers 17 h, gel possible, rafales). Option « message écrit » (V15 : activée au départ) : à la connexion, une notification « Météo » avec le lieu et le temps vers +3, +6 et +9 h s'affiche sur le tableau de bord, puis « Météo à jour 18:40 · Aix-en-Provence : 12° pluie légère » à chaque mise à jour. V31 : le scooter ne sait pas passer à la ligne dans une notification, donc le message complet part en une note par moment (maintenant, 2 h, 4 h, 6 h) que le scooter empile et qu'on feuillette (réglage dans l'écran « Météo »). V15 : la position est redemandée à chaque mise à jour (le service de liaison déclare aussi le type `location` quand la position est autorisée, avec repli sur l'ancien type si Android refuse) ; une notification discrète du téléphone dit si la météo est bien partie ou non.

## Ma page météo sur l'écran du scooter (V17, essai protégé, pas encore essayé sur le scooter)
Dans l'écran Météo, deux boutons : **« Envoyer ma page météo »** (une page dessinée pour cette appli : fond, 9 situations avec le mot en français, grands chiffres, les 3 prévisions du scooter) et **« Remettre l'écran d'origine »** (enlève la page). Chaque bouton demande une confirmation (« êtes-vous à côté du scooter, à l'arrêt, connecté ? ») ; rien ne part tout seul, et il y a un bouton « Arrêter l'envoi ». Garde-fous dans le code : seul l'écran « météo » du scooter est visé (jamais le firmware, jamais de remise à zéro d'usine), seuls des fichiers `<MD5>.png|jpg|cfg` dont le nom est l'empreinte du contenu sont acceptés, la météo automatique et les notifications se mettent en pause pendant l'envoi. Les 22 fichiers de la page sont dans `app/src/main/assets/creation_meteo/` (dessinés par `creations/gen_creation_meteo.py`, rien de Kymco ni de Noodoe). Format : voir `PROTOCOLE.md`.

## Mise à jour dans l'appli (V8)
Le numéro de version (« V9 · 0.9.0 ») est affiché en haut à droite de l'écran principal dans une pastille ↻ (verte « prête » quand une nouvelle version est téléchargée) ; un appui dessus fait la même chose que le bouton « Mettre à jour » du bloc « Mise à jour de l'appli ». À l'ouverture (puis toutes les 6 h), l'appli cherche la dernière publication `kymco-v…` du dépôt public sur GitHub. Si elle est plus récente, elle la télécharge tout de suite et contrôle que c'est bien Kymco CV3 et bien une version plus récente. Le bouton change de texte selon l'étape (Mettre à jour → Recherche… → Téléchargement N % → Installer la 0.9.0). Une fois la version téléchargée, l'installation démarre **toute seule** (une fois par version ; pas pendant une liaison avec le scooter ; seulement si Android a déjà l'autorisation « Installer des applis inconnues »). Android affiche alors sa fenêtre : **un appui sur « Installer »**, sinon le bouton « Installer la … » reste là (Android ne laisse pas une appli installée à la main se remplacer en cachette ; après la première mise à jour faite par l'appli, Android peut ne plus demander de confirmation, sans promesse).
- La première fois, Android demande de cocher « Installer des applis inconnues » pour Kymco CV3.
- L'appli se ferme pendant la mise à jour : il faut d'abord déconnecter le scooter.
- Autorisations ajoutées : Internet (GitHub seulement) et installer des applis.
- Même clé de signature à chaque version : c'est ce qui permet l'installation par-dessus.

## Ce que fait la partie Bluetooth (V1)
- Fait d'abord la « prise de contact » de l'appli d'origine (demande d'infos au format brut, réponse lue et résumée dans le journal), puis laisse envoyer les autres commandes.
- Liste les appareils Bluetooth déjà associés au téléphone (★ = ressemble au tableau de bord) et se connecte à celui qu'on choisit.
- « Lire les infos » : demande au tableau de bord de se présenter.
- « Envoyer l'heure » : lui donne l'heure du téléphone (et le niveau de batterie du téléphone).
- « Notification test » : affiche un petit message d'essai sur le tableau de bord.
- « Démarrage complet » : refait dans l'ordre ce que fait l'appli d'origine au démarrage (« compatible », infos, heure).
- Journal détaillé (heure, octets envoyés et reçus, noms des commandes) : « Copier » ou « Partager » pour me l'envoyer.

## Ce qu'elle ne fait pas (volontairement)
- Aucune commande qui change les réglages du scooter (réglages d'usine, mise à jour du firmware, mode usine) : elles ne sont même pas dans le code d'envoi.
- Rien du scooter ni de vos messages ne quitte le téléphone (Bluetooth seulement). Internet sert uniquement à chercher la mise à jour de l'appli. Pas de compte Kymco/Noodoe nécessaire.
- **Guidage GPS** (V33, à essayer) : Google Maps calcule le trajet ; l'appli lit sa notification de navigation, ouvre la page navigation du scooter (négociation `0A`) et envoie le symbole du virage (numéros de la liste d'origine : tout droit, à droite, à gauche, légèrement, demi-tour, rond-point, sortie, arrivée) et la distance (commande `08`, sans image). Écran « Guidage GPS » avec un bouton d'essai. V34 : vrais numéros de symboles après le premier essai (V33 ne montrait qu'un point). V35 : la page navigation du scooter ne dessine rien toute seule ; l'appli lui envoie maintenant chaque flèche en petite image (dessins dans `assets/guidage/`, fabriqués par `creations/gen_fleches_guidage.py`). Il faut l'« Accès aux notifications ».
- Pas encore : photos du tableau de bord (le scooter refuse nos transferts d'images).

## Installer
1. Sur le téléphone, ouvrir https://github.com/Manuel-Vigie/appli-manu/releases et télécharger `KymcoCV3.apk` (version `kymco-v0.17.0`).
2. L'ouvrir et autoriser l'installation depuis cette source. Une nouvelle version s'installe par-dessus l'ancienne.
3. **Garder l'appli Noodoe** installée. Avant un essai : dans Noodoe, « Forcer l'arrêt » (Réglages Android > Applis > Noodoe), car le tableau de bord ne parle qu'à une appli à la fois.
4. Le tableau de bord doit déjà être associé au téléphone (réglages Bluetooth). Ne pas le dissocier, ne pas le réinitialiser, ne pas l'associer à un autre téléphone : il ne retient que le dernier.

## Le journal
Il contient la réponse du tableau de bord, qui peut comporter des identifiants du scooter (numéro de série…). Le donner à Claude dans la conversation, mais **ne pas le publier** dans ce dépôt public.

## Compilation
Faite par GitHub Actions (`.github/workflows/kymco-android.yml`) : tests du protocole, puis APK publié dans Releases (`kymco-v<version>`, fichier `KymcoCV3.apk`). Même clé de signature publique que les autres applis Android du dépôt.
Pas de bibliothèque externe : seulement Android et Kotlin. `Protocol.kt`, `SequenceLink.kt` et `Messages.kt` n'utilisent pas Android et sont testés sur ordinateur (`app/src/test`).

Voir aussi `JOURNAL.md`, `PROTOCOLE.md`, `NOTICE.md`.
