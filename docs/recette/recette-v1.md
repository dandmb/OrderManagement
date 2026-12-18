# Recette v1 : non-régression de bout en bout (2026-12-18)

Code recetté : `develop` à jour (f7a4598), branche `feature/CTT-26-recette-finale`, jar `build/libs/order-management-0.0.1-SNAPSHOT.jar` (build du 2026-12-18T13:02:46Z).
Sources des attendus : `docs/decisions.md`, `docs/sujet-regles-visibles.md`, `docs/stories/*.md` (jamais `src/main`, jamais le PDF du sujet).

**Verdict : 183 cas du script, 182 PASS, 0 FAIL, 1 SKIP (non réalisable en boîte noire). Collection Postman : 33 assertions, 33 PASS. Aucune anomalie du code.**

## Exécution

- Application lancée par le testeur : `java -jar build/libs/order-management-0.0.1-SNAPSHOT.jar --server.port=8081 --spring.profiles.active=dev` (JDK 21), base PostgreSQL du compose déjà démarrée (données de démonstration : clients 1 STANDARD, 2 PREMIUM, 3 VIP ; produits 1 à 5). Arrêtée à la fin (port 8081 libéré).
- Script : `docs/recette/scripts/recette-v1.py` (Python 3, bibliothèque standard, une ligne `PASS` / `FAIL` / `SKIP` par cas, code de sortie 1 si un cas échoue, 2 si l'application est injoignable). Durée : environ 50 s.
- Exécuté deux fois de suite (rejouable) : mêmes résultats, 250 commandes créées par exécution.
- Le script a été vérifié capable d'échouer : une copie avec trois attendus volontairement faux (un montant, un code d'erreur, le délai d'attente du job) a produit 3 `FAIL` et le code de sortie 1.

### Rejouer

```
# 1. base et application (profil dev, par défaut)
docker compose up -d
JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home \
  $JAVA_HOME/bin/java -jar build/libs/order-management-0.0.1-SNAPSHOT.jar --server.port=8081

# 2. script de non-régression (options : --base-url, --db-container, --no-db, --job-timeout)
python3 -I docs/recette/scripts/recette-v1.py --base-url http://localhost:8081

# 3. collection Postman, sans newman (Node >= 18 ; les scripts `pm` de la collection sont émulés)
node docs/recette/scripts/postman-runner.mjs http://localhost:8081
```

Le conteneur PostgreSQL est détecté par `docker ps` (nom contenant `postgres`) ; `--no-db` ignore les cas qui lisent le stock ou vieillissent des commandes (SKIP).

## Préparation de données

- Toutes les commandes sont créées par l'API. Aucun client ni produit n'est créé (aucune route) : les données de démonstration sont utilisées telles quelles.
- **Seule écriture en base** : `UPDATE orders SET created_at = created_at - interval 'N seconds', reservation_expires_at = ... WHERE id IN (...)` sur des commandes créées par le script, pour simuler le temps (14 min, 15 min 5 s, 16 min, 12 min, 23 h 59, 24 h 5 s, 25 h) et, pour CTT-16 CA2, ramener deux de ces commandes à une même date. Ni statut ni stock n'est écrit.
- Lectures en base (`docker exec ... psql`) : stock des produits (aucune route du catalogue n'existe) et verrou de ligne `SELECT ... FOR NO KEY UPDATE` tenu 4 à 5 s par une transaction externe pour les cas CTT-18 / CTT-19 CA2 (le verrou ne modifie aucune donnée).
- Nettoyage : à la fin, le script annule toutes ses commandes encore ouvertes puis compare les stocks aux stocks initiaux.
- **Fuite de stock connue, voulue** : le cas de la fenêtre de 24 h laisse une commande `CONFIRMED` vieillie de plus de 24 h, donc non annulable : 1 unité du produit 1 de moins par exécution (le script en tient compte dans sa vérification finale). La base de démonstration est passée de 142 à 139 unités du produit 1 pendant cette recette (2 exécutions du script, 1 exécution d'un mutant de contrôle). `docker compose down -v && docker compose up -d` remet les données de départ.

## Résultats par story

| Story | Cas | PASS | FAIL | SKIP | Ce que couvrent les cas |
|---|---|---|---|---|---|
| CTT-8 remises et frais de port | 110 | 110 | 0 | 0 | 17 montants calculés à la main (seuils 100,00 / 100,01 après remise client, 150 / livraison offerte sur le brut, poids 1,000 / 1,001 kg, EUROPE et MONDE, demi-centimes 0,2495 → 0,25, 7,485 → 7,49, VIP 109,78 → 98,80 sans remise volume, produit 5 à 13,5 kg) ; grille de 90 combinaisons (3 statuts × 3 zones × 10 paniers) comparée à une formule indépendante issue de `decisions.md`, avec invariant total = sous-total − remises + port, 2 décimales dans le texte brut ; remises hors port ; 2 règles cachées (voir ci-dessous) |
| CTT-9 création | 23 | 23 | 0 | 0 | 201 + corps complet (clés exactes, lignes par `productId` croissant, prix et poids copiés, `Location`, GET identique, ids distincts) ; stock décrémenté ; échéance = création + 900 s ; stock exact puis 409 `INSUFFICIENT_STOCK` (`productId`, `requestedQuantity`, `availableQuantity`) ; plusieurs lignes dont une insuffisante : rien réservé ; 5 requêtes pour la dernière unité : un seul 201 ; rafale sur le stock de 2 unités ; 10 tours de lignes en ordre inverse sans interblocage ; 400 (lignes vides / absentes / null, quantité 0 / -1 / absente, produit absent, doublon, zone absente / MARS / vide / null / `france`, `customerId` absent / null) ; 422 `UNKNOWN_PRODUCT` (plus petit id cité) et `UNKNOWN_CUSTOMER` ; priorités 400 → 422 → 409 ; erreurs de contraintes toutes listées ; JSON strict (`"2"`, 1.5, JSON illisible, corps vide) ; 415 ; 405 / 404 ; ProblemDetail sans fuite technique |
| CTT-15 consultation | 7 | 7 | 0 | 0 | 200 identique à la création ; statut client enregistré ; 404 `ORDER_NOT_FOUND` + `orderId` ; lecture stricte des identifiants ; `%2B<id>` accepté ; 404 `NOT_FOUND` / 405 ; pas de 500 |
| CTT-16 liste paginée | 11 | 10 | 0 | 1 | enveloppe à 5 clés, page 0 / taille 20 par défaut avec 21 commandes créées, totaux, tri `createdAt` puis `id` décroissants sur 3 pages sans doublon, isolation entre clients, éléments identiques au `GET /orders/{id}`, bornes (`size=1`, `size=100`, dernière page, page vide, `page=100000`), départage à date identique et frontière de page, 400 par paramètre (`page=-1/abc/1.5`, `size=0/-1/101/abc`), paramètre répété → 400, paramètres inconnus / `?id=` / en-têtes ignorés, 404 `CUSTOMER_NOT_FOUND` quelle que soit la page, priorité des paramètres sur le client inconnu, lecture stricte, 405 |
| CTT-10 confirmation | 9 | 9 | 0 | 0 | 200 nominal (échéance null, stock inchangé) ; commande de 14 min : 200 ; après 15 min 5 s : 409 `RESERVATION_EXPIRED` sans écriture (reste `PENDING`, stock inchangé, relance identique, `GET` n'annule rien) ; déjà confirmée / annulée : 409 `INVALID_ORDER_STATUS` avec `currentStatus` et message exact, même après 15 min ; identifiants invalides / inconnus ; 405 / 404 ; deux confirmations simultanées (5 tours) : 200 + 409 `INVALID_ORDER_STATUS` ; deux confirmations d'une commande expirée : deux refus |
| CTT-11 annulation | 8 | 8 | 0 | 0 | PENDING multi-produits : stock rendu exactement ; CONFIRMED annulée ; fenêtre : 409 `CANCELLATION_WINDOW_EXPIRED` à 24 h 5 s sans écriture, 200 à 23 h 59 ; PENDING échue non traitée : 200 ; déjà annulée : 409 `INVALID_ORDER_STATUS` même à 25 h, stock rendu une seule fois ; erreurs d'URL / méthode ; annuler puis confirmer ; deux annulations simultanées (5 tours) |
| CTT-17 expiration | 1 (agrégé, 20 contrôles) | 1 | 0 | 0 | job réel (période par défaut 60 s) : VIP à 15 min (et non 30) et PREMIUM annulées `RESERVATION_EXPIRED`, échéance null, montants inchangés, stock rendu exactement (P1, P2, P3) ; `CONFIRMED`, `CANCELLED` par le client, `PENDING` récente et `PENDING` à 12 min intactes (stock P4 : 3 réservations conservées) ; compteur `orders_reservations_expired_total` +2 au moins ; ensuite confirmation → 409 `RESERVATION_EXPIRED` (message avec l'heure d'échéance), annulation → 409 `INVALID_ORDER_STATUS` ; stock jamais rendu deux fois |
| CTT-18 verrou confirmation (dont 2 cas transverses CTT-18/19) | 4 | 4 | 0 | 0 | transaction externe tenant le verrou de ligne : la confirmation attend (≥ 2 s) puis aboutit ; deux confirmations derrière le verrou : 200 + 409 `INVALID_ORDER_STATUS` ; 6 transactions croisées (création, confirmation, annulation sur 2 produits, 8 tours) sans 500 ; compteur `orders_concurrent_modifications_total` inchangé sur toute la recette |
| CTT-19 verrou annulation | 3 | 3 | 0 | 0 | annulation qui attend le verrou puis aboutit ; deux annulations derrière le verrou : 200 + 409, stock rendu une fois ; annulation et confirmation simultanées (8 tours, les deux entrelacements observés) : état final `CANCELLED`, stock exact |
| Actuator | 4 | 4 | 0 | 0 | `health` 200 `UP` ; `info` : nom, version `0.0.1-SNAPSHOT`, date du build ; `prometheus` : `orders_reservations_expired_total`, `orders_reservation_expiry_pass_seconds`, `orders_concurrent_modifications_total` présentes, sans identifiant en étiquette ; `env` / `beans` / `metrics` non exposés (404) |
| OpenAPI | 2 | 2 | 0 | 0 | `/v3/api-docs` : 5 routes, codes de succès et d'erreur documentés par route ; Swagger UI disponible en `dev` |
| Nettoyage | 1 | 1 | 0 | 0 | stocks finaux = stocks initiaux (avec la fuite attendue de 1 unité du produit 1) |
| **Total** | **183** | **182** | **0** | **1** | |

### Règles cachées du PDF (non implémentées, vérifiées absentes)

| Règle | Cas | Attendu | Résultat |
|---|---|---|---|
| Remise de 20 % au-delà de 150 € | STANDARD, 1 × produit 4 (189,90) | remise volume 5 % seule = 9,50 ; total 180,40 (avec 20 % : 151,92) | PASS |
| idem | VIP, 3 × produit 4 (569,70) | 10 % + 5 % seulement : 56,97 / 25,64 ; total 487,09 | PASS |
| Réservation de 30 min pour les VIP | VIP, STANDARD, PREMIUM | `reservationExpiresAt` − `createdAt` = 15 min exactement pour les trois | PASS |
| idem | VIP vieillie de 16 min | annulée par le job d'expiration, confirmation → 409 `RESERVATION_EXPIRED` | PASS |

### Lecture stricte des identifiants

Pour `GET /orders/{id}`, `POST /orders/{id}/confirm`, `POST /orders/{id}/cancel` et `GET /customers/{id}/orders`, chacun des 12 mauvais formats `abc`, `1.5`, `1e3`, `0x1`, `0x10`, `%2310` (`#10`), `%201` (` 1`), `1%20` (`1 `), `%20`, `%2B`, `9223372036854775808` et `-9223372036854775809` donne 400 `VALIDATION_ERROR` avec `errors[{field:"id", message:"must be an integer"}]` ; `0` et `-1` donnent 400 « must be greater than 0 » ; `%2B<id>` est accepté (200).

## Collection Postman

`docs/postman/order-management.postman_collection.json` rejouée contre 8081 avec `docs/recette/scripts/postman-runner.mjs` : petit lanceur Node (sans dépendance, newman n'étant pas installé) qui émule l'API `pm` (`test`, sous-ensemble de `expect`, `response`, `collectionVariables`) et exécute les scripts de test de la collection tels quels. 30 requêtes, 33 assertions : **33 PASS, 0 FAIL**. Contrôle de validité du lanceur : une copie de la collection avec un code d'erreur modifié produit bien 1 FAIL.
Limite : l'émulation de `pm` est partielle ; si la collection utilise un jour d'autres constructions de test, le lanceur échouera bruyamment (erreur de script) plutôt que de passer en silence.

## Anomalies

Aucune anomalie du code. Aucun KO.

Observations (hors périmètre fonctionnel, à connaître) :

1. **Course possible avec le job d'expiration.** Les cas qui vieillissent une commande `PENDING` au-delà de 15 min pour la lire « échue mais non traitée » (CTT-10 CA3 à CA5 et CA14, CTT-11 CA4) peuvent être traités par le job (passage toutes les 60 s) entre le vieillissement et la lecture. Le script détecte ce cas (statut ≠ `PENDING` juste après le vieillissement) et recrée la commande, jusqu'à 3 tentatives ; il n'a pas eu à le faire pendant ces exécutions.
2. **Fuite d'une unité du produit 1 par exécution** (commande `CONFIRMED` vieillie de plus de 24 h, non annulable par conception) : voir « Préparation de données ».
3. **Aucun client sans commande** parmi les 3 clients de démonstration, et aucune route pour en créer : CTT-16 CA3 n'est exécutable que sur une base neuve (le script le fait automatiquement dans ce cas, sinon SKIP).

## Non vérifiable en boîte noire (renvoyé aux tests automatisés du dev)

| Critère | Raison |
|---|---|
| Frontières exactes : 14 min 59,999999 s / 15 min pile (CTT-10 CA2 et CA3, CTT-17 CA2) ; 23 h 59 min 59,999999 s / 24 h pile (CTT-11 CA3) ; heure de création = horloge | l'horloge n'est pas pilotable, le temps réel passe pendant l'appel ; testé ici à ±5 s et à 14 min / 23 h 59 (tests avec `MutableClock`) |
| CTT-9 CA4 (le statut client ne suit pas les changements ultérieurs), CTT-15 CA2-CA3 (prix du catalogue modifié après la création) | aucune route ne modifie client ou catalogue ; sans écriture directe en base, la copie à la création n'est vérifiée que par construction (valeurs égales au catalogue) |
| CTT-17 CA4 (lot de 100 par passage, plus anciennes d'abord), CA5 (erreur sur une commande sans arrêter les autres), CA7 / CA8 / CA9 (deux passages simultanés, job contre confirmation ou annulation), CA10 (désactivé en test), log `info` seulement quand une commande est traitée | exigent une injection de panne, plus de 100 commandes expirées ou le déclenchement manuel du job ; la course job / confirmation n'est pas reproductible à la demande en boîte noire |
| CTT-18 CA3-CA4 (job premier, confirmation première face au job) | idem |
| CTT-8 CA30 (invariants sur un jeu paramétré, déterminisme sans horloge) | partiellement couvert par la grille de 90 combinaisons via l'API ; l'indépendance du calcul vis-à-vis de Spring / JPA / horloge relève du test unitaire |
| Nombre de requêtes SQL (CTT-15 CA8, CTT-16 CA11, CTT-18 CA6, CTT-19 CA5), absence de pagination en mémoire | compteur SQL interne |
| `@Version` comme filet de sécurité (CTT-19 CA6), `CONCURRENT_MODIFICATION` | aucun chemin connu ne le produit (le compteur reste à 0) ; test à deux transactions entrelacées du dev |
| Couverture JaCoCo, ktlint, architecture Spring Modulith, Dockerfile, CI | build, hors API |

## Fichiers

- `docs/recette/scripts/recette-v1.py` : script de non-régression (183 cas).
- `docs/recette/scripts/postman-runner.mjs` : lanceur de la collection Postman sans dépendance.
- `docs/recette/recette-v1.md` : ce rapport.
- Note en tête ajoutée aux rapports `CTT-10`, `CTT-11`, `CTT-17`, `CTT-18`, `CTT-19` (qui citaient des scripts de dossier temporaire). Les rapports CTT-8, CTT-9, CTT-15 et CTT-16 ne citent pas de script temporaire : inchangés.

## Rapport au lead

- 183 cas : 182 PASS, 0 FAIL, 1 SKIP (CTT-16 CA3, aucun client sans commande en base de démonstration). Postman : 33/33 PASS via `postman-runner.mjs`.
- Anomalies du code : aucune. Règles cachées : vérifiées non implémentées (pas de 20 %, VIP à 15 min).
- Préparation : commandes créées par l'API ; seule écriture en base = recul de `created_at` / `reservation_expires_at` de mes commandes ; fuite voulue de 1 unité du produit 1 par exécution (stock 142 → 139 après 3 passages).
- Application arrêtée (8081 libéré). Aucun commit, aucune modification du code applicatif.
