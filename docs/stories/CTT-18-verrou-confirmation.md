# CTT-18 — Verrouillage pessimiste de la confirmation (POST /orders/{id}/confirm)

> **Validée par le lead le 2026-12-16.**

Statut : à valider par Dan. Branche : `feature/CTT-18-verrou-confirmation`.
Sources : `docs/decisions.md` (A5, A6, A9, A13, C15, C15b, C16b, C17, **C18** et **C19** qui fixent le cadrage validé par le lead), `docs/stories/CTT-10-confirmation-commande.md` (CA13, Q15), `docs/stories/CTT-17-expiration-reservations.md` (CA8), `docs/stories/CTT-11-annulation-commande.md` (format), `CLAUDE.md`.

## 1. User story

En tant que **client de l'API Carbookr** (appelant de `POST /orders/{id}/confirm`),
je veux que **deux opérations simultanées sur la même commande ne se disputent plus : la seconde attende la première et reçoive le refus métier exact**,
afin d'**obtenir une réponse prévisible (`INVALID_ORDER_STATUS`, `RESERVATION_EXPIRED`) au lieu d'un conflit technique `CONCURRENT_MODIFICATION`, et que le stock ne soit jamais rendu deux fois**.

Périmètre : la lecture de la commande par la confirmation devient verrouillante (`PESSIMISTIC_WRITE`). Aucun changement de contrat, de message ni de migration.

## 2. Règles applicables

| Réf. | Règle appliquée dans cette story |
|---|---|
| A13, C18 | Règle du projet : **celui qui lit la commande en premier la verrouille jusqu'à la fin de sa transaction** ; le second attend, relit l'état modifié et reçoit le refus métier exact. `@Version` reste un filet de sécurité (non retesté ici). |
| C19-V1 | Lecture de la commande seule avec `PESSIMISTIC_WRITE` (SQL PostgreSQL : `FOR NO KEY UPDATE`), puis ses lignes : **3 requêtes** pour une confirmation réussie (au lieu de 2). |
| C19-V2 | Pas de délai maximal d'attente du verrou (transactions de quelques millisecondes) ; limite notée au README. |
| C19-V3 | Deux confirmations : 200 puis 409 `INVALID_ORDER_STATUS`, de façon déterministe. Job premier : la confirmation attend, puis 409 `RESERVATION_EXPIRED`. |
| C19-V4 | CA13 de CTT-10 et CA8 de CTT-17 sont alignés, sans tolérance d'entrelacement : les CA1 à CA4 ci-dessous les remplacent. |
| C19-V5 | Inchangés : annulation (CTT-19, hors périmètre), contrat, messages, `@Version` et son gestionnaire, Postman. Aucune migration. |
| A9, C15 (K2), C15b | Réservation expirée si `now ≥ createdAt + 15 min` ; la confirmation d'une commande expirée refuse sans rien écrire ; seul le job annule et libère. |
| C16b, C17-J3, C17-J6 | Échéance `null` hors `PENDING` ; le job relit `SKIP LOCKED` et saute une commande verrouillée ; stock jamais rendu deux fois. |
| A5 | La confirmation ne touche jamais au stock. |
| CLAUDE.md | Horloge via le bean `Clock`, une transaction par opération, aucune migration. |

## 3. Conventions des critères

