# CTT-10 — F4 : confirmation d'une commande (POST /orders/{id}/confirm)

> **Révision 2 du 2026-12-16 (décision C15b)** : une confirmation après expiration refuse **sans rien écrire** (commande `PENDING`, stock réservé, libération par le job CTT-17). Elle remplace K3, K6 et la libération du stock dans K7 partout où ils apparaissent ci-dessous (user story, périmètre, tables §2 et §5, rapport). Les critères CA3 à CA5 et CA14 sont réécrits, CA15 est supprimé. Détails en fin de document.

Statut : à valider par Dan. Branche : `feature/CTT-10-confirmation-commande`.
Sources : `docs/decisions.md` (A5, A6, A9, A10 pour mémoire, A13, C10, C11, C13, **C15** qui fixe le cadrage validé par le lead, codes d'erreur et erreurs du framework), `docs/sujet-regles-visibles.md`, `docs/stories/CTT-15-consultation-commande.md` et `CTT-16-liste-commandes-client.md` (contrat de commande, identifiants d'URL et liste repris comme acquis), `CLAUDE.md`.

## 1. User story

En tant que **client de l'API Carbookr** (appelant de `POST /orders/{id}/confirm`),
je veux **confirmer une commande en attente (PENDING → CONFIRMED) dans les 15 minutes de sa création**,
afin de **conserver définitivement le stock réservé ; et, si je confirme trop tard, obtenir un refus clair tout en ayant la certitude que la commande est annulée et que le stock est rendu**.

Périmètre : `POST /orders/{id}/confirm` (sans corps), la transition `Order.confirm(now)`, la libération du stock par `catalog.StockService.release(...)`, et l'extension du contrat C10 (`reservationExpiresAt` null une fois confirmée, ajout de `cancellationReason`) sur **toutes** les routes qui renvoient une commande.

## 2. Règles applicables

| Réf. | Règle appliquée dans cette story |
|---|---|
| A5 | La confirmation **ne touche pas au stock** : elle supprime l'échéance de réservation. Seule l'annulation (ici pour expiration) rend le stock. |
| A6 | Réservation expirée : `CANCELLED` avec `cancellationReason = RESERVATION_EXPIRED` (sinon `CUSTOMER_REQUEST`). Confirmer après expiration → 409. Pas de statut supplémentaire. |
| A9 | Contrôle de `expiresAt` **à la confirmation** (le job de 60 s est une autre story). |
| C15-K1 | `POST /orders/{id}/confirm` sans corps → 200 + contrat C10. Erreurs d'URL comme C13. |
| C15-K2 | Réservation expirée si `now ≥ createdAt + 15 min` : refus à 15 min pile ; acceptée jusqu'à 14 min 59,999999 s (précision de stockage : la microseconde). |
| C15-K3 | Confirmation après expiration : la commande passe en `CANCELLED` / `RESERVATION_EXPIRED`, le stock est rendu, **cette annulation est enregistrée** (l'exception ne l'annule pas), puis 409 `RESERVATION_EXPIRED`. |
| C15-K4 | Commande `CONFIRMED` ou annulée par le client → 409 `INVALID_ORDER_STATUS` (statut actuel en propriété) ; annulée par expiration → toujours 409 `RESERVATION_EXPIRED`. |
| C15-K5 | Contrat C10 étendu à toutes les routes : `reservationExpiresAt` = `null` une fois confirmée ; ajout de `cancellationReason` (`null` sauf commande annulée) ; pas de `confirmedAt`. |
| C15-K6 | `catalog.StockService.release(...)` public, transaction obligatoire, lignes traitées par `productId` croissant ; transition dans `Order.confirm(now)`. |
| C15-K7, A13 | Confirmations concurrentes : l'une 200, l'autre 409 `CONCURRENT_MODIFICATION` (`@Version`) ; libération du stock dans la même transaction, jamais rendue deux fois. Aucune migration. |
| C10, C13 | Contrat de la réponse et des lectures ; une commande lue n'est jamais recalculée (montants, prix, poids, statut client figés) ; une réservation échue non traitée reste lue `PENDING`. |
| C11, C12 | `ProblemDetail` + `code`, messages en anglais, `errors[{field, message}]` ; 405 / 404 de route avec `code` ; aucune 500 ni détail technique. |
| Codes d'erreur | 400 `VALIDATION_ERROR`, 404 `ORDER_NOT_FOUND`, 409 `INVALID_ORDER_STATUS`, 409 `RESERVATION_EXPIRED`, 409 `CONCURRENT_MODIFICATION`, 404 `NOT_FOUND`, 405 `METHOD_NOT_ALLOWED`. |
| CLAUDE.md | Horloge via le bean `Clock` (jamais `Instant.now()`), contrôleur mince, DTO de sortie, pas de `data class` pour l'entité, une migration commitée n'est jamais modifiée (aucune ici). |

