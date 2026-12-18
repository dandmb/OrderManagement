# CTT-19 — Verrouillage pessimiste de l'annulation (POST /orders/{id}/cancel)

> **Validée par le lead le 2026-12-16.**

Statut : à valider par Dan. Branche : `feature/CTT-19-verrou-annulation`.
Sources : `docs/decisions.md` (A5, A6, A10, A13, C15, C15b, C16, C16b, C17, C18, C19, **C20** qui fixe le cadrage validé par le lead), `docs/stories/CTT-11-annulation-commande.md` (CA8, CA9), `docs/stories/CTT-17-expiration-reservations.md` (CA9), `docs/stories/CTT-18-verrou-confirmation.md` (modèle), `CLAUDE.md`.

## 1. User story

En tant que **client de l'API Carbookr** (appelant de `POST /orders/{id}/cancel`),
je veux que **deux opérations simultanées sur la même commande ne se disputent plus : la seconde attende la première et reçoive le résultat métier exact**,
afin d'**obtenir une réponse prévisible (200 ou `INVALID_ORDER_STATUS`) au lieu d'un conflit technique `CONCURRENT_MODIFICATION`, et que le stock ne soit jamais rendu deux fois**.

Périmètre : la lecture de la commande par l'annulation devient verrouillante (`PESSIMISTIC_WRITE`), et l'envoi anticipé de l'UPDATE (`flush`) disparaît. Aucun changement de contrat, de message, ni de migration.

## 2. Règles applicables

| Réf. | Règle appliquée dans cette story |
|---|---|
| A13, C18 | **Celui qui lit la commande en premier la verrouille jusqu'à la fin de sa transaction** ; le second attend, relit l'état modifié, reçoit le résultat exact. `@Version` reste un filet de sécurité. |
| C20-W1 | `cancelOrder` lit la commande avec `findForUpdateById` (`FOR NO KEY UPDATE` sous PostgreSQL) ; `flush()` retiré ; **3 + n requêtes** (lecture verrouillée, lignes, n stocks, UPDATE de la commande). |
| C20-W2 | Deux annulations : 200 puis 409 `INVALID_ORDER_STATUS`, stock rendu une fois. Confirmation première : l'annulation attend puis annule (200). Annulation première : confirmation 409 `INVALID_ORDER_STATUS`. Job premier : annulation 409 `INVALID_ORDER_STATUS`. Annulation première : le job saute la commande. |
| C20-W3 | Les tests CA8 et CA9 de CTT-11 et CA9 de CTT-17 sont rendus déterministes : les CA1 à CA4 ci-dessous les remplacent. Comptage SQL 2 + n devient 3 + n (CA5). |
| C20-W4 | Aucun chemin ne produit plus de conflit de version ; un test minimal prouve que `@Version` refuse une écriture périmée (CA6) ; gestionnaire du 409 et son test conservés. |
| C20-W5 | Inchangés : contrat, messages, fenêtre de 24 h, échéance effacée. Commentaire d'`ApiExceptionHandler` mis à jour. Aucune migration, aucun changement Postman. |
| A5, A6, C16-L3 | L'annulation (PENDING ou CONFIRMED) rend le stock ; `CUSTOMER_REQUEST` pour le client, `RESERVATION_EXPIRED` réservé au job. Statut vérifié avant la fenêtre. |
| A10, C16-L4 | Fenêtre `now < createdAt + 24 h` ; une PENDING à réservation échue non traitée est annulable (`CUSTOMER_REQUEST`). |
| C16b | `reservationExpiresAt` = `null` à la confirmation et à toute annulation. |
| C17-J3, C17-J6 | Le job relit `SKIP LOCKED` et saute une commande verrouillée ; stock jamais rendu deux fois. |
| C15 (K4), C15b | Confirmation d'une commande annulée par le client : 409 `INVALID_ORDER_STATUS`. |
| CLAUDE.md | Horloge via le bean `Clock`, une transaction par opération, aucune migration. |

## 3. Conventions des critères