- **Horloge** : `MutableClock` à `2026-12-15T10:00:00Z` à la création, déplacée ensuite par le test. Scheduler désactivé : le job est appelé directement (« passage »).
- **Données (C9)** : chaque critère insère ses clients et produits ; commandes créées par `POST /orders` ; stock lu directement en base. Produit standard A : prix 10,00 ; poids 0,100 kg ; stock 10 ; client STANDARD ; commande FRANCE `[ { idA, 2 } ]` → ST 2 × 10,00 = 20,00 ; AC 20,00 (non > 100, RV 0,00) ; poids 0,200 kg → port 0,00 ; total **20,00** ; stock 10 − 2 = **8**.
- **Ordre forcé** : les entrelacements sont imposés par le test (transactions ou points d'arrêt de test qui suspendent une opération après son verrouillage), jamais par des temporisations aléatoires. « Bloquée » = la requête n'est pas terminée après une attente d'observation du test (ce n'est pas un délai de l'application, V2).
- **Messages exacts** : `INVALID_ORDER_STATUS` : `Order {id} is {status}: only a PENDING order can be confirmed.` ; `RESERVATION_EXPIRED` : `Order {id} can no longer be confirmed: its stock reservation expired at {createdAt+15min}.` Propriétés `orderId` (+ `currentStatus`).
- **Aucune** réponse de ces critères ne porte `CONCURRENT_MODIFICATION`, aucune n'est une 500.

## 4. Critères d'acceptation

**CA1 — Deux confirmations simultanées : 200 puis 409 `INVALID_ORDER_STATUS`, jamais `CONCURRENT_MODIFICATION`**
- Given l'horloge à **10:05:00Z** (commande créée à 10:00:00Z, échéance `10:15:00Z`, stock A = **8**, `version` = v) ; la confirmation C1 a verrouillé la commande, l'a passée à `CONFIRMED` et est suspendue avant sa validation ; la confirmation C2 est lancée ensuite
- When C2 est observée **bloquée**, puis C1 est validée
- Then C1 : **200**, `CONFIRMED`, `reservationExpiresAt` = `null` ; C2, débloquée : **409** `INVALID_ORDER_STATUS`, `orderId` = `{idO}`, `currentStatus` = `CONFIRMED`, `detail` = `Order {idO} is CONFIRMED: only a PENDING order can be confirmed.` ; commande finale `CONFIRMED`, `version` = **v + 1** (une seule écriture) ; stock A = **8** (inchangé, A5).
- Calcul : stock 10 − 2 = 8, aucune confirmation n'y touche ; total 20,00 inchangé.

**CA2 — Une transaction tient le verrou : la confirmation attend puis voit l'état modifié**
- Given l'horloge à **10:05:00Z** ; commande `PENDING` (stock A = **8**, `version` = v) ; une transaction H du test verrouille la commande (`FOR NO KEY UPDATE`) et ne la valide pas encore
- When `POST /orders/{id}/confirm` est lancée et observée **bloquée** ; puis H passe la commande à `CANCELLED` / `CUSTOMER_REQUEST` (échéance `null`), rend le stock (+ 2) et est validée
- Then la confirmation, débloquée, relit l'état modifié : **409** `INVALID_ORDER_STATUS`, `currentStatus` = `CANCELLED`, `detail` = `Order {idO} is CANCELLED: only a PENDING order can be confirmed.` (et non `CONCURRENT_MODIFICATION`, ni 200 sur un état périmé) ; rien écrit par la confirmation : `CANCELLED` / `CUSTOMER_REQUEST`, `version` = **v + 1** (celle de H) ; stock A = **10**.
- Calcul : stock 10 − 2 = 8 à la création ; H rend 8 + 2 = **10** ; la confirmation refusée n'ajoute rien.

**CA3 — Job premier : la confirmation attend, puis 409 `RESERVATION_EXPIRED`, stock rendu une seule fois**
- Given l'horloge à **10:15:00Z** (15 min pile : expirée, K2) ; commande `PENDING` créée à 10:00:00Z (échéance 10:15:00Z, stock A = **8**, `version` = v) ; un passage du job a verrouillé la commande, l'a passée à `CANCELLED` / `RESERVATION_EXPIRED`, a rendu le stock, et est suspendu avant sa validation
- When `POST /orders/{id}/confirm` est lancée et observée **bloquée** ; puis le passage est validé
- Then la confirmation : **409** `RESERVATION_EXPIRED`, `orderId` = `{idO}`, `detail` = `Order {idO} can no longer be confirmed: its stock reservation expired at 2026-12-15T10:15:00Z.` (et non `CONCURRENT_MODIFICATION`) ; commande finale `CANCELLED` / `RESERVATION_EXPIRED`, échéance `null`, `version` = **v + 1** ; stock A = **10** (8 + 2 **une seule fois**, jamais 12).
- Calcul : 10:00:00 + 15 min = 10:15:00 ; stock 10 − 2 = 8, puis 8 + 2 = 10 par le job seul.

**CA4 — Confirmation première : le job saute la commande, puis la retrouve CONFIRMED**
- Given l'horloge à **10:14:59.999999Z** (14 min 59,999999 s : non expirée) ; commande `PENDING` (échéance 10:15:00Z, stock A = **8**, `version` = v) ; la confirmation a verrouillé la commande, l'a passée à `CONFIRMED` (échéance `null`) et est suspendue avant sa validation
- When l'horloge passe à **10:15:00Z** et un passage du job est exécuté (la commande, encore `PENDING` et d'échéance ≤ now en base validée, est candidate) ; puis la confirmation est validée ; puis un second passage à **10:16:00Z**
- Then 1er passage : commande **sautée** sans attente, sans erreur journalisée, sans log `info` (rien traité) ; confirmation : **200**, `CONFIRMED`, `reservationExpiresAt` = `null` ; 2e passage : commande retrouvée `CONFIRMED`, non ciblée, **non touchée** ; `version` = **v + 1** ; stock A = **8** (jamais 10).
- Calcul : écart de la confirmation 14 min 59,999999 s < 15 min (acceptée) ; stock 10 − 2 = 8, ni job ni confirmation n'y touchent.

