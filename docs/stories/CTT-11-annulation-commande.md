# CTT-11 — F5 : annulation d'une commande (POST /orders/{id}/cancel)

> **Validée par le lead le 2026-12-16** (avec la révision C16b : échéance effacée à toute annulation).

Statut : à valider par Dan. Branche : `feature/CTT-11-annulation-commande`.
Sources : `docs/decisions.md` (A5, A6, A10, A13, C10, C11, C12, C13, C15b, **C16** qui fixe le cadrage validé par le lead, codes d'erreur et erreurs du framework), `docs/sujet-regles-visibles.md`, `docs/stories/CTT-10-confirmation-commande.md` (contrat étendu, conventions et CA8 repris), `CLAUDE.md`.

## 1. User story

En tant que **client de l'API Carbookr** (appelant de `POST /orders/{id}/cancel`),
je veux **annuler une commande en attente ou confirmée, tant qu'elle a été créée il y a moins de 24 h**,
afin de **ne plus être engagé sur cette commande et que le stock réservé soit immédiatement rendu au catalogue**.

Périmètre : `POST /orders/{id}/cancel` (sans corps), la transition `Order.cancel(now)`, la libération du stock par `catalog.StockService.release(...)` (réintroduite par cette story), les nouveaux refus `CANCELLATION_WINDOW_EXPIRED` et `INVALID_ORDER_STATUS` pour l'annulation. Aucune migration.

## 2. Règles applicables

| Réf. | Règle appliquée dans cette story |
|---|---|
| A5 | L'annulation (PENDING ou CONFIRMED) rend **immédiatement** le stock. |
| A6 | Annulation demandée par le client : `CANCELLED` avec `cancellationReason = CUSTOMER_REQUEST` (`RESERVATION_EXPIRED` est réservé au job, CTT-17). |
| A10 | Fenêtre d'annulation : autorisée si `now < createdAt + 24 h`, refusée à 24 h pile. Annuler une commande déjà `CANCELLED` → 409. |
| A13 | `@Version` sur la commande : conflit → 409 `CONCURRENT_MODIFICATION`. |
| C16-L1 | `POST /orders/{id}/cancel` sans corps → 200 + contrat C10 (`CANCELLED`, `CUSTOMER_REQUEST`). `reservationExpiresAt` = `null` (C16b). Erreurs d'URL comme C13. |
| C16-L2 | Fenêtre jugée sur `createdAt` **tel qu'enregistré** (microseconde). Refus à 24 h pile : 409 `CANCELLATION_WINDOW_EXPIRED`. |
| C16-L3 | PENDING ou CONFIRMED → annulée, stock rendu. Déjà `CANCELLED` (toute raison) → 409 `INVALID_ORDER_STATUS`. Le **statut est vérifié avant la fenêtre**. |
| C16-L4 | PENDING dont la réservation (15 min) est échue mais non traitée par le job → annulation acceptée (`CUSTOMER_REQUEST`), stock rendu une seule fois. |
| C16-L5 | `Order.cancel(now)` vérifie avant toute modification ; le service rend ensuite le stock dans la même transaction (`@Transactional` ordinaire). `StockService.release` : transaction obligatoire, lignes par `productId` croissant, incrément SQL. Un refus n'écrit rien. |
| C16-L6 | Messages `detail` exacts (section 3). |
| C16-L7 | Conflit de version → 409 `CONCURRENT_MODIFICATION` (existant) ; le stock n'est rendu qu'une fois (la transaction perdante est annulée).  *(Révisé par C20 : verrou pris à la lecture de la commande, `flush` retiré.)* |
| C16-L8 | Collection Postman enrichie ; CA8 de CTT-10 rejoué par l'API (ici CA7). |
| C10, C13, C15b | Contrat de réponse inchangé hormis les valeurs ; `reservationExpiresAt` et `cancellationReason` toujours présents ; montants, prix, poids et statut client jamais recalculés ; propriétés d'erreur `orderId` (+ `currentStatus` pour `INVALID_ORDER_STATUS`). |
| C11, C12 | `ProblemDetail` + `code`, `detail` en anglais, aucune trace technique, aucune 500. |
| Codes d'erreur | 400 `VALIDATION_ERROR`, 404 `ORDER_NOT_FOUND`, 404 `NOT_FOUND`, 405 `METHOD_NOT_ALLOWED`, 409 `INVALID_ORDER_STATUS`, 409 `CANCELLATION_WINDOW_EXPIRED`, 409 `CONCURRENT_MODIFICATION`. |
| CLAUDE.md | Horloge via le bean `Clock`, contrôleur mince, DTO de sortie, pas de `data class` pour l'entité, aucune migration. |

## 3. Conventions des critères

- **Horloge** : `MutableClock` fixée à `2026-12-15T10:00:00Z` à la création, déplacée ensuite par le test (vers le futur). Scheduler désactivé : le job n'intervient jamais.
- **Données (C9)** : chaque critère insère ses clients et produits ; les commandes sont créées par `POST /orders` ; `{idO}`, `{idA}`, `{idB}`, `{idK}` sont les identifiants générés. Le stock est lu **directement en base**.
- **Échéance** : `reservationExpiresAt` = `createdAt` + 15 min tant que la commande est `PENDING` ; **`null` dès qu'elle est confirmée ou annulée** (décision Q11 révisée du 2026-12-16) : une échéance présente signifie toujours « du stock est réservé ».
- **Refus** : « rien écrit » = commande inchangée (statut, `cancellationReason`, `reservationExpiresAt`, `version`) et stock inchangé, vérifiés par `GET /orders/{id}` puis en base.
- **Erreurs** : toute réponse d'erreur est `application/problem+json` avec `status`, `title`, `detail` en anglais, `code` ; aucune trace de pile, aucun nom de classe (`com.carbookr`, `org.springframework`), aucun SQL.
- **Messages exacts** (`{t}` = instant ISO-8601 UTC, comme les dates du contrat) :
  - `CANCELLATION_WINDOW_EXPIRED` : `Order {id} can no longer be cancelled: the 24-hour cancellation window ended at {createdAt+24h}.`
  - `INVALID_ORDER_STATUS` (annulation) : `Order {id} is {status}: only a PENDING or CONFIRMED order can be cancelled.`
  - `INVALID_ORDER_STATUS` (confirmation, inchangé) : `Order {id} is {status}: only a PENDING order can be confirmed.`
  - `CONCURRENT_MODIFICATION` : message existant.
- Notation : ST = sous-total, RC = remise client, AC = après remise client, RV = remise volume.

## 4. Critères d'acceptation

**CA1 — Annulation d'une PENDING, plusieurs produits : 200, CANCELLED, stock rendu exactement**
- Given l'horloge à **2026-12-15T10:00:00Z** ; un client K PREMIUM ; un produit A (prix 40,00 ; poids 0,500 kg ; stock 10) ; un produit B (prix 25,00 ; poids 0,300 kg ; stock 5), `idA < idB` ; une commande FRANCE `[ { idB, 1 }, { idA, 2 } ]` (stock après création : A **8**, B **4**) ; puis l'horloge à **10:05:00Z**
- When `POST /orders/{id}/cancel` sans corps
- Then **200** ; corps au contrat C10 :
  - `status` = `CANCELLED`, `cancellationReason` = `CUSTOMER_REQUEST` ;
  - `reservationExpiresAt` = **`null`** (clé présente : plus aucune réservation, Q11 révisée) ; `createdAt` = `2026-12-15T10:00:00Z` ;
  - `lines` par `productId` croissant : A (2, 40.00, 0.500, 80.00) puis B (1, 25.00, 0.300, 25.00) ; `amount` : subtotal 105.00, customerDiscount 5.25, volumeDiscount 0.00, shippingFee 2.00, total 101.75 (jamais recalculés) ;
  - **stock rendu exactement** : A = **10**, B = **5** ;
  - `GET /orders/{id}` renvoie le même texte JSON ; `GET /customers/{idK}/orders` montre la commande `CANCELLED`.
- Calcul : 2 × 40,00 = 80,00 ; 1 × 25,00 = 25,00 ; ST 105,00 ; poids 2 × 0,500 + 0,300 = 1,300 kg ; RC = 105,00 × 5 % = 5,25 ; AC 99,75 (non > 100, RV 0,00) ; port FRANCE 2 × ⌈1,300 − 1⌉ = 2,00 (ST ≤ 150) ; total 99,75 + 2,00 = **101,75**. Stock : A 8 + 2 = 10 ; B 4 + 1 = 5.

**CA2 — Annulation d'une CONFIRMED : 200, stock rendu, échéance null**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande FRANCE `[ { idA, 3 } ]` (stock A = **7**) confirmée à **10:05:00Z** (200, `reservationExpiresAt` null, stock A toujours **7**) ; puis l'horloge à **10:30:00Z**
- When `POST /orders/{id}/cancel`
- Then **200** ; `status` = `CANCELLED` ; `cancellationReason` = `CUSTOMER_REQUEST` ; `reservationExpiresAt` = **`null`** (clé présente) ; `amount.total` = 30.00 ; stock A = **10**.
- Calcul : ST 3 × 10,00 = 30,00 ; AC 30,00 (RV 0,00) ; poids 0,300 kg → port 0,00 ; total **30,00**. Stock : 10 − 3 = 7 à la création, inchangé à la confirmation (A5), 7 + 3 = **10** à l'annulation.

**CA3 — Fenêtre de 24 h : 23 h 59 min 59,999999 s → 200 ; 24 h pile → 409, rien écrit**
- Given trois commandes indépendantes (chacune avec son client STANDARD et son produit A : prix 10,00 ; poids 0,100 kg ; stock 10), créées à **2026-12-15T10:00:00.000000Z** par `POST /orders` FRANCE `[ { idA, 2 } ]` (stock A = **8**) ; la commande (c) est confirmée à 10:05:00Z ; fin de fenêtre = `2026-12-16T10:00:00Z`
  - (a) PENDING, horloge à **2026-12-16T09:59:59.999999Z**
  - (b) PENDING, horloge à **2026-12-16T10:00:00.000000Z**
  - (c) CONFIRMED, horloge à **2026-12-16T10:00:00.000000Z**
- When `POST /orders/{id}/cancel` pour chaque cas
- Then
  - (a) **200** ; `CANCELLED` / `CUSTOMER_REQUEST` ; stock A = **10** ;
  - (b) **409** `CANCELLATION_WINDOW_EXPIRED` ; `orderId` = `{idO}` ; `detail` = `Order {idO} can no longer be cancelled: the 24-hour cancellation window ended at 2026-12-16T10:00:00Z.` ; **rien écrit** : commande `PENDING`, échéance `2026-12-15T10:15:00Z`, stock A = **8** ;
  - (c) **409** `CANCELLATION_WINDOW_EXPIRED` (même `detail`, avec son id) ; rien écrit : commande `CONFIRMED`, `reservationExpiresAt` null, stock A = **8**.
- Calcul : écart (a) = 23 h 59 min 59,999999 s < 24 h ; écart (b) et (c) = 24 h 0 s, non < 24 h (refus à 24 h pile, A10). ST 20,00 ; total 20,00 ; stock 10 − 2 = 8, puis 8 + 2 = 10 en (a) seulement.

**CA4 — PENDING dont la réservation est échue mais non traitée : annulation acceptée (L4)**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande FRANCE `[ { idA, 3 } ]` (échéance `10:15:00Z`, stock A = **7**) ; puis l'horloge à **10:20:00Z** (échéance dépassée, job absent)
- When `POST /orders/{id}/cancel`, puis une seconde fois à **10:21:00Z**
- Then première requête : **200** ; `status` = `CANCELLED` ; `cancellationReason` = **`CUSTOMER_REQUEST`** (et non `RESERVATION_EXPIRED`) ; `reservationExpiresAt` = **`null`** ; stock A = **10** ; seconde requête : **409** `INVALID_ORDER_STATUS` ; stock A = **10** (rendu une seule fois, jamais 13).
- Calcul : écart 10:20:00 − 10:00:00 = 20 min ≥ 15 min (échue) mais < 24 h (fenêtre ouverte) ; ST 30,00 ; total 30,00 ; stock 10 − 3 = 7, puis 7 + 3 = 10.

**CA5 — Commande déjà CANCELLED : 409 `INVALID_ORDER_STATUS`, rien écrit, même au-delà de 24 h**
- Given l'horloge à **10:00:00Z** ; deux commandes, chacune avec son client STANDARD et son produit A (prix 10,00 ; stock 10) créées par `POST /orders` `[ { idA, 2 } ]` (stock **8**) :
  - (a) annulée par l'API à 10:05:00Z (200, `CUSTOMER_REQUEST`, stock **10**) ;
  - (b) passée **directement en base** à `CANCELLED` / `RESERVATION_EXPIRED`, le test rendant lui-même le stock (stock **10**, ce que fera le job CTT-17)
- When `POST /orders/{id}/cancel` pour chacune à **10:30:00Z**, puis de nouveau à **2026-12-16T10:00:00Z** (24 h pile : fenêtre échue)
- Then à chaque requête, pour (a) et (b) : **409** `INVALID_ORDER_STATUS` (et **non** `CANCELLATION_WINDOW_EXPIRED` : le statut est vérifié avant la fenêtre) ; `orderId` = `{idO}` ; `currentStatus` = `CANCELLED` ; `detail` = `Order {idO} is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.` ; rien écrit : `cancellationReason` reste `CUSTOMER_REQUEST` en (a) et `RESERVATION_EXPIRED` en (b) ; stock = **10** (jamais 12).

**CA6 — Erreurs d'URL et de méthode**
- Given une commande PENDING `{idO}` (produit A stock 10, ligne de 1, stock **9**) ; l'horloge à **10:05:00Z** ; aucune commande `{idX}`
- When `POST /orders/{valeur}/cancel` pour `abc`, `1.5`, `1e3`, `0`, `-1`, `9223372036854775808` ; puis `{idX}` = 9223372036854775807, puis dernier id + 1000000 ; puis `GET /orders/{idO}/cancel`, `DELETE /orders/{idO}/cancel`, `POST /orders/{idO}/cancelx`
- Then les six premières : **400** `VALIDATION_ERROR`, `errors` contient `{ field: "id", message }` ; les deux suivantes : **404** `ORDER_NOT_FOUND`, `orderId` = `{idX}`, `detail` citant `{idX}` ; GET et DELETE : **405** `METHOD_NOT_ALLOWED` ; `/cancelx` : **404** `NOT_FOUND` (et non `ORDER_NOT_FOUND`) ; jamais 500 ; `{idO}` reste `PENDING`, stock A = **9**.

**CA7 — Annuler puis confirmer : 409 `INVALID_ORDER_STATUS` (CA8 de CTT-10 rejoué de bout en bout)**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande `[ { idA, 1 } ]` (stock **9**) annulée par `POST /orders/{id}/cancel` à **10:05:00Z** (200, stock **10**)
- When `POST /orders/{id}/confirm` à **10:06:00Z** (cas a), puis à **10:30:00Z** (cas b, après l'échéance d'origine)
- Then dans les deux cas **409** `INVALID_ORDER_STATUS` (et **non** `RESERVATION_EXPIRED`) ; `orderId` = `{idO}` ; `currentStatus` = `CANCELLED` ; `detail` = `Order {idO} is CANCELLED: only a PENDING order can be confirmed.` ; commande inchangée (`CANCELLED`, `CUSTOMER_REQUEST`, échéance `null`) ; stock A = **10**.

> **CA8 et CA9 remplacés par CTT-19 (2026-12-16, décision C20)** : l'annulation verrouille la commande dès sa lecture ; chaque cas de concurrence n'a plus qu'un seul résultat (CTT-19 CA1 à CA3), sans `CONCURRENT_MODIFICATION`.

**CA8 — Deux annulations simultanées : une 200, l'autre 409, stock rendu une seule fois**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande `[ { idA, 2 } ]` (stock A = **8**) ; l'horloge à **10:05:00Z** ; deux threads lancent `POST /orders/{id}/cancel` simultanément (départ synchronisé, test répété sur plusieurs commandes)
- When les deux requêtes se terminent
- Then **exactement une** réponse **200** ; l'autre **409** `CONCURRENT_MODIFICATION` (conflit `@Version`) ou, si elle démarre après la validation de la première, `INVALID_ORDER_STATUS` ; jamais de 500, jamais deux 200 ; commande finale `CANCELLED` / `CUSTOMER_REQUEST` ; stock A = **10** (8 + 2 une seule fois, jamais 12).
- Le cas strict `CONCURRENT_MODIFICATION` est prouvé de façon déterministe par un test à deux transactions entrelacées (les deux ont lu la commande `PENDING` avant la première validation) : la transaction perdante est annulée et ne rend pas le stock.

**CA9 — Annulation et confirmation simultanées : états finaux cohérents**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande `[ { idA, 2 } ]` (stock A = **8**) ; l'horloge à **10:05:00Z** ; un thread lance `POST /orders/{id}/cancel`, un autre `POST /orders/{id}/confirm`, simultanément (test répété)
- When les deux requêtes se terminent
- Then jamais de 500 ; l'état final est **l'un des deux seuls** suivants :
  - `CANCELLED` / `CUSTOMER_REQUEST` et stock A = **10** (annulation 200 ; la confirmation a reçu 200 puis a été suivie de l'annulation, ou 409 `INVALID_ORDER_STATUS` ou `CONCURRENT_MODIFICATION`) ;
  - `CONFIRMED` (`reservationExpiresAt` null) et stock A = **8** (confirmation 200 ; l'annulation a reçu 409 `CONCURRENT_MODIFICATION`).
- Jamais `CONFIRMED` avec stock 10, ni `CANCELLED` avec stock 8, ni stock 12. Toute réponse 200 correspond à l'état final ou à une étape qui y mène ; toute réponse 409 porte l'un des codes listés.

## 5. Cas limites

| Limite | Valeur | Résultat | CA |
|---|---|---|---|
| Fenêtre d'annulation | **23 h 59 min 59,999999 s** | 200, stock rendu | CA3 (a) |
| Fenêtre d'annulation | **24 h pile** (PENDING et CONFIRMED) | 409 `CANCELLATION_WINDOW_EXPIRED`, rien écrit | CA3 (b), (c) |
| Annulation après 15 min mais avant 24 h | 20 min, PENDING non traitée | 200, `CUSTOMER_REQUEST` | CA4 |
| Stock exact | A 8 → 10 ; B 4 → 5 ; A 7 → 10 | rendu de la quantité exacte, jamais plus | CA1, CA2, CA4 |
| Stock après refus ou relance | 8 (24 h) ; 10 (déjà annulée) | inchangé | CA3, CA4, CA5 |
| Statut avant fenêtre | CANCELLED au-delà de 24 h | 409 `INVALID_ORDER_STATUS` | CA5 |
| Annulée puis confirmée | avant et après 15 min | 409 `INVALID_ORDER_STATUS` | CA7 |
| Identifiant | 0 ; -1 ; `abc` ; `1.5` ; `1e3` ; 9223372036854775808 | 400, champ `id` | CA6 |
| Identifiant | 9223372036854775807 inexistant | 404 `ORDER_NOT_FOUND` | CA6 |
| Méthode / route | GET, DELETE ; `/cancelx` | 405 ; 404 `NOT_FOUND` | CA6 |
| Concurrence | 2 annulations | 1 × 200 + 1 × 409 ; stock rendu une fois | CA8 |
| Concurrence | annulation + confirmation | 2 états finaux cohérents | CA9 |

Non applicables à cette story (aucun calcul de montant, les montants sont conservés tels qu'enregistrés ; CA1 à CA4 vérifient seulement qu'ils ne changent pas) : seuils 100,00 / 100,01 et 150,00 / 150,01, poids 1,000 / 1,001 kg. Délais 14 min 59 s / 15 min : propres à la confirmation (CTT-10) ; ici, seule compte la fenêtre de 24 h.

## 6. Hors périmètre

- Job planifié d'expiration (60 s, `FOR UPDATE SKIP LOCKED`, raison `RESERVATION_EXPIRED`) : CTT-17, y compris la concurrence annulation / job.
- Confirmation, création, consultation, liste : acquises (CTT-9, CTT-10, CTT-15, CTT-16) ; seules leurs lectures d'une commande annulée sont vérifiées ici.
- Motif d'annulation fourni par l'appelant, date d'annulation (`cancelledAt`), remboursement : non prévus, aucun champ ajouté au contrat.
- Corps ou en-têtes sur `POST /cancel` : ignorés (même traitement que Q14 de CTT-10), non testés.
- Sécurité et contrôle de propriétaire (v2.0.0) ; aucune migration.
- Livrable de fin de story (CLAUDE.md, C16-L8) : enrichir `docs/postman/order-management.postman_collection.json` (annulation PENDING, annulation CONFIRMED, 409 `CANCELLATION_WINDOW_EXPIRED`, 409 `INVALID_ORDER_STATUS`, annuler puis confirmer, 400, 404, 405), puis la rejouer contre l'application locale.

## 7. Questions ouvertes

Aucune. Les points qui auraient pu en faire naître sont tranchés par C16 (L2 valeur enregistrée, L3 statut avant fenêtre, L4 réservation échue) ou repris de CTT-10 (Q11 révisée : échéance effacée à toute annulation, Q12 noms des propriétés, Q13 champs nuls présents).

## Rapport au lead

- Fichier produit : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/stories/CTT-11-annulation-commande.md`.
- 9 critères d'acceptation (CA1 à CA9) : PENDING multi-produits, CONFIRMED, fenêtre 24 h (23 h 59 min 59,999999 s / 24 h pile, PENDING et CONFIRMED), PENDING échue (L4), déjà CANCELLED (avant fenêtre), URL / 405, CA8 de CTT-10 rejoué, 2 cas de concurrence.
- Stock exact avant/après et calculs détaillés dans chaque critère ; messages `detail` exacts (L6) et propriétés `orderId` / `currentStatus` vérifiés.
- Cas déjà CANCELLED / `RESERVATION_EXPIRED` produit par donnée de test en base (le job relève de CTT-17).
- Seuils 100 / 150 et poids déclarés non applicables, avec motif.
- Questions ouvertes : aucune. Aucune règle inventée, aucun code écrit.
