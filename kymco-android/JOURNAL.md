# Kymco CV3 (Android) — journal

Outil d'essai pour parler en Bluetooth au tableau de bord du Kymco CV3, à la place de l'appli KYMCO Noodoe (arrêtée le 01/01/2027).
Dossier Android (Kotlin, sans bibliothèque), compilé par GitHub Actions, APK `KymcoCV3.apk` dans Releases (`kymco-v<version>`).

## Fichiers
- `app/src/main/java/fr/kymco/Protocol.kt` : format des paquets et des commandes (sans Android, testé).
- `app/src/main/java/fr/kymco/SequenceLink.kt` : numéros, accusés de réception, renvoi après 3 s (un seul), morceaux reçus en désordre (sans Android, testé).
- `app/src/main/java/fr/kymco/MainActivity.kt` : l'écran, la connexion Bluetooth (RFCOMM/SPP), le journal.
- `app/src/test/java/fr/kymco/` : les tests ; les valeurs attendues viennent d'un second programme indépendant (Python) écrit d'après la lecture de l'appli d'origine.
- `PROTOCOLE.md` : ce qu'on sait du protocole, et ce qu'il reste à vérifier.

## Pièges connus
- Rien n'a été vérifié sur un vrai tableau de bord avant la V1 : si la connexion échoue ou si le tableau de bord ne répond pas, le journal dira où.
- Le tableau de bord ne parle qu'à une appli à la fois : forcer l'arrêt de Noodoe avant l'essai.
- Les accusés de réception reproduisent un détail de l'appli d'origine (le numéro d'accusé 0 compte même sans octet de contrôle). Si le journal montre des « Pas de réponse », regarder d'abord de ce côté.
- `targetSdk` 34 (et non 35) pour éviter l'affichage « bord à bord » d'Android 15 sur cet écran sans barre d'outils.
- Ne jamais ajouter d'envoi libre d'octets ni les commandes de réglages d'usine / firmware / mode usine.
- Dépôt public : ne pas y mettre l'APK de Noodoe, son code décompilé, ses images ni un journal contenant des identifiants du scooter.

## À faire ensuite (selon ce que montrera le journal)
Décoder la réponse « infos » ; réglages (unités, luminosité) ; vrais appels / SMS / notifications du téléphone ; météo ; navigation ; photos du tableau de bord.

## Historique
- V1 (18/12/2026) : création (version 0.1.0). Connexion Bluetooth, lecture des infos, heure, notification de test, « Démarrage complet », journal à copier/partager. Tests du protocole sur ordinateur ; non essayée sur un vrai scooter.