**CA5 — Sans concurrence, comportement inchangé (régression CTT-10)**
- Given l'horloge à 10:00:00Z ; trois commandes indépendantes (client et produit A chacune, stock A = **8**) (a), (b), (c) ; id `{idX}` inexistant
- When (a) confirmée à **10:14:59.999999Z**, puis de nouveau à 10:20:00Z ; (b) confirmée à **10:15:00.000000Z** ; (c) `POST /orders/{idX}/confirm` (9223372036854775807)
- Then (a) 1re : **200** `CONFIRMED`, `reservationExpiresAt` `null`, `amount.total` 20.00 ; 2e : **409** `INVALID_ORDER_STATUS`, `currentStatus` `CONFIRMED` ; (b) **409** `RESERVATION_EXPIRED` (`detail` avec `2026-12-15T10:15:00Z`), commande **inchangée** (`PENDING`, échéance 10:15:00Z, même `version`) ; (c) **404** `ORDER_NOT_FOUND`, `orderId` = `{idX}` ; stock A = **8** dans les trois cas.
- Calcul : écart (a) 14 min 59,999999 s < 15 min ; écart (b) 15 min 0 s, non < 15 min ; total 20,00 (cf. conventions).

**CA6 — Coût SQL d'une confirmation réussie : 3 requêtes, verrou visible**
- Given l'horloge à 10:00:00Z ; un client K PREMIUM ; A (prix 40,00 ; poids 0,500 kg ; stock 10) ; B (prix 25,00 ; poids 0,300 kg ; stock 5) ; commande FRANCE `[ { idB, 1 }, { idA, 2 } ]` (stock A **8**, B **4**) ; horloge à 10:05:00Z ; compteur de requêtes SQL du test
- When `POST /orders/{id}/confirm` (hors création)
- Then **200** ; exactement **3 requêtes** : (1) lecture de la commande seule, **sans jointure**, dont le SQL contient `for no key update` ; (2) lecture de ses lignes ; (3) `UPDATE` de la commande (statut, échéance, version) ; aucune requête sur le stock ni le client ; nombre identique avec 1 ou 2 lignes ; stock A = **8**, B = **4** ; `amount.total` = 101.75.
- Calcul : 2 × 40,00 = 80,00 ; 1 × 25,00 = 25,00 ; ST 105,00 ; poids 1,300 kg ; RC 5 % = 5,25 ; AC 99,75 (non > 100) ; port 2 × ⌈1,300 − 1⌉ = 2,00 (ST ≤ 150) ; total 99,75 + 2,00 = **101,75**.

## 5. Cas limites

| Limite | Valeur | Résultat | CA |
|---|---|---|---|
| Délai de confirmation | **14 min 59,999999 s** | 200, même face au job | CA4, CA5 (a) |
| Délai de confirmation | **15 min 0 s pile** | 409 `RESERVATION_EXPIRED`, rien écrit | CA3, CA5 (b) |
| Stock exact | A 8 (confirmation) ; 8 → 10 (rendu une fois) | jamais 12, jamais 10 après confirmation | CA1 à CA4 |
| Version | v + 1 | une seule écriture gagnante | CA1 à CA4 |
| Requêtes SQL | 3 pour 1 ou 2 lignes | lecture verrouillée, lignes, UPDATE | CA6 |
| Identifiant | 9223372036854775807 inexistant | 404 `ORDER_NOT_FOUND` | CA5 (c) |

Non applicables (aucun calcul de montant, les montants enregistrés ne sont que vérifiés) : seuils 100,00 / 100,01 et 150,00 / 150,01, poids 1,000 / 1,001 kg, délai 23 h 59 / 24 h (annulation, CTT-19).

## 6. Hors périmètre

- Verrouillage de l'annulation et sa concurrence avec la confirmation ou le job : CTT-19 (l'annulation reste optimiste d'ici là, `@Version`).
- Délai maximal d'attente du verrou (V2) : limite signalée au README.
- Retest du gestionnaire `CONCURRENT_MODIFICATION` et de `@Version` (conservés, V5) ; changement de contrat, de messages, Postman, migration : aucun.
- Autres cas de CTT-10 (URL invalide, 405, format des erreurs) : acquis, non rejoués hormis CA5.

## 7. Questions ouvertes

Aucune. Note : le coût SQL d'un **refus** (CA1 à CA3, CA5) n'est pas fixé par C19 et n'est donc pas assertionné.

## Rapport au lead

- Fichier produit : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/stories/CTT-18-verrou-confirmation.md`.
- 6 critères (CA1 à CA6) : 2 confirmations (200 puis 409 `INVALID_ORDER_STATUS`), verrou tenu puis état modifié vu, job premier (409 `RESERVATION_EXPIRED`), confirmation première (job saute), régression CTT-10, 3 requêtes SQL avec `for no key update`.
- Ordre forcé par transactions entrelacées, stocks et `version` calculés ; CA1 à CA4 remplacent CA13 (CTT-10) et CA8 (CTT-17).
- Seuils 100 / 150, poids et 24 h déclarés non applicables ; annulation hors périmètre (CTT-19).
- Questions ouvertes : aucune (coût SQL d'un refus non fixé par C19, non assertionné).
- Aucune règle inventée, aucun code écrit.