## 3. Conventions des critères

- **Horloge** : `MutableClock`, fixée à `2026-12-15T10:00:00Z` au moment de la création, déplacée ensuite par le test (vers le futur) avant l'appel testé. Scheduler désactivé (le job n'intervient jamais).
- **Données (C9)** : chaque critère insère ses clients et produits ; les commandes sont créées par `POST /orders` (CTT-9) ; `{idK}`, `{idA}`, `{idO}`… sont les identifiants générés. Le stock est lu **directement en base** par le test.
- **Créneau** : `createdAt` = instant de l'horloge à la création ; `reservationExpiresAt` = `createdAt` + 15 min (CTT-9). L'échéance de chaque critère est donnée.
- **« Annulation enregistrée »** : vérifiée par un `GET /orders/{id}` ultérieur **et** par lecture en base (autre transaction que celle du `POST /confirm`).
- **Corps de référence** : « corps du POST » = corps de la réponse 201 de la création. Le contrat C10 étendu (K5) ajoute `cancellationReason` ; il est donc `null` dans le corps du POST lui-même.
- Notation : ST = sous-total, RC = remise client, AC = après remise client, RV = remise volume.

## 4. Critères d'acceptation

**CA1 — Confirmation nominale : 200, CONFIRMED, échéance supprimée, stock inchangé**
- Given l'horloge à **2026-12-15T10:00:00Z** ; un client K PREMIUM ; un produit A (prix 40,00 ; poids 0,500 kg ; stock 10) ; un produit B (prix 25,00 ; poids 0,300 kg ; stock 5), `idA < idB` ; une commande FRANCE créée par `POST /orders` `[ { idB, 1 }, { idA, 2 } ]` (stock après création : A **8**, B **4**) ; puis l'horloge à **10:05:00Z** (5 min après la création)
- When `POST /orders/{id}/confirm` sans corps
- Then **200** ; `Content-Type` JSON ; corps au contrat C10 étendu :
  - `id` = id de la commande, `status` = `CONFIRMED`, `shippingZone` = `FRANCE`, `customer` = `{ id: {idK}, status: "PREMIUM" }` ;
  - `reservationExpiresAt` = **`null`** (clé présente, valeur nulle) ; `cancellationReason` = **`null`** ; `createdAt` = `2026-12-15T10:00:00Z` (inchangée) ; aucun champ `confirmedAt` ;
  - `lines` par `productId` croissant : A (2, 40.00, 0.500, 80.00) puis B (1, 25.00, 0.300, 25.00) ;
  - `amount` : subtotal 105.00, customerDiscount 5.25, volumeDiscount 0.00, shippingFee 2.00, total 101.75 (identiques à la création : jamais recalculés) ;
  - **stock inchangé** : A = **8**, B = **4** (ni rendu, ni consommé une seconde fois) ;
  - un `GET /orders/{id}` ensuite renvoie le même texte JSON que la réponse de confirmation.
- Calcul : lignes 2 × 40,00 = 80,00 et 1 × 25,00 = 25,00 → ST 105,00 ; poids 2 × 0,500 + 0,300 = 1,300 kg ; RC = 105,00 × 5 % = 5,25 ; AC 99,75 (non > 100 → RV 0,00) ; port FRANCE 2 × ⌈1,300 − 1⌉ = 2,00 (ST 105,00 ≤ 150) ; total 99,75 + 2,00 = **101,75**. Stock : 10 − 2 = 8 ; 5 − 1 = 4.

