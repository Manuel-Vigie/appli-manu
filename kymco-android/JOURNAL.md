# Kymco CV3 (Android) — journal

Outil d'essai pour parler en Bluetooth au tableau de bord du Kymco CV3, à la place de l'appli KYMCO Noodoe (arrêtée le 01/01/2027).
Dossier Android (Kotlin, sans bibliothèque), compilé par GitHub Actions, APK `KymcoCV3.apk` dans Releases (`kymco-v<version>`).

## Fichiers
- `app/src/main/java/fr/kymco/Protocol.kt` : format des paquets et des commandes (sans Android, testé).
- `app/src/main/java/fr/kymco/SequenceLink.kt` : numéros, accusés de réception, renvoi après 3 s (un seul), morceaux reçus en désordre (sans Android, testé).
- `app/src/main/java/fr/kymco/MainActivity.kt` : l'écran, la connexion Bluetooth (RFCOMM/SPP), le journal coloré.
- `app/src/main/java/fr/kymco/Decor.kt` : palette, fond (dégradé + trame), icônes dessinées au trait. `Button3D.kt` : boutons en relief (face + socle, appui animé avec rebond). `Cockpit.kt` : le compteur animé (hors ligne / connexion / en ligne, aiguille, ondes, compteurs envoyés/reçus). Tout est dessiné à la main avec Canvas : aucune image, aucune bibliothèque.
- V3 : `Entretien.kt` (carnet : pièces, intervalles km/mois, niveaux OK / bientôt / retard, fichier texte ; sans Android, testé) + `EntretienActivity.kt` (écran). `Trajet.kt` (distance haversine, stats, fichier CSV d'un trajet, export GPX ; sans Android, testé) + `Fmt.kt` (nombres, durées, dates à la française ; testé). `TrajetService.kt` (service au premier plan, GPS 1 s, un fichier par trajet dans `filesDir/trajets`) + `TrajetsActivity.kt` / `TrajetDetailActivity.kt` (écrans). `Parking.kt` (dernière place du scooter dans les préférences) + `ScooterActivity.kt` (boussole). `FichiersProvider.kt` (partage du GPX, dossier `cacheDir/partage` seulement). `Ui.kt` (page, légende, touches, afficheur `Lecture`, `Barre`) et `Vues.kt` (`TraceView`, `Boussole`).
- V4 : `Accueil.kt` (prise de contact au format brut `05 00 00 00 00` avant les paquets `5A FF`, lecture de la réponse `85…`, 3 essais de 5 s ; sans Android, testé par `AccueilTest.kt`).
- `app/src/test/java/fr/kymco/` : les tests ; les valeurs attendues viennent d'un second programme indépendant (Python) écrit d'après la lecture de l'appli d'origine.
- `PROTOCOLE.md` : ce qu'on sait du protocole, et ce qu'il reste à vérifier.

## Pièges connus
- Rien n'a été vérifié sur un vrai tableau de bord avant la V1 : si la connexion échoue ou si le tableau de bord ne répond pas, le journal dira où.
- Le tableau de bord ne parle qu'à une appli à la fois : forcer l'arrêt de Noodoe avant l'essai.
- Les accusés de réception reproduisent un détail de l'appli d'origine (le numéro d'accusé 0 compte même sans octet de contrôle). Si le journal montre des « Pas de réponse », regarder d'abord de ce côté.
- L'apparence n'a pas été vue sur un vrai téléphone : les proportions ont été contrôlées sur un aperçu refait à l'identique sur ordinateur (mêmes cotes), et la compilation par GitHub. Si un bouton ou un texte est mal placé, demander une capture d'écran.
- `targetSdk` 34 (et non 35) pour éviter l'affichage « bord à bord » d'Android 15 sur cet écran sans barre d'outils.
- Ne jamais ajouter d'envoi libre d'octets ni les commandes de réglages d'usine / firmware / mode usine.
- Dépôt public : ne pas y mettre l'APK de Noodoe, son code décompilé, ses images ni un journal contenant des identifiants du scooter.

- V3 : les données (carnet, trajets, place du scooter) restent sur le téléphone ; aucune autorisation Internet. Les cartes s'ouvrent par une appli externe (Maps) : la trace est dessinée sans fond de carte. Les intervalles d'entretien ne sont volontairement pas pré-remplis (pas de valeur inventée) : Manuel les lit dans le carnet d'entretien du scooter.
- V3 : le GPS tourne dans un service au premier plan (`foregroundServiceType="location"`, autorisations FOREGROUND_SERVICE_LOCATION et POST_NOTIFICATIONS). Android 14+ exige que la position soit déjà autorisée au démarrage : l'écran Trajets la demande avant de lancer le service.
- V3 : la place du scooter est notée à la fin d'un trajet, à une coupure Bluetooth non voulue (position récente < 5 min, sans allumer le GPS) ou à la main. Non essayé sur un vrai téléphone ni en roulant.
- V3 : la boussole utilise le capteur « vecteur de rotation » + déclinaison magnétique ; téléphone debout ou à plat. Si la flèche est décalée, vérifier d'abord le recalibrage du téléphone (dessiner un 8).

- V4 : premier essai sur un vrai scooter (18/12/2026) : connexion RFCOMM réussie une fois l'appli Noodoe mise au repos (autorisation « Appareils à proximité » retirée + arrêt forcé ; avant, le scooter refusait en 0,2 s), mais aucune réponse aux paquets `5A FF`. Cause probable : la prise de contact brute manquait (voir PROTOCOLE.md). À confirmer avec le prochain journal.
- Les noms Bluetooth du scooter contiennent un code propre à lui (ex. `KYMCO Noodoe xxxxxx`) : ne pas l'écrire dans ce dépôt public.

## À faire ensuite (selon ce que montrera le journal)
Décoder la réponse « infos » ; lire/écrire le plan d'entretien et le kilométrage dans le tableau de bord (commandes MAINTENANCE_PLAN, voir PROTOCOLE.md) pour remplacer la saisie à la main ; état en roulant (carburant, autonomie) ; réglages (unités, luminosité) ; vrais appels / SMS / notifications du téléphone ; météo ; navigation ; photos du tableau de bord.

## Historique
- V1 (18/12/2026) : création (version 0.1.0). Connexion Bluetooth, lecture des infos, heure, notification de test, « Démarrage complet », journal à copier/partager. Tests du protocole sur ordinateur ; non essayée sur un vrai scooter.
- V2 (18/12/2026) : nouvelle apparence (version 0.2.0). Thème sombre « tableau de bord » ; compteur animé en haut (aiguille qui balaie le cadran à l'ouverture et à la connexion, bondit et envoie une onde à chaque message, compteurs ENVOYÉS/REÇUS, voyant d'état) ; boutons 3D colorés qui s'enfoncent à l'appui (rebond, léger vibreur) ; touches grisées quand l'action n'est pas possible (pas connecté) ; liste d'appareils dans une pilule ; journal en couleurs (→ cyan, ← vert, erreurs rouge) qui ne saute plus en bas quand on lit plus haut ; page défilante ; entrée en scène animée ; nouvelle icône (compteur). Aucun changement du protocole ni des commandes envoyées. Non vu sur un vrai téléphone.
- V3 (18/12/2026) : trois fonctions du téléphone (version 0.3.0). **Entretien** : carnet de pièces (huile moteur, filtres, courroie, freins, pneus…), rappel par kilométrage et/ou par durée, barre d'avancement, « Fait aujourd'hui », historique. **Trajets GPS** : enregistrement écran éteint, vitesse / distance / durée en direct, trace dessinée colorée selon la vitesse, liste des trajets, partage en GPX, suppression. **Où est-il ?** : place du scooter (auto ou à la main), distance, boussole, ouverture dans Maps / itinéraire à pied. Nouvelles icônes, page commune `Ui.kt`. Aucun changement du protocole Bluetooth. Tests ajoutés (distances, vitesses, GPX, entretien) ; non vu sur un vrai téléphone.
- V4 (18/12/2026) : prise de contact (version 0.4.0). Après la connexion Bluetooth, l'appli envoie d'abord la demande d'infos au format brut (comme l'appli d'origine), lit la réponse, affiche firmware / protocole / matériel / type dans le journal, puis seulement permet les autres commandes (« Patientez… » sinon). 3 essais de 5 s ; si rien ne vient, elle tente quand même la suite. Le journal s'ouvre sur ses dernières lignes. Tests ajoutés (`AccueilTest`). Aucune commande de réglage ajoutée.
- 18/12/2026 11:17 (essai de Manuel avec la V4, sur son vrai CV3) : accueil réussi du premier coup, « Lire infos » en paquets répond et les accusés de réception fonctionnent. Cause du silence de la V3 confirmée : il manquait la prise de contact brute. Détails dans PROTOCOLE.md. Pas encore essayés : « Heure », « Notification », « Compatible ». (Note sans changement de l'appli, donc sans nouvelle version.)
