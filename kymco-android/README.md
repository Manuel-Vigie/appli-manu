# Kymco CV3 (Android)

Outil d'essai, **non officiel**, pour parler au tableau de bord d'un Kymco CV3 en Bluetooth, sans passer par l'appli KYMCO Noodoe (qui s'arrête le 1er janvier 2027).

**État : version 0.5.0. La partie Bluetooth a été essayée le 18/12/2026 sur un vrai CV3 : connexion, prise de contact, « Lire infos », « Heure » et « Démarrage complet » (messages à la file) fonctionnent ; messages envoyés un par un corrigés en V5, à confirmer ; notification de test à essayer** (les trois fonctions du téléphone ci-dessous n'en ont pas besoin). Tout vient de la lecture de l'appli d'origine (voir `PROTOCOLE.md`). Le journal de l'écran sert justement à voir ce que le tableau de bord répond vraiment, pour corriger la suite.

## Apparence
Fond de tableau de bord sombre, grand compteur animé (l'aiguille balaie le cadran à l'ouverture et à la connexion, bondit à chaque message échangé avec le scooter), boutons en relief 3D qui s'enfoncent quand on les touche, journal en couleurs. Tout est dessiné dans l'appli, sans image ni bibliothèque.

## Mon scooter (V3) : fonctions du téléphone
Trois tuiles sous le compteur, qui marchent sans être connecté au scooter :
- **Entretien** : carnet des pièces (huile, filtres, courroie, freins, pneus…) avec rappel par kilométrage et/ou par durée, « Fait aujourd'hui » et historique. Les intervalles sont à régler d'après le carnet d'entretien du scooter (rien n'est inventé). Le kilométrage se recopie du tableau de bord.
- **Trajets GPS** : enregistre la route avec le GPS du téléphone, même écran éteint (une notification reste affichée). Vitesse, distance et durée en direct ; trace dessinée et colorée selon la vitesse ; partage en fichier GPX (Komoot, Strava, Google Earth…).
- **Où est-il ?** : la place du scooter est notée à la fin d'un trajet, quand le Bluetooth se coupe, ou à la main (« Je me gare ici »). Affiche la distance et une boussole ; ouvre Maps ou l'itinéraire à pied.

Les autorisations demandées : position (précise) et notifications. Tout reste sur le téléphone ; toujours pas d'Internet. Les cartes ne sont pas téléchargées par l'appli : Maps s'ouvre à part si on le demande.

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
- Pas d'Internet : aucune autorisation réseau, rien ne quitte le téléphone. Pas de compte Kymco/Noodoe nécessaire.
- Pas encore : météo, navigation, photos du tableau de bord, vrais appels/SMS/notifications du téléphone.

## Installer
1. Sur le téléphone, ouvrir https://github.com/Manuel-Vigie/appli-manu/releases et télécharger `KymcoCV3.apk` (version `kymco-v0.5.0`).
2. L'ouvrir et autoriser l'installation depuis cette source. Une nouvelle version s'installe par-dessus l'ancienne.
3. **Garder l'appli Noodoe** installée. Avant un essai : dans Noodoe, « Forcer l'arrêt » (Réglages Android > Applis > Noodoe), car le tableau de bord ne parle qu'à une appli à la fois.
4. Le tableau de bord doit déjà être associé au téléphone (réglages Bluetooth). Ne pas le dissocier, ne pas le réinitialiser, ne pas l'associer à un autre téléphone : il ne retient que le dernier.

## Le journal
Il contient la réponse du tableau de bord, qui peut comporter des identifiants du scooter (numéro de série…). Le donner à Claude dans la conversation, mais **ne pas le publier** dans ce dépôt public.

## Compilation
Faite par GitHub Actions (`.github/workflows/kymco-android.yml`) : tests du protocole, puis APK publié dans Releases (`kymco-v<version>`, fichier `KymcoCV3.apk`). Même clé de signature publique que les autres applis Android du dépôt.
Pas de bibliothèque externe : seulement Android et Kotlin. `Protocol.kt` et `SequenceLink.kt` n'utilisent pas Android et sont testés sur ordinateur (`app/src/test`).

Voir aussi `JOURNAL.md`, `PROTOCOLE.md`, `NOTICE.md`.