**CA2 — Limite haute de la fenêtre : 14 min 59,999999 s → 200**
- Given l'horloge à **10:00:00.000000Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande FRANCE `[ { idA, 1 } ]` (échéance `10:15:00.000000Z`, stock A = **9**) ; puis l'horloge à **10:14:59.999999Z**
- When `POST /orders/{id}/confirm`
- Then **200** ; `status` = `CONFIRMED` ; `reservationExpiresAt` = `null` ; `cancellationReason` = `null` ; `amount.total` = 10.00 ; stock A = **9** (inchangé).
- Calcul : écart = 10:14:59.999999 − 10:00:00.000000 = 14 min 59,999999 s < 15 min, donc non expirée ; ST 10,00 ; AC 10,00 (non > 100) ; 0,100 kg → port 0,00 ; total **10,00** ; stock 10 − 1 = 9.

**CA3 — Limite : 15 min pile → 409, refus sans écriture** *(révision 2 du 2026-12-16 : version simple)*
- Given deux commandes indépendantes (chacune avec son client STANDARD et son produit A (prix 10,00 ; poids 0,100 kg ; stock 10)), créées à **10:00:00.000000Z** par `POST /orders` FRANCE `[ { idA, 1 } ]` (stock A = **9** après création) ; cas (a) horloge à **10:15:00.000000Z** (15 min pile) ; cas (b) horloge à **10:15:00.000001Z** (15 min + 1 µs)
- When `POST /orders/{id}/confirm` pour chaque cas
- Then pour (a) et (b) : **409** ; `code` = `RESERVATION_EXPIRED` ; `detail` en anglais citant l'échéance ; **et**, par `GET /orders/{id}` puis en base : commande **inchangée** (`status` = `PENDING`, `cancellationReason` null, `reservationExpiresAt` = 10:15:00Z, même `version`), stock A = **9** (inchangé : la libération relève du job, CTT-17).
- Calcul : écart (a) = 15 min 0 s ≥ 15 min → expirée (refus à 15 min pile, K2) ; écart (b) = 15 min 0,000001 s → expirée. Contre-exemple de la limite : 14 min 59,999999 s → 200 (CA2).

**CA4 — Confirmation après expiration, plusieurs produits : refus sans écriture**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 40,00 ; poids 0,500 kg ; stock 10) ; un produit B (prix 25,00 ; poids 0,300 kg ; stock **2**) ; une commande FRANCE `[ { idB, 2 }, { idA, 3 } ]` (stock après création : A **7**, B **0**) ; puis l'horloge à **10:20:00Z**
- When `POST /orders/{id}/confirm`
- Then **409** `RESERVATION_EXPIRED` avec `orderId` ; stock A = **7** et B = **0** (inchangés) ; `GET /orders/{id}` : **200**, `status` = `PENDING`, montants d'origine (total **161.50**) ; la commande figure telle quelle dans `GET /customers/{idK}/orders`.
- Calcul : ST = 170,00 ; RV 5 % = 8,50 ; port offert ; total 161,50. Expiration : 20 min ≥ 15 min.

**CA5 — Relance sur une commande expirée : même 409, rien ne change**
- Given l'état final de CA4, l'horloge à **10:20:00Z** puis à **10:45:00Z**
- When `POST /orders/{id}/confirm` une deuxième puis une troisième fois
- Then chaque fois **409** `RESERVATION_EXPIRED` ; commande et stocks identiques à CA4 (A 7, B 0).

**CA6 — Commande déjà annulée par expiration (job), confirmation → 409 `RESERVATION_EXPIRED`, stock inchangé**
- Given (donnée de test, le job relève de CTT-17) un client K, un produit A (prix 10,00 ; stock 10) ; une commande créée par `POST /orders` `[ { idA, 2 } ]` (stock 8), que le test passe **directement en base** à `CANCELLED` / `RESERVATION_EXPIRED` en rendant lui-même le stock (stock 10, ce que fera le job) ; horloge à 10:30:00Z
- When `POST /orders/{id}/confirm`
- Then **409** `RESERVATION_EXPIRED` ; stock A = **10** ; commande inchangée.

