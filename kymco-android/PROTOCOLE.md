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

### Numéro d'un accusé seul : constaté sur un vrai CV3 (18/12/2026)
- **Le tableau de bord compte le numéro d'un accusé seul.** Essai V4 : message n°0 (accepté) → réponse du tableau de bord → notre accusé seul portait le numéro 1 (= « le prochain », comme fait l'appli d'origine quand rien n'est en cours) → le vrai message suivant, numéro 1 aussi, restait sans aucune réponse (pas même l'accusé du tableau de bord), message renvoyé ou non, pendant plus d'une minute. Vérifié avec « Heure » puis « Notification », « Compatible », « Lire infos ».
- Même série de messages envoyée **à la file** (« Démarrage complet », comme l'appli d'origine au démarrage) : tout passe. Là, le 2e message part dès l'accusé du 1er (numéro 1, sans accusé dedans), et notre accusé seul pour la 1re réponse arrive PENDANT que le n°1 est en vol, avec le numéro 1 : le tableau de bord le prend pour un doublon et l'ignore.
- Règle retenue (V5) : un accusé seul porte le numéro du dernier paquet déjà envoyé (celui en vol s'il y en a un, sinon le précédent ; 127 si rien n'est encore parti), jamais le prochain. À vérifier sur le scooter ; si le tableau de bord ignorait alors aussi l'accusé qu'il contient, il renverrait sa réponse (visible dans le journal : « Même paquet reçu une deuxième fois ») et la V5 le confirme à nouveau.
- Si rien ne répond après le renvoi, la V5 essaie le même message avec le numéro +1 puis +2 (une fois par liaison) et retient le bon numéro s'il est accepté.
- Le tableau de bord, lui, met en tête de ses accusés seuls le numéro du paquet en vol, ou le prochain s'il n'y en a pas (ex. 129 après sa réponse 128). Il peut mettre deux commandes dans un même paquet (réponse + notification `0xCA`).
- Octet 8 de l'en-tête : les accusés seuls du tableau de bord portent une vraie somme d'en-tête (style iAP2 : `(256 − somme des 8 premiers octets) & FF`, ex. `DE`), ses paquets avec charge portent `00`. Nos paquets portent toujours `00` et sont acceptés (1er message de chaque liaison).
- **Corrigé le 18/12 11:50 (V5) : la règle du numéro de l'accusé seul ci-dessus n'explique pas tout** : avec la V5 le 2e message seul reste sans réponse, même aux numéros +1 et +2. Piste en cours : le tableau de bord n'écoute après le 1er message que si ce 1er message était « Compatible » (voir JOURNAL.md).
- La liaison se ferme d'elle-même environ une minute sans échange réussi (constaté trois fois) : il faudra sans doute un message régulier pour la garder ouverte (pas encore fait).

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

Heure : année − 2000, mois (1–12), jour, heure, minute, seconde, jour de la semaine (lundi = 1 … dimanche = 7).
Au démarrage, l'appli d'origine envoie : IS_VERSION_MATCHED (2.0 seulement), DEVICE_INFO, MOBILE_STATUS, PREFERENCE_SETTING, BREATHING_LIGHT, puis demande l'état de conduite.

## Autres commandes connues (non utilisées)
`03` FILE_QUERY · `04` PREFERENCE_SETTING (unité de distance, de température, format de l'heure, lumière, luminosité, tableau par défaut, langue…) · `06` UPDATE_POI · `07` UPDATE_GROUP_MEMBER · `08` UPDATE_NAVIGATION · `09` UPDATE_WEATHER · `0A`/`0B`/`0D` transfert de fichiers · `0C` RIDING_STATUS · `0E` BREATHING_LIGHT · `13` CALL_STATUS (1 octet d'état + texte de l'appelant) · `14` SMS (texte expéditeur + texte message) · `16` à `1E`, `21` à `26` : mesures, musique, SOS, entretien, état, diagnostic, bornes de recharge…
Envoyées par le tableau de bord (notifications) : `C1` à `CE` (démarrage de trajet, conduite, clé, demande de l'heure `C5`, batterie `C6`, SOS `C7`, lecteur de musique `C8`, changement de réglages `C9`, blocage `CB`, recharge `CE`…).

**À ne jamais envoyer depuis cette appli** : réglages d'usine, mise à jour du firmware, commandes de contrôle qualité d'usine (OQC). Elles ne sont pas dans le code d'envoi.

## À découvrir
- Contenu de la réponse DEVICE_INFO ; valeurs de CALL_STATUS ; format de la météo, de la navigation et du transfert de photos.
- Ce que fait vraiment le tableau de bord quand on lui envoie l'heure ou une notification sans les autres commandes de démarrage (?).
- Ce qui, dans l'appli d'origine, passait par les serveurs du constructeur (météo, cartes, thèmes, mises à jour) : à remplacer ou à laisser de côté. Le Bluetooth seul n'a pas besoin du compte.