- **Horloge** : `MutableClock` à `2026-12-15T10:00:00Z` à la création, déplacée ensuite par le test. Scheduler désactivé : le job est appelé directement (« passage »).
- **Données (C9)** : chaque critère insère ses clients et produits ; commandes créées par `POST /orders` ; stock lu en base. Produit standard A : prix 10,00 ; poids 0,100 kg ; stock 10 ; client STANDARD ; commande FRANCE `[ { idA, 2 } ]` → ST 2 × 10,00 = 20,00 ; AC 20,00 (non > 100, RV 0,00) ; poids 0,200 kg → port 0,00 ; total **20,00** ; stock 10 − 2 = **8**. `version` initiale = v.
- **Ordre forcé** : les entrelacements sont imposés par le test (transactions ou points d'arrêt qui suspendent une opération après son verrouillage), jamais par des temporisations aléatoires. « Bloquée » = requête non terminée après une attente d'observation du test (pas un délai de l'application, C19-V2).
- **Messages exacts** : `INVALID_ORDER_STATUS` (annulation) : `Order {id} is {status}: only a PENDING or CONFIRMED order can be cancelled.` ; (confirmation) : `Order {id} is {status}: only a PENDING order can be confirmed.` Propriétés `orderId` et `currentStatus`.
- **Aucune** réponse de ces critères ne porte `CONCURRENT_MODIFICATION`, aucune n'est une 500.

## 4. Critères d'acceptation

**CA1 — Deux annulations simultanées : 200 puis 409 `INVALID_ORDER_STATUS`, stock rendu une seule fois**
- Given l'horloge à **10:05:00Z** ; commande `PENDING` (stock A = **8**, `version` = v) ; l'annulation N1 a verrouillé la commande, l'a passée à `CANCELLED` / `CUSTOMER_REQUEST`, a rendu le stock et est suspendue avant sa validation ; l'annulation N2 est lancée ensuite
- When N2 est observée **bloquée**, puis N1 est validée
- Then N1 : **200**, `CANCELLED`, `CUSTOMER_REQUEST`, `reservationExpiresAt` = `null` ; N2, débloquée : **409** `INVALID_ORDER_STATUS`, `orderId` = `{idO}`, `currentStatus` = `CANCELLED`, `detail` = `Order {idO} is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.` ; commande finale `CANCELLED` / `CUSTOMER_REQUEST`, `version` = **v + 1** (une seule écriture) ; stock A = **10**.
- Calcul : stock 10 − 2 = 8 à la création ; N1 rend 8 + 2 = **10** ; N2 refusée n'ajoute rien (jamais 12).

**CA2 — Confirmation première : l'annulation attend, puis annule (200, stock rendu)**
- Given l'horloge à **10:05:00Z** ; commande `PENDING` (stock A = **8**, `version` = v) ; la confirmation a verrouillé la commande, l'a passée à `CONFIRMED` (échéance `null`) et est suspendue avant sa validation ; l'annulation est lancée ensuite
- When l'annulation est observée **bloquée**, puis la confirmation est validée
- Then confirmation : **200**, `CONFIRMED`, `reservationExpiresAt` = `null` ; annulation, débloquée, relit `CONFIRMED` : **200** (une commande confirmée reste annulable 24 h, fin de fenêtre 2026-12-16T10:00:00Z non atteinte), `CANCELLED` / `CUSTOMER_REQUEST`, `reservationExpiresAt` = `null`, `amount.total` = 20.00 ; `version` = **v + 2** (confirmation puis annulation) ; stock A = **10**.
- Calcul : stock 10 − 2 = 8 ; la confirmation n'y touche pas (A5) ; l'annulation rend 8 + 2 = **10**.

**CA3 — Annulation première : la confirmation reçoit 409 `INVALID_ORDER_STATUS` (message de confirmation)**
- Given l'horloge à **10:20:00Z** (réservation échue, fenêtre de 24 h ouverte) ; commande `PENDING` (stock A = **8**, `version` = v) ; l'annulation a verrouillé la commande, l'a passée à `CANCELLED` / `CUSTOMER_REQUEST`, a rendu le stock et est suspendue avant sa validation ; la confirmation est lancée ensuite
- When la confirmation est observée **bloquée**, puis l'annulation est validée
- Then annulation : **200** ; confirmation, débloquée : **409** `INVALID_ORDER_STATUS` (et non `RESERVATION_EXPIRED` : K4), `orderId` = `{idO}`, `currentStatus` = `CANCELLED`, `detail` = `Order {idO} is CANCELLED: only a PENDING order can be confirmed.` ; commande finale `CANCELLED` / `CUSTOMER_REQUEST`, échéance `null`, `version` = **v + 1** ; stock A = **10**.
- Calcul : écart 10:20:00 − 10:00:00 = 20 min ≥ 15 min mais < 24 h ; stock 8 + 2 = **10**, une seule fois.

**CA4 — Job contre annulation : un seul gagnant, stock rendu une seule fois**
- Given l'horloge à **10:20:00Z** ; deux commandes `PENDING` indépendantes (a) et (b), chacune avec son client et son produit A (stock **8**, `version` = v, échéance 10:15:00Z dépassée)
- When
  - (a) **job premier** : un passage a verrouillé (a), l'a passée à `CANCELLED` / `RESERVATION_EXPIRED`, a rendu le stock et est suspendu avant sa validation ; `POST /orders/{idA}/cancel` est lancée, observée **bloquée** ; puis le passage est validé ;
  - (b) **annulation première** : l'annulation a verrouillé (b), l'a passée à `CANCELLED` / `CUSTOMER_REQUEST`, a rendu le stock et est suspendue avant sa validation ; un passage est exécuté (la commande, encore `PENDING` et échue en base validée, est candidate) ; puis l'annulation est validée ; puis un second passage à **10:21:00Z**.
- Then
  - (a) annulation : **409** `INVALID_ORDER_STATUS`, `currentStatus` = `CANCELLED`, `detail` = `Order {idA} is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.` ; commande finale `CANCELLED` / `RESERVATION_EXPIRED`, échéance `null`, `version` = **v + 1** ; stock A = **10** ;
  - (b) 1er passage : commande **sautée** sans attente, sans erreur journalisée, sans log `info` ; annulation : **200** ; commande finale `CANCELLED` / `CUSTOMER_REQUEST`, `version` = **v + 1** ; 2e passage : commande **non touchée** ; stock A = **10** ;
  - jamais `CONCURRENT_MODIFICATION`, jamais de 500, jamais stock 12.
- Calcul : stock 10 − 2 = 8 ; (a) rendu par le job seul : 8 + 2 = 10 ; (b) rendu par l'annulation seule : 8 + 2 = 10.

**CA5 — Coût SQL d'une annulation réussie : 3 + n requêtes, verrou visible, UPDATE en dernier (régression CTT-11 CA1)**
- Given l'horloge à 10:00:00Z ; un client K PREMIUM ; A (prix 40,00 ; poids 0,500 kg ; stock 10) ; B (prix 25,00 ; poids 0,300 kg ; stock 5), `idA < idB` ; commande FRANCE `[ { idB, 1 }, { idA, 2 } ]` (stock A **8**, B **4**) ; horloge à 10:05:00Z ; compteur de requêtes SQL du test
- When `POST /orders/{id}/cancel` (hors création)
- Then **200**, `CANCELLED` / `CUSTOMER_REQUEST`, `reservationExpiresAt` = `null`, `amount.total` = 101.75 (contrat CTT-11 CA1 inchangé) ; exactement **5 requêtes** (3 + 2 produits), dans cet ordre : (1) lecture de la commande seule, **sans jointure**, dont le SQL contient `for no key update` ; (2) lecture de ses lignes ; (3) mise à jour du stock A ; (4) mise à jour du stock B ; (5) `UPDATE` de la commande, **en dernier** (plus d'envoi anticipé) ; aucune requête sur le client ; stock A = **10**, B = **5**. Variante à un seul produit (`[ { idA, 2 } ]`) : **4 requêtes** (3 + 1).
- Calcul : 2 × 40,00 = 80,00 ; 1 × 25,00 = 25,00 ; ST 105,00 ; poids 1,300 kg ; RC 5 % = 5,25 ; AC 99,75 (non > 100) ; port 2 × ⌈1,300 − 1⌉ = 2,00 (ST ≤ 150) ; total **101,75**. Stock : A 8 + 2 = 10 ; B 4 + 1 = 5.

**CA6 — Filet `@Version` : une écriture périmée reste refusée (critère technique)**
- Given une commande `PENDING` (`version` = v) lue par une transaction T1 **sans verrou** ; une transaction T2 modifie la commande et est validée (`version` = v + 1)
- When T1 tente d'enregistrer sa modification fondée sur la version v
- Then l'écriture de T1 est **refusée** (échec de verrouillage optimiste, aucune écriture appliquée) ; la commande conserve l'état et la `version` = **v + 1** de T2. Le gestionnaire global 409 `CONCURRENT_MODIFICATION` et son test existant sont conservés, non retestés ici.
- Calcul : v → v + 1 par T2 ; T1 aurait produit v + 1 à partir de v, d'où le refus.

## 5. Cas limites

| Limite | Valeur | Résultat | CA |
|---|---|---|---|
| Stock exact | A 8 → 10 (rendu une fois) ; B 4 → 5 | jamais 12, jamais 6 | CA1 à CA5 |
| Version | v + 1 (une écriture gagnante) ; v + 2 (confirmation puis annulation) | jamais d'écriture double | CA1 à CA4 |
| Requêtes SQL | 3 + n : 4 (n = 1), 5 (n = 2) | lecture verrouillée, lignes, stocks, UPDATE en dernier | CA5 |
| Réservation échue, fenêtre ouverte | 20 min | annulation 200 si elle passe la première (`CUSTOMER_REQUEST`) | CA3, CA4 |

Non applicables : seuils 100,00 / 100,01 et 150,00 / 150,01, poids 1,000 / 1,001 kg (aucun calcul de montant, les montants enregistrés sont seulement vérifiés ; CA5 reprend le calcul de CTT-11 CA1). Délais 14 min 59 s / 15 min et 23 h 59 / 24 h : inchangés, déjà couverts par CTT-10, CTT-17 (CA2) et CTT-11 (CA3), qui doivent rester verts.

**Non-régression CTT-11** : CA1 à CA7 de CTT-11 (contrat, fenêtre de 24 h, statut avant fenêtre, erreurs d'URL, annuler puis confirmer) restent valides sans modification ; seuls CA8 et CA9 de CTT-11 (et CA9 de CTT-17) sont remplacés par les CA1 à CA4 ci-dessus.

## 6. Hors périmètre

- Tout le reste : confirmation (CTT-18) et job (CTT-17) déjà verrouillants ; création, consultation, liste.
- Délai maximal d'attente du verrou (C19-V2) : limite déjà signalée au README.
- Changement de contrat, de messages, de fenêtre de 24 h, collection Postman, migration : aucun.
- Retest du gestionnaire `CONCURRENT_MODIFICATION` (conservé, W4).

## 7. Questions ouvertes

Aucune. Note : le coût SQL d'un **refus** (CA1 à CA4) n'est pas fixé par C20 et n'est donc pas assertionné ; le résultat HTTP d'une écriture périmée n'est pas assertionné non plus (aucun chemin d'API ne la produit plus, W4).

## Rapport au lead

- Fichier : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/stories/CTT-19-verrou-annulation.md`, 6 critères (CA1 à CA6).
- CA1 deux annulations, CA2 confirmation première, CA3 annulation première, CA4 job/annulation (a et b fusionnés), CA5 SQL 3 + n (5 puis 4), CA6 `@Version`.
- Regroupement job/annulation dans CA4 pour respecter le plafond de 6 ; non-régression CTT-11 en section 5.
- Questions ouvertes : aucune (coût SQL d'un refus non assertionné). Aucune règle inventée, aucun code.