**CA7 — Commande déjà CONFIRMED : 409 `INVALID_ORDER_STATUS` avec le statut, même après 15 min**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande `[ { idA, 1 } ]` (stock 9) confirmée à **10:05:00Z** (200, CA1 appliqué) ; puis l'horloge à **10:06:00Z** (cas a) et **10:30:00Z** (cas b, au-delà des 15 min)
- When `POST /orders/{id}/confirm` de nouveau
- Then dans les deux cas **409** ; `code` = `INVALID_ORDER_STATUS` (et **non** `RESERVATION_EXPIRED`, bien que 10:30 soit après l'échéance d'origine : l'échéance a été supprimée) ; propriété du statut actuel = `CONFIRMED` (nom : Q12) ; la commande reste `CONFIRMED` (`reservationExpiresAt` null) ; stock A = **9** (aucun rendu, aucune annulation).
- Calcul : stock 10 − 1 = 9, inchangé par chaque confirmation.

**CA8 — Commande annulée par le client : 409 `INVALID_ORDER_STATUS` (critère reporté à CTT-11 ou via données de test)**
- Note : l'annulation par le client n'existe pas avant CTT-11 ; ce cas **ne peut pas être produit par l'API** dans cette story. Il est couvert ici par des données de test, puis rejoué de bout en bout par CTT-11 (annuler puis confirmer).
- Given un client K, un produit A (prix 10,00 ; stock 10) ; une commande créée par `POST /orders` `[ { idA, 1 } ]` (stock 9), que le test passe **directement en base** à `CANCELLED` / `CUSTOMER_REQUEST` en rendant le stock (stock 10) ; horloge à 10:05:00Z (cas a) puis 10:30:00Z (cas b)
- When `POST /orders/{id}/confirm`
- Then dans les deux cas **409** ; `code` = `INVALID_ORDER_STATUS` (et **non** `RESERVATION_EXPIRED`, même après 15 min) ; statut actuel = `CANCELLED` ; stock A = **10** ; commande inchangée (`cancellationReason` = `CUSTOMER_REQUEST`).

**CA9 — Erreurs d'URL : 400 `VALIDATION_ERROR` et 404 `ORDER_NOT_FOUND`**
- Given une commande existante `{idO}` (PENDING, stock noté) ; aucune commande `{idX}`
- When `POST /orders/{valeur}/confirm` pour `abc`, `1.5`, `1e3`, `0`, `-1`, `9223372036854775808` ; puis pour `{idX}` = 9223372036854775807, puis dernier id + 1000000
- Then les six premières : **400** `VALIDATION_ERROR`, `errors` contient `{ field: "id", message }` ; les deux dernières : **404** `ORDER_NOT_FOUND`, propriété `orderId` = `{idX}`, `detail` en anglais citant `{idX}` ; jamais 500 ; aucune commande modifiée (`{idO}` reste PENDING), aucun stock modifié.

**CA10 — Méthode non supportée et route inconnue ; une lecture n'annule jamais**
- Given une commande PENDING `{idO}` (stock noté, ex. A = 9 après une ligne de 1) ; l'horloge à **10:20:00Z** (échéance dépassée) ; le test déclare qu'aucun `POST` n'a été envoyé
- When `GET /orders/{idO}/confirm` ; `DELETE /orders/{idO}/confirm` ; puis `POST /orders/{idO}/confirmx`
- Then les deux premières : **405** `METHOD_NOT_ALLOWED` avec `code` ; la troisième : **404** `NOT_FOUND` (et non `ORDER_NOT_FOUND`) ; dans les trois cas la commande reste `PENDING` et le stock A = **9** (la lecture et les erreurs de routage n'annulent ni ne confirment rien). Un `GET /orders/{idO}` à 10:20:00Z renvoie lui aussi `PENDING` (C13, Q5 de CTT-15).

**CA11 — Format des erreurs : `ProblemDetail` avec `code`, sans trace technique**
- Given les situations de CA3 (409 `RESERVATION_EXPIRED`), CA7 (409 `INVALID_ORDER_STATUS`), CA9 (400, 404) et CA10 (405)
- When chaque requête est envoyée
- Then pour chaque réponse : `Content-Type` = `application/problem+json` ; `status` égal au statut HTTP ; `title` ; `detail` en anglais, non vide et lisible ; `code` attendu ; corps sans trace de pile, sans nom de classe ou de paquet (`Exception`, `com.carbookr`, `org.springframework`), sans SQL ; aucune 500.

**CA12 — Contrat C10 étendu sur toutes les routes : `POST /orders`, `GET /orders/{id}`, liste, confirmation**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; trois commandes FRANCE `[ { idA, 1 } ]` : O1 créée à **10:00:00Z**, O2 à **10:01:00Z**, O3 à **10:02:00Z** (stock A = **7**) ; l'horloge à **10:10:00Z** : confirmation de O2 (200) ; l'horloge à **10:20:00Z** : confirmation de O3 (409 `RESERVATION_EXPIRED`, échéance 10:17:00Z, stock A = **8**) ; O1 n'est pas touchée
- When `GET /customers/{idK}/orders`, puis `GET /orders/{id}` de chacune ; et, séparément, la réponse 201 d'un `POST /orders` quelconque
- Then
  - liste : **200**, totaux **3/1**, `content` = **O3, O2, O1** (`createdAt` décroissant : 10:02, 10:01, 10:00) ;
    - O3 : `status` `PENDING` (refus sans écriture, C15b), `reservationExpiresAt` `2026-12-15T10:17:00Z`, `cancellationReason` **null** ;
    - O2 : `status` `CONFIRMED`, `reservationExpiresAt` **null**, `cancellationReason` **null** ;
    - O1 : `status` **`PENDING`** (échéance 10:15:00Z dépassée, mais non traitée : lue telle qu'enregistrée, C13), `reservationExpiresAt` `2026-12-15T10:15:00Z`, `cancellationReason` **null** ;
  - chaque élément de la liste a le **même texte JSON** que le `GET /orders/{id}` correspondant ;
  - la réponse 201 du `POST /orders` contient la clé `cancellationReason` à `null` et un `reservationExpiresAt` non nul ; les clés `reservationExpiresAt` et `cancellationReason` sont **toujours présentes** (jamais omises) (Q13) ;
  - chaque `amount.total` = 10.00 ; stock final A = **7** ; bornes de requêtes SQL inchangées : `GET /orders/{id}` ≤ 2, liste ≤ 4, identiques quel que soit le nombre de lignes (C13, C14).
- Calcul : ST 10,00 ; AC 10,00 (non > 100 → RV 0,00) ; 0,100 kg → port 0,00 ; total **10,00** ; stock 10 − 3 = 7 (O3 n'est pas libérée par la confirmation : job CTT-17). Expiration de O3 : 10:20:00 − 10:02:00 = 18 min ≥ 15 min ; O2 : 10:10:00 − 10:01:00 = 9 min < 15 min.

> **Remplacé par CTT-18 (2026-12-16, décision C19)** : la confirmation verrouille la commande dès sa lecture ; la seconde confirmation attend puis reçoit 409 `INVALID_ORDER_STATUS`, de façon déterministe (CTT-18 CA1). La tolérance ci-dessous et Q15 ne s'appliquent plus.

**CA13 — Deux confirmations simultanées de la même commande : une 200, l'autre 409, stock cohérent**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande `[ { idA, 2 } ]` (stock A = **8**) ; l'horloge à **10:05:00Z** ; deux threads lancent `POST /orders/{id}/confirm` simultanément (départ synchronisé par un verrou de départ, test répété sur plusieurs commandes pour couvrir l'entrelacement)
- When les deux requêtes se terminent
- Then **exactement une** réponse **200** (`CONFIRMED`) ; l'autre **409** de code `CONCURRENT_MODIFICATION` (conflit `@Version`) ou, si elle démarre après la validation de la première, `INVALID_ORDER_STATUS` (statut actuel `CONFIRMED`) (Q15) ; jamais de 500, jamais deux 200 ; la commande finale est `CONFIRMED`, `reservationExpiresAt` null ; stock A = **8** (inchangé).
- Le cas strict `CONCURRENT_MODIFICATION` (K7) est exigé de façon déterministe par un test à deux transactions entrelacées (les deux ont lu la commande `PENDING` avant la première validation).

**CA14 — Deux confirmations simultanées d'une commande expirée : deux refus, rien n'est écrit**
- Given l'horloge à **10:00:00Z** ; un client K ; un produit A (prix 10,00 ; stock 10) ; une commande `[ { idA, 3 } ]` (stock A = **7**) ; l'horloge à **10:20:00Z** ; deux threads confirment simultanément
- When les deux requêtes se terminent
- Then les deux réponses sont **409** `RESERVATION_EXPIRED` ; jamais de 500 ; commande toujours `PENDING` ; stock A = **7**.

**CA15 — Supprimé (révision 2)** : la confirmation n'écrit plus de stock, il n'y a plus de verrou produit ni de risque d'interblocage à la confirmation. Le cas est reporté au job (CTT-17), qui traite une commande par transaction (C15).

## 5. Cas limites

| Limite | Valeur | Résultat | CA |
|---|---|---|---|
| Délai de confirmation | 5 min | 200, CONFIRMED | CA1 |
| Délai de confirmation | **14 min 59,999999 s** | 200 | CA2 |
| Délai de confirmation | **15 min 0 s pile** | 409 `RESERVATION_EXPIRED`, annulée, stock rendu | CA3 (a) |
| Délai de confirmation | 15 min + 1 µs ; 20 min ; 45 min | 409 `RESERVATION_EXPIRED` | CA3 (b), CA4, CA5 |
| Stock exact | produit à 0 après création (B : 2 − 2) | rendu à 2 exactement ; jamais négatif ni 4 | CA4, CA5 |
| Stock à la confirmation | inchangé (ex. A 8, 9) | ni rendu, ni consommé | CA1, CA2, CA7 |
| Relance | 2e et 3e confirmation d'une commande expirée | 409 identique, stock identique | CA5, CA6 |
| Statut | `CONFIRMED` (avant et après 15 min) | 409 `INVALID_ORDER_STATUS` | CA7 |
| Statut | `CANCELLED` / `CUSTOMER_REQUEST` | 409 `INVALID_ORDER_STATUS` | CA8 |
| Identifiant | 1 ou existant ; 9223372036854775807 inexistant | 200 ; 404 `ORDER_NOT_FOUND` | CA1, CA9 |
| Identifiant | 0 ; -1 ; `abc` ; `1.5` ; `1e3` ; 9223372036854775808 | 400, champ `id` | CA9 |
| Méthode | GET / DELETE sur `/confirm` | 405 ; aucune écriture | CA10 |
| Lecture d'une réservation échue non traitée | `PENDING` | pas d'annulation par lecture | CA10, CA12 |
| Concurrence | 2 confirmations | 1 × 200 + 1 × 409 ; stock inchangé | CA13 |
| Concurrence sur commande expirée | 2 confirmations | stock rendu une seule fois | CA14 |
| Concurrence sur produits partagés | 2 commandes, lignes en ordre inverse | pas d'interblocage | CA15 |

Non applicables à cette story (aucun calcul de montant, aucune annulation par le client, aucune réservation à la confirmation) : seuils 100,00 / 100,01 et 150,00 / 150,01, poids 1,000 / 1,001 kg (les montants sont conservés tels qu'enregistrés ; CA1 et CA4 vérifient seulement qu'ils ne changent pas), délais 23 h 59 / 24 h (fenêtre d'annulation A10, CTT-11). Le comparatif du délai à la nanoseconde est en Q10.

## 6. Hors périmètre

- Annulation par le client (`POST /orders/{id}/cancel`, 24 h, `CUSTOMER_REQUEST`) : CTT-11. Le critère CA8 sera rejoué de bout en bout dans cette story.
- Job planifié d'expiration (60 s, `FOR UPDATE SKIP LOCKED`) : CTT-17. Ici seul le contrôle à la confirmation est livré ; la concurrence confirmation / job est à couvrir dans CTT-17.
- Création, consultation unitaire et liste : acquis (CTT-9, CTT-15, CTT-16) ; seule leur extension de contrat (K5) est testée ici.
- Date de confirmation (`confirmedAt`) : exclue par K5. Aucune migration.
- Sécurité et authentification (v2.0.0) : aucun contrôle de propriétaire en v1.
- Calcul du montant (CTT-8) : repris comme acquis.
- Livrable de fin de story (CLAUDE.md) : enrichir `docs/postman/order-management.postman_collection.json` (confirmation nominale, 409 `RESERVATION_EXPIRED`, 409 `INVALID_ORDER_STATUS`, 400, 404, 405), puis la rejouer contre l'application locale.

## 7. Questions ouvertes (validées par le lead le 2026-12-15 : recommandations Q10 à Q15 retenues, décision C15)

- **Q10 — Précision du comparatif à 15 min.** `createdAt` est tronqué à la microseconde au stockage (C10), alors que l'horloge a des nanosecondes. Avec une création à `10:00:00.123456789Z` (stocké `.123456`), une confirmation à `10:15:00.123456500Z` est refusée si l'on compare à la valeur stockée, acceptée si l'on compare à la valeur nanoseconde d'origine. Recommandation : comparer à la valeur **stockée / exposée** (`createdAt` ou `reservationExpiresAt` tels que lus en base), cohérente avec ce que l'appelant voit ; CA2 et CA3 utilisent des instants alignés à la microseconde et ne dépendent pas de ce choix.
- **Q11 — `reservationExpiresAt` d'une commande annulée.** K5 ne la met à `null` que pour une commande confirmée ; rien n'est dit pour `CANCELLED`. Recommandation : **conserver** la valeur enregistrée (échéance historique, cohérent avec C3), à confirmer aussi pour CTT-11 et CTT-17. CA4 ne l'asserte pas.
- **Q12 — Noms des propriétés d'erreur.** Recommandation : `orderId` pour `RESERVATION_EXPIRED` (comme `ORDER_NOT_FOUND`) ; `orderId` et `currentStatus` pour `INVALID_ORDER_STATUS` (K4 impose « statut actuel en propriété » sans nom ; `status` est à éviter car il désigne déjà le statut HTTP du `ProblemDetail`). Les CA les citent sans les figer.
- **Q13 — Sérialisation des champs nuls.** Recommandation : `reservationExpiresAt` et `cancellationReason` toujours présents avec la valeur `null` (jamais omis), placés à la suite des champs existants du contrat. Nécessaire pour que POST, GET et liste aient un texte identique.
- **Q14 — Corps ou en-têtes sur `POST /confirm`.** K1 dit « sans corps ». Recommandation : un éventuel corps ou `Content-Type` est **ignoré** (aucun 400 ni 415) ; cas documenté, non testé (même traitement que Q8 de CTT-16).
- *(Q15 remplacée par CTT-18, décision C19 : plus de tolérance d'entrelacement.)*
- **Q15 — Déterminisme du test de concurrence HTTP.** Selon l'entrelacement, la requête perdante reçoit `CONCURRENT_MODIFICATION` (lecture avant la validation de l'autre) ou `INVALID_ORDER_STATUS` / `RESERVATION_EXPIRED` (lecture après). Recommandation : CA13 à CA15 acceptent les codes listés au niveau HTTP, et un test à deux transactions entrelacées prouve le cas strict `CONCURRENT_MODIFICATION` de K7. À confirmer par Dan.

## Rapport au lead

- Fichier produit : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/stories/CTT-10-confirmation-commande.md`.
- 15 critères d'acceptation (CA1 à CA15) : nominal, 14 min 59,999999 s / 15 min pile / +1 µs, expiration avec 2 produits et stock exact, relance, job (donnée de test), CONFIRMED, annulée par le client, erreurs d'URL, 405 / 404, format `ProblemDetail`, contrat C10 étendu (POST, GET, liste), 3 cas de concurrence.
- CA8 (annulée par le client) ne peut pas être produit par l'API avant CTT-11 : couvert par données de test, à rejouer de bout en bout dans CTT-11. CA6 (expirée par le job) suit le même principe, le job étant CTT-17.
- 6 questions ouvertes avec recommandation : Q10 (précision de la microseconde), Q11 (`reservationExpiresAt` après annulation), Q12 (noms des propriétés d'erreur), Q13 (null explicite), Q14 (corps ignoré), Q15 (déterminisme du test de concurrence).
- Seuils 100 / 150, poids et délai 23 h 59 / 24 h déclarés non applicables, avec motif. Aucune règle inventée, aucun code écrit.


## Révision 2 (2026-12-16) — version simple validée par le lead

- Une confirmation après expiration **refuse sans rien écrire** : 409 `RESERVATION_EXPIRED`, la commande reste `PENDING`, le stock reste réservé ; l'annulation et la libération du stock sont faites par le job (CTT-17). CA3 à CA5 et CA14 révisés, CA15 supprimé.
- Les refus sont des exceptions métier traduites en un seul endroit (`ApiExceptionHandler`) ; le contrôleur ne gère aucune erreur.
- Concurrence : `@Version` conservé ; le perdant reçoit 409 `CONCURRENT_MODIFICATION` (CA13).
- Messages (`detail`, en anglais) distincts et compréhensibles pour chaque refus :
  - `RESERVATION_EXPIRED` : « Order {id} can no longer be confirmed: its stock reservation expired at {reservationExpiresAt}. »
  - `INVALID_ORDER_STATUS` : « Order {id} is {status}: only a PENDING order can be confirmed. »
  - `CONCURRENT_MODIFICATION` : « The order was modified by another request at the same time: reload it and try again. » (gestionnaire global, sans identifiant)
  - `ORDER_NOT_FOUND` : message existant (CTT-15).
