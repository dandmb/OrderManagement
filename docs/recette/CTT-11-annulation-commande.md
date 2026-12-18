# Recette CTT-11 — annulation d'une commande (POST /orders/{id}/cancel)

> Script d'origine non conservé ; la non-régression est couverte par `docs/recette/scripts/recette-v1.py` (recette v1, 2026-12-18).

Branche `feature/CTT-11-annulation-commande`. Sources des attendus : story CTT-11 (CA1 à CA9, validée le 2026-12-16) et `docs/decisions.md` (A5, A10, C13, C15b, C16, C16b, tableau des codes). Code source et PDF non lus.

## Méthode et limites

- Recette en boîte noire par appels HTTP sur le jar déjà construit (`build/libs/order-management-0.0.1-SNAPSHOT.jar`), lancé sur le port 8081 (le port 8080 n'a pas été touché, aucun build relancé), base PostgreSQL locale existante, puis arrêté (`pkill`, port 8081 libéré). Scripts rejouables : `/private/tmp/claude-501/s/214999009065/scratchpad/recette11.py` (56 contrôles exécutés) et `list11.py` (cohérence GET / liste).
- Jeux de données : clients 1 (STANDARD) et 2 (PREMIUM), produits 1 et 3 ; commandes ids 149 à 201 toutes créées par `POST /orders` (49 annulées ou refusées selon le cas, voir bilan).
- **Horloge réelle** (jar sans `MutableClock`). Seule préparation de données : `UPDATE orders SET created_at = created_at - <durée>, reservation_expires_at = reservation_expires_at - <durée>` sur des commandes créées par la recette. Aucune modification de statut ni de stock en base ; stock lu en lecture seule. Commandes vieillies : 151 (23 h 59), 152 (24 h), 153 (24 h, CONFIRMED : échéance null donc seule `created_at` bouge), 154 (25 h), 155 (20 min), 156 (25 h, déjà annulée), 161 (30 min, déjà annulée).
- « Rien écrit » vérifié par : base (statut, raison, échéance, `version`), `GET` avant/après (texte identique) et stock.
- Aucun code corrigé, aucun commit, aucun test `src/test` écrit.

## Résultats par critère

| Critère | Requête | Attendu | Obtenu | Résultat |
|---|---|---|---|---|
| CA1 réponse | Client 2 PREMIUM `[p3 x2, p1 x1]` (ordre inversé), `POST /orders/149/cancel` | 200 `application/json` ; `CANCELLED` / `CUSTOMER_REQUEST` ; `reservationExpiresAt` présent à `null` ; `createdAt` inchangé | 200 ; conforme | OK |
| CA1 lignes et montants | Comparaison avec la réponse de création | Lignes par `productId` croissant [1, 3] ; lignes, `amount` (104.79 / 5.24 / 0.00 / 4.00 / 103.55), client, zone identiques | Identiques | OK |
| CA1 stock | Stock p1, p3 avant création / après création / après annulation | [332, 51] → [331, 49] → [332, 51] | Conforme (rendu exact) | OK |
| CA1 relecture | `GET /orders/149` | Même texte JSON que la réponse du cancel | Identique | OK |
| CA1 liste | `GET /customers/2/orders?size=100` (voir anomalie 1) | Commande présente `CANCELLED`, élément identique au `GET` | Présente, `CANCELLED`, élément identique (`list11.py`) | OK |
| CA2 | Client 1 `[p1 x3]` confirmée (200, échéance null, stock 329 inchangé) puis annulée | 200 `CANCELLED` / `CUSTOMER_REQUEST`, échéance `null` (clé présente), montants et lignes inchangés (total 14.97), stock 332 | Conforme | OK |
| CA3 (a) 23 h 59 | PENDING, `created_at` reculé de 23 h 59, cancel | 200 `CANCELLED` / `CUSTOMER_REQUEST`, stock rendu | 200, stock rendu | OK (partiel : 23 h 59 min 59,999999 s non vérifiable) |
| CA3 (b) 24 h | PENDING 152, `created_at` reculé de 24 h | 409 `CANCELLATION_WINDOW_EXPIRED`, `problem+json`, `orderId`, `detail` exact `Order 152 can no longer be cancelled: the 24-hour cancellation window ended at 2026-12-16T00:41:13.394179Z.` | Strictement conforme | OK (partiel : 24 h pile à la µs non vérifiable, testé à 24 h + quelques secondes) |
| CA3 (b) rien écrit | Base, `GET`, stock avant/après le refus | `PENDING`, échéance inchangée, `version` 0, stock inchangé | Identique | OK |
| CA3 (c) CONFIRMED 24 h | Commande 153 confirmée puis `created_at` reculé de 24 h | Même 409, `detail` avec son id et son instant ; rien écrit (`CONFIRMED`, échéance null, `version` 1, stock inchangé) | Conforme | OK (même réserve) |
| CA3 (d) 25 h | PENDING 154, cancel puis relance | 409 `CANCELLATION_WINDOW_EXPIRED` à chaque fois, `detail` exact, rien écrit | Conforme (2 fois) | OK |
| CA4 | PENDING 155 vieillie de 20 min (réservation échue), cancel puis 2e cancel | 1re : 200 `CANCELLED` / `CUSTOMER_REQUEST` (pas `RESERVATION_EXPIRED`), échéance null, stock rendu ; 2e : 409 `INVALID_ORDER_STATUS`, stock rendu une seule fois | Conforme ; stock 327 → 327 (jamais +3) | OK |
| CA5 (a) | Commande 156 annulée par l'API, cancel de nouveau immédiatement, 2 fois, puis après `created_at` -25 h, 2 fois | 409 `INVALID_ORDER_STATUS` (jamais `CANCELLATION_WINDOW_EXPIRED`), `orderId`, `currentStatus` `CANCELLED`, `detail` exact `Order 156 is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.` | 4 x 409 conformes, `detail` = `Order 156 is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.` ; base inchangée (`CUSTOMER_REQUEST`, `version` 1), stock = 327 (jamais +2) | OK |
| CA5 (b) | Annulée pour expiration (job CTT-17) | Non produisible sur le jar (statut non modifiable en base par consigne) | Non exécuté : couvert par les tests automatisés | Non exécuté |
| CA6 identifiant invalide | `POST /orders/{abc, 1.5, 1e3, 0, -1, 9223372036854775808}/cancel` | 400 `VALIDATION_ERROR`, `errors` contient `{field: "id", message}` | 6 x 400, champ `id` (« must be an integer » / « must be greater than 0 ») | OK |
| CA6 inexistant | `9223372036854775807` ; dernier id + 1000000 | 404 `ORDER_NOT_FOUND`, `orderId`, `detail` citant l'id | 2 x 404 conformes (« Order {id} not found ») | OK |
| CA6 méthode / route | `GET`, `DELETE /orders/{id}/cancel` ; `POST /orders/{id}/cancelx` | 405 `METHOD_NOT_ALLOWED` x2 ; 404 `NOT_FOUND` | Conforme (404 : « No static resource … », voir observation 3) | OK |
| CA6 intégrité | Commande 157 et stock après ces 11 appels | `PENDING`, stock inchangé | Inchangés | OK |
| Corps ignoré | `POST /cancel` avec JSON, `text/plain`, JSON invalide | 200 `CANCELLED`, corps ignoré, stock rendu | 3 x 200 | OK |
| CA7 | Commande 161 annulée, puis `POST /confirm` immédiat, puis après `created_at` -30 min | 409 `INVALID_ORDER_STATUS` (pas `RESERVATION_EXPIRED`), `orderId`, `currentStatus` `CANCELLED`, `detail` `Order 161 is CANCELLED: only a PENDING order can be confirmed.` ; commande et stock inchangés | Conforme dans les deux cas | OK |
| CA8 | 20 essais, deux `POST /cancel` simultanés (barrière de départ) sur 20 commandes `[p1 x2]` | 1 x 200 + 1 x 409 (`CONCURRENT_MODIFICATION` ou `INVALID_ORDER_STATUS`), jamais 500 ni deux 200, `CANCELLED` / `CUSTOMER_REQUEST`, stock rendu une fois | 20 / 20 : 1 x 200 + 1 x 409 `CONCURRENT_MODIFICATION` ; état et stock conformes ; pas d'interblocage | OK |
| CA9 | 20 essais, `POST /cancel` et `POST /confirm` simultanés | Seuls états finaux : `CANCELLED` / `CUSTOMER_REQUEST` stock base, ou `CONFIRMED` échéance null stock base - 2 ; jamais 500 | 12 x `CANCELLED` (cancel 200, confirm 409 `CONCURRENT_MODIFICATION`, stock rendu), 8 x `CONFIRMED` (confirm 200, cancel 409 `CONCURRENT_MODIFICATION`, stock base - 2) ; aucun état incohérent, aucune 500, aucun interblocage | OK |
| Format des erreurs (C11, C12) | Toutes les réponses d'erreur ci-dessus | `application/problem+json`, `status`, `title`, `detail`, `code`, sans trace ni `com.carbookr` / `org.springframework` / SQL | Conforme ; aucune 500 ; 0 ligne `ERROR` dans le journal (seulement des `WARN` « Concurrent modification » attendus) | OK |
| Cohérence GET / liste | Les 52 commandes du client 1 et celle du client 2 créées par la recette | Élément de la liste identique au `GET` | 0 différence (`CANCELLED` 41, `CONFIRMED` 9, `PENDING` 2 pour le client 1) | OK |

## Bilan

56 contrôles HTTP exécutés (script de 57 lignes dont CA5 b non exécutable) + 1 rejeu de la liste : 0 KO réel. Le seul échec de la première exécution (CA1 liste, `size=200`) était une erreur du script (maximum 100 imposé par CTT-16) ; rejoué avec `size=100` : OK. Critères CA1 à CA9 sans KO ; CA3 validé hors frontières µs, CA5 (b) non exécuté.

## Anomalies et observations

1. Aucune anomalie fonctionnelle.
2. Faux KO de la recette : liste du client demandée avec `size=200` (rejetée à raison en 400). Corrigé dans `list11.py`.
3. Observation (non bloquante, conforme à la story) : le 404 `NOT_FOUND` de `/cancelx` a pour `detail` « No static resource orders/{id}/cancelx. », message du framework, sans trace technique.
4. Non vérifiable sur le jar (horloge réelle) : 23 h 59 min 59,999999 s (testé à 23 h 59), 24 h pile à la microseconde (testé à 24 h + quelques secondes), et la valeur exacte de « fin de fenêtre » est comparée à `createdAt` lu par `GET` + 24 h. À couvrir par les tests `@SpringBootTest` avec `MutableClock`.
5. Non produisible sur le jar : annulée pour expiration (`RESERVATION_EXPIRED`, job CTT-17 absent), cas CA5 (b), couvert par les tests automatisés ; cas strict `CONCURRENT_MODIFICATION` entrelacé (CA8) : observé ici 20 fois sur 20 en HTTP, le cas `INVALID_ORDER_STATUS` de la perdante n'est pas apparu.
6. Effets de bord sur la base locale : 53 commandes créées (ids 149 à 201) : 42 `CANCELLED`, 9 `CONFIRMED`, 2 `PENDING` (152 et 154, refusées car hors fenêtre) ; stock du produit 1 : 332 → 311 (21 unités encore réservées par ces commandes), produit 3 : 51 (rendu).

## Rapport au lead

- CA1 à CA9 : 56 contrôles OK, 0 KO ; CA5 (b) (annulée par le job) non produisible sur le jar, à voir dans les tests automatisés.
- Aucune anomalie fonctionnelle ; `detail`, `orderId`, `currentStatus`, `application/problem+json` conformes partout.
- Concurrence : 20 x deux annulations (1 x 200 + 1 x 409 `CONCURRENT_MODIFICATION`) et 20 x annulation + confirmation (12 `CANCELLED`, 8 `CONFIRMED`), stock toujours cohérent, ni 500 ni interblocage.
- Frontières à la microseconde (23 h 59 min 59,999999 s, 24 h pile) non vérifiables sur le jar : testées à 23 h 59 et 24 h + quelques secondes.
- Préparation de données : `created_at` et `reservation_expires_at` reculés sur les commandes 151 à 156 et 161 seulement ; aucun statut ni stock modifié.
- Jar arrêté, port 8081 libéré ; `./gradlew test` non lancé (aucun test écrit dans `src/test` pour cette recette).
- Rapport : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/recette/CTT-11-annulation-commande.md`.
