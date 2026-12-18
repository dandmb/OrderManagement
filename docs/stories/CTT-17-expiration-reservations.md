# CTT-17 — F6 : expiration automatique des réservations (job planifié)

> **Validée par le lead le 2026-12-16** avec Q18 (`ERROR`) et Q19 (non traité en V1, signalé dans le README). Décision C18 : le job verrouille avec `FOR UPDATE SKIP LOCKED` ; la confirmation et l'annulation restent en verrouillage optimiste dans cette story (CA8 et CA9 décrivent ce comportement) et passeront en pessimiste dans des tickets ultérieurs.
>
> **Après revue (2026-12-16)** : le verrou réel est `FOR NO KEY UPDATE … SKIP LOCKED` (traduction PostgreSQL de `PESSIMISTIC_WRITE`, équivalente ici à `FOR UPDATE`). Ajout validé par le lead : une panne de base en plein passage interrompt le passage avec une seule ligne `ERROR` ; le passage suivant reprend les commandes encore expirées.

Statut : à valider par Dan. Branche : `feature/CTT-17-expiration-reservations`.
Sources : `docs/decisions.md` (A5, A6, A9, A13, C15, C15b, C16, C16b, **C17** qui fixe le cadrage validé par le lead), `docs/sujet-regles-visibles.md`, `docs/stories/CTT-10-confirmation-commande.md` et `CTT-11-annulation-commande.md` (conventions, messages et contrat repris), `CLAUDE.md`.

## 1. User story

En tant que **responsable du catalogue Carbookr** (propriétaire du stock),
je veux que **les commandes PENDING non confirmées au bout de 15 minutes soient annulées automatiquement et que leur stock soit rendu**,
afin que **le stock réservé ne reste pas bloqué indéfiniment par des commandes abandonnées**.

Périmètre : un job planifié (toutes les 60 s) qui annule les commandes expirées (`Order.expire(now)`) et rend leur stock (`catalog.StockService.release`, déjà existant). Le job n'expose **aucune API**. Aucune migration.

## 2. Règles applicables

| Réf. | Règle appliquée dans cette story |
|---|---|
| A9 | Job planifié (60 s) qui libère les réservations expirées ; le contrôle à la confirmation (refus, CTT-10) reste en place. |
| A6 | Réservation expirée : `CANCELLED` avec `cancellationReason = RESERVATION_EXPIRED`. Confirmer après expiration → 409. |
| A5 | L'annulation rend le stock ; la confirmation n'y touche pas. Seules les commandes `PENDING` ont du stock à rendre via l'expiration. |
| C15 (K2), C15b | Réservation expirée si `now ≥ createdAt + 15 min` (15 min pile = expirée). La confirmation d'une commande expirée refuse sans rien écrire : seul le job annule et libère. |
| C16b | `reservationExpiresAt` passe à `null` lors de l'expiration par le job. |
| C17-J1 | `@Scheduled(fixedDelay = 60 s)`, délai réglable, pas de chevauchement sur une instance. |
| C17-J2 | Cibles : `PENDING` et `reservationExpiresAt ≤ now`, **au plus 100 par passage, plus anciennes d'abord**. |
| C17-J3 | Identifiants lus sans verrou, puis **une transaction par commande** : relecture `FOR UPDATE SKIP LOCKED` avec revérification (PENDING et expirée), sinon sautée ; une erreur est journalisée sans arrêter les autres commandes. |
| C17-J4 | `Order.expire(now)` : `CANCELLED` / `RESERVATION_EXPIRED`, échéance `null` ; tout autre cas est une erreur de programmation. |
| C17-J5, C16-L7 | Verrous : commande d'abord, puis produits par `productId` croissant (via `StockService.release`) ; pas d'interblocage. |
| C17-J5b | Plusieurs instances / passages simultanés : chaque commande expirée est traitée une seule fois (`SKIP LOCKED`). |
| C17-J6, A13 | Job contre confirmation ou annulation : un seul gagnant. Job premier → l'appel d'API reçoit 409 `CONCURRENT_MODIFICATION` ; API première → commande sautée par le job. Stock jamais rendu deux fois. |
| C17-J7 | Job désactivé dans les tests ; la méthode est appelée directement avec l'horloge contrôlée. |
| C17-J8 | Log `info` seulement si au moins une commande a été traitée. Pas d'API, pas de Postman. |
| C10, C13 | Contrat de lecture (`GET /orders/{id}`) inchangé ; montants jamais recalculés. |
| CLAUDE.md | Horloge via le bean `Clock`, aucune migration, pas de dépendance non exigée. |

## 3. Conventions des critères

- **Horloge** : `MutableClock` fixée à `2026-12-15T10:00:00Z` à la création des commandes, déplacée ensuite vers le futur par le test. Les commandes sont créées par `POST /orders` ; `{idO}`, `{idA}`… sont les identifiants générés.
- **Données (C9)** : chaque critère insère ses propres clients et produits. Le stock est lu **directement en base**.
- **Un « passage »** est un appel direct de la méthode du job (jamais l'attente du scheduler, désactivé en test).
- **Échéance** : `reservationExpiresAt` = `createdAt` + 15 min pour une commande `PENDING`, `null` sinon (C16b).
- **« Non touchée »** : statut, `cancellationReason`, `reservationExpiresAt` et `version` identiques, stock inchangé, constatés par `GET /orders/{id}` puis en base.
- **Messages** (repris de CTT-10 et CTT-11) :
  - `RESERVATION_EXPIRED` : `Order {id} can no longer be confirmed: its stock reservation expired at {createdAt+15min}.`
  - `INVALID_ORDER_STATUS` (annulation) : `Order {id} is {status}: only a PENDING or CONFIRMED order can be cancelled.`
- Notation : ST = sous-total, RC = remise client, AC = après remise client, RV = remise volume.

## 4. Critères d'acceptation

**CA1 — Commande PENDING expirée (au-delà de 15 min), plusieurs produits : annulée, stock rendu exactement**
- Given l'horloge à **2026-12-15T10:00:00Z** ; un client K PREMIUM ; un produit A (prix 40,00 ; poids 0,500 kg ; stock 10) ; un produit B (prix 25,00 ; poids 0,300 kg ; stock 5), `idA < idB` ; une commande FRANCE `[ { idB, 1 }, { idA, 2 } ]` (stock après création : A **8**, B **4** ; échéance `10:15:00Z`) ; puis l'horloge à **10:20:00Z**
- When un passage du job est exécuté
- Then `GET /orders/{id}` : `status` = `CANCELLED`, `cancellationReason` = `RESERVATION_EXPIRED`, `reservationExpiresAt` = **`null`** (clé présente), `createdAt` = `2026-12-15T10:00:00Z` ; `amount` inchangé : subtotal 105.00, customerDiscount 5.25, volumeDiscount 0.00, shippingFee 2.00, total 101.75 ; **stock rendu exactement** : A = **10**, B = **5**.
- Calcul : 2 × 40,00 = 80,00 ; 1 × 25,00 = 25,00 ; ST 105,00 ; poids 2 × 0,500 + 0,300 = 1,300 kg ; RC = 105,00 × 5 % = 5,25 ; AC 99,75 (non > 100, RV 0,00) ; port FRANCE 2 × ⌈1,300 − 1⌉ = 2,00 (ST ≤ 150) ; total 99,75 + 2,00 = **101,75**. Écart 10:20:00 − 10:00:00 = 20 min ≥ 15 min. Stock : A 8 + 2 = 10 ; B 4 + 1 = 5.

**CA2 — Frontière de 15 min : 14 min 59,999999 s → non touchée ; 15 min pile → annulée ; log seulement quand une commande est traitée**
- Given l'horloge à **2026-12-15T10:00:00.000000Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande FRANCE `[ { idA, 2 } ]` (échéance `10:15:00.000000Z`, stock A = **8**)
- When un passage est exécuté à **10:14:59.999999Z**, puis un second à **10:15:00.000000Z**
- Then
  - 1er passage : commande **non touchée** (`PENDING`, échéance `10:15:00Z`), stock A = **8** ; **aucun log** `info` émis par le job ;
  - 2e passage : `CANCELLED` / `RESERVATION_EXPIRED`, échéance `null`, stock A = **10** ; **au moins un log** `info`.
- Calcul : écart du 1er passage = 14 min 59,999999 s < 15 min ; écart du 2e = 15 min 0 s, `échéance ≤ now` donc expirée (15 min pile = expirée, K2). ST 2 × 10,00 = 20,00 ; poids 0,200 kg → port 0,00 ; total 20,00 ; stock 10 − 2 = 8, puis 8 + 2 = 10.

**CA3 — Commandes CONFIRMED et CANCELLED jamais touchées**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; trois commandes FRANCE créées à 10:00:00Z :
  - O1 `[ { idA, 1 } ]`, **confirmée** à 10:05:00Z ;
  - O2 `[ { idA, 2 } ]`, **annulée** par `POST /orders/{id}/cancel` à 10:05:00Z (`CUSTOMER_REQUEST`) ;
  - O3 `[ { idA, 1 } ]`, laissée `PENDING` ;
  puis l'horloge à **10:30:00Z**
- When un passage est exécuté
- Then O1 reste `CONFIRMED` (échéance `null`, même `version`) ; O2 reste `CANCELLED` avec `cancellationReason` = **`CUSTOMER_REQUEST`** (et non `RESERVATION_EXPIRED`, même `version`) ; seule O3 est annulée (`RESERVATION_EXPIRED`) ; stock A = **9**.
- Calcul : stock 10 − 1 − 2 − 1 = 6 à la création ; annulation de O2 : 6 + 2 = 8 ; job sur O3 : 8 + 1 = **9** (O1 garde sa réservation : 10 − 1 = 9). Totaux : O1 10,00 ; O2 20,00 ; O3 10,00 (inchangés).

**CA4 — Lot limité à 100 par passage, plus anciennes d'abord**
- Given un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock **101**) ; **101** commandes FRANCE `[ { idA, 1 } ]` O1…O101, O*n* créée à `10:00:00Z + n secondes` (échéances `10:15:01Z` … `10:16:41Z` ; stock A = **0**) ; puis l'horloge à **10:30:00Z** (toutes expirées)
- When un premier passage, puis un deuxième, puis un troisième sont exécutés
- Then
  - 1er passage : O1 à O100 (les plus anciennes) sont `CANCELLED` / `RESERVATION_EXPIRED` ; **O101 reste `PENDING`** ; stock A = **100** ;
  - 2e passage : O101 est annulée ; stock A = **101** ;
  - 3e passage : rien ne change, aucun log `info` ; stock A = **101** (jamais plus).
- Calcul : 101 − 101 = 0 à la création ; 0 + 100 = 100 ; 100 + 1 = 101.

**CA5 — Une erreur sur une commande n'empêche pas les autres (une transaction par commande)**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; trois produits : A (prix 10,00 ; stock 10), B (prix 10,00 ; stock 5), C (prix 10,00 ; stock 7), poids 0,100 kg ; trois commandes FRANCE : O1 `[ { idA, 2 } ]` créée à 10:00:00Z, O2 `[ { idB, 1 } ]` à 10:01:00Z, O3 `[ { idC, 3 } ]` à 10:02:00Z (stock A **8**, B **4**, C **4**) ; l'horloge à **10:30:00Z** ; le test fait échouer la libération du stock du produit B (doublure de test)
- When un passage est exécuté, puis un second une fois la panne retirée
- Then
  - 1er passage : **aucune exception ne remonte** ; O1 et O3 sont `CANCELLED` / `RESERVATION_EXPIRED` (A = **10**, C = **7**) ; O2 est **non touchée** (`PENDING`, échéance `10:16:00Z`, même `version`, stock B = **4** : rien d'écrit pour elle) ; l'erreur est journalisée avec l'identifiant de O2 ;
  - 2e passage : O2 est annulée, stock B = **5**.
- Calcul : A 10 − 2 = 8, puis 8 + 2 = 10 ; B 5 − 1 = 4, puis 4 + 1 = 5 (au 2e passage seulement) ; C 7 − 3 = 4, puis 4 + 3 = 7. Ordre de traitement : O1, O2 (erreur), O3 (traitée malgré l'erreur).

**CA6 — Après expiration : confirmer → 409 `RESERVATION_EXPIRED`, annuler → 409 `INVALID_ORDER_STATUS`**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande FRANCE `[ { idA, 2 } ]` (stock **8**) ; l'horloge à **10:20:00Z** ; un passage du job (commande `CANCELLED` / `RESERVATION_EXPIRED`, stock A = **10**) ; puis l'horloge à **10:21:00Z**
- When `POST /orders/{id}/confirm` (cas a), puis `POST /orders/{id}/cancel` (cas b)
- Then
  - (a) **409** `RESERVATION_EXPIRED` ; `orderId` = `{idO}` ; `detail` = `Order {idO} can no longer be confirmed: its stock reservation expired at 2026-12-15T10:15:00Z.` (heure = `createdAt` + 15 min, bien que `reservationExpiresAt` soit `null`) ;
  - (b) **409** `INVALID_ORDER_STATUS` ; `orderId` = `{idO}` ; `currentStatus` = `CANCELLED` ; `detail` = `Order {idO} is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.` ;
  - dans les deux cas : commande inchangée (`CANCELLED` / `RESERVATION_EXPIRED`, échéance `null`, même `version`), stock A = **10** (jamais 12).
- Calcul : 10:00:00 + 15 min = 10:15:00 ; stock 10 − 2 = 8, puis 8 + 2 = 10 par le job, aucun rendu supplémentaire. ST 20,00 ; total 20,00.

**CA7 — Deux passages simultanés : chaque commande expirée est traitée une seule fois**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 20) ; **10** commandes FRANCE `[ { idA, 2 } ]` (stock A = **0**) ; l'horloge à **10:30:00Z** ; deux passages du job lancés dans deux threads, départ synchronisé (test répété)
- When les deux passages se terminent
- Then les 10 commandes sont `CANCELLED` / `RESERVATION_EXPIRED`, chacune avec sa `version` augmentée **une seule fois** ; stock A = **20** (jamais 40) ; aucune exception, aucune erreur journalisée.
- Calcul : 20 − 10 × 2 = 0 à la création ; 0 + 10 × 2 = **20** après les deux passages.

> **CA8 remplacé par CTT-18 (C19) et CA9 remplacé par CTT-19 (C20)** : confirmation et annulation verrouillent la commande dès sa lecture ; un seul résultat par cas, sans `CONCURRENT_MODIFICATION`.

**CA8 — Job contre confirmation : un seul gagnant, stock cohérent, pas d'interblocage**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; une commande FRANCE `[ { idA, 2 } ]` (stock **8**, échéance `10:15:00Z`) ; deux transactions entrelacées de façon déterministe (comme CA8 de CTT-11)
- When
  - (a) **job premier** : la confirmation a lu la commande `PENDING` à **10:14:59.999999Z** (contrôle d'échéance passé, rien encore écrit) ; l'horloge passe à **10:15:00Z** ; un passage du job se termine ; la confirmation poursuit ;
  - (b) **API première** : la confirmation a écrit sa mise à jour (verrou posé, non validée) à 10:14:59.999999Z ; l'horloge passe à **10:15:00Z** ; un passage du job s'exécute, puis la confirmation est validée.
- Then
  - (a) la confirmation reçoit **409** `CONCURRENT_MODIFICATION` ; commande finale `CANCELLED` / `RESERVATION_EXPIRED`, stock A = **10** ;
  - (b) le job **saute** la commande sans attendre ni erreur ; la confirmation reçoit **200** ; commande finale `CONFIRMED`, échéance `null`, stock A = **8** ; un passage suivant ne la touche pas ;
  - jamais de 500, jamais d'interblocage (les deux opérations se terminent dans le délai du test) ; jamais `CONFIRMED` avec stock 10, ni `CANCELLED` avec stock 8, ni stock 12.
- Calcul : stock 10 − 2 = 8 ; (a) 8 + 2 = 10 une seule fois ; (b) 8 (la confirmation ne touche pas au stock, A5).

**CA9 — Job contre annulation : un seul gagnant, stock cohérent, pas d'interblocage**
- Given l'horloge à **10:00:00Z** ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; un produit B (prix 20,00 ; poids 0,200 kg ; stock 5), `idA < idB` ; une commande FRANCE `[ { idA, 2 }, { idB, 1 } ]` (stock A **8**, B **4**) ; l'horloge à **10:20:00Z** (échéance dépassée) ; deux transactions entrelacées de façon déterministe
- When
  - (a) **job premier** : l'annulation a lu la commande `PENDING` (rien encore écrit) ; un passage du job se termine ; l'annulation poursuit ;
  - (b) **API première** : l'annulation a écrit sa mise à jour (verrou posé, non validée) ; un passage du job s'exécute, puis l'annulation est validée.
- Then
  - (a) l'annulation reçoit **409** `CONCURRENT_MODIFICATION` ; commande finale `CANCELLED` / **`RESERVATION_EXPIRED`** ; stock A = **10**, B = **5** ;
  - (b) le job **saute** la commande ; l'annulation reçoit **200** ; commande finale `CANCELLED` / **`CUSTOMER_REQUEST`** ; stock A = **10**, B = **5** ;
  - stock rendu **une seule fois** dans les deux cas (jamais A 12, B 6), pas d'interblocage ; un test répété avec de vrais threads (job et annulation sur de nombreuses commandes à deux produits) ne produit jamais de 500 et ne laisse que ces deux états finaux.
- Calcul : A 10 − 2 = 8 ; B 5 − 1 = 4 ; rendu : A 8 + 2 = 10 ; B 4 + 1 = 5. ST 2 × 10,00 + 1 × 20,00 = 40,00 ; poids 0,400 kg → port 0,00 ; total 40,00 (inchangé).

**CA10 — Planification : désactivé en test, délai réglable (critère technique)**
- Given le contexte de test standard (job désactivé par propriété) et une commande `PENDING` expirée
- When le test attend plusieurs secondes sans appeler le job
- Then la commande reste `PENDING` et le stock inchangé (aucune exécution automatique).
- Et le délai entre deux exécutions vaut **60 s** par défaut et se règle par configuration, sans modifier le code ; le délai court depuis la **fin** de l'exécution précédente (`fixedDelay` : pas de chevauchement sur une instance).

## 5. Cas limites

| Limite | Valeur | Résultat | CA |
|---|---|---|---|
| Délai de réservation | **14 min 59,999999 s** | non touchée, aucun log | CA2 |
| Délai de réservation | **15 min 0 s pile** | annulée, stock rendu | CA2 |
| Délai de réservation | 20 min ; 30 min | annulée | CA1, CA3 à CA9 |
| Stock exact | A 8 → 10 ; B 4 → 5 ; A 8 → 9 | quantité exacte rendue, jamais plus | CA1, CA3, CA9 |
| Lot | **101** expirées | 100 au 1er passage (plus anciennes), 1 au 2e | CA4 |
| Statuts non ciblés | CONFIRMED, CANCELLED | jamais touchés | CA3 |
| Erreur isolée | 1 commande sur 3 | les 2 autres traitées, la 3e réessayée au passage suivant | CA5 |
| Concurrence | 2 passages simultanés | chaque commande une fois, stock rendu une fois | CA7 |
| Concurrence | job / confirmation ; job / annulation | un seul gagnant, 409 `CONCURRENT_MODIFICATION` ou commande sautée | CA8, CA9 |
| Après expiration | confirmer ; annuler | 409 `RESERVATION_EXPIRED` ; 409 `INVALID_ORDER_STATUS` | CA6 |

Non applicables (le job ne calcule aucun montant, les montants enregistrés sont seulement vérifiés inchangés en CA1, CA2, CA6, CA9) : seuils 100,00 / 100,01 et 150,00 / 150,01, poids 1,000 / 1,001 kg, délai 23 h 59 / 24 h (fenêtre d'annulation, CTT-11).

## 6. Hors périmètre

- Toute API ou endpoint d'administration du job ; collection Postman (J8) : recette sur l'application en vieillissant les commandes.
- Verrou distribué, traitement d'un lot dans une seule transaction, métriques (écartés par C17).
- Notification du client, historique ou date d'expiration (`expiredAt`) : aucun champ ajouté au contrat.
- Libération du stock d'une commande `CONFIRMED` : jamais par le job (annulation client uniquement, CTT-11).
- Sécurité (v2.0.0). Aucune migration.

## 7. Questions ouvertes

- **Q18 — Niveau et contenu du log d'erreur (CA5).** C17-J3 demande une erreur « journalisée » sans préciser le niveau. Recommandation : niveau `ERROR`, avec l'identifiant de la commande et la cause (trace de pile autorisée dans les logs, jamais exposée par une API). À confirmer par Dan.
- **Q19 — Commande en échec permanente.** Une commande dont l'expiration échoue toujours est réessayée à chaque passage ; si 100 commandes ou plus étaient dans ce cas, elles occuperaient tout le lot (les plus anciennes d'abord) et bloqueraient les suivantes. Recommandation : ne pas traiter en V1 (cas exceptionnel, l'erreur est journalisée), le signaler dans le README. À confirmer par Dan.

## Rapport au lead

- Fichier produit : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/stories/CTT-17-expiration-reservations.md`.
- 10 critères d'acceptation (CA1 à CA10) : expiration multi-produits, frontière 14 min 59,999999 s / 15 min avec log, CONFIRMED / CANCELLED intacts, lot 100 + 1, erreur isolée, 409 après expiration, deux passages simultanés, job contre confirmation, job contre annulation, configuration.
- Montants et stocks calculés à la main dans chaque critère ; seuils 100 / 150, poids et 24 h déclarés non applicables.
- Concurrence job / API : cas déterministes à deux transactions entrelacées (job premier, API première), car l'horloge unique interdit le même instant pour l'échéance et la confirmation.
- Questions ouvertes : Q18 (niveau du log d'erreur), Q19 (commande en échec permanente bloquant le lot). Recommandations fournies.
- Aucune règle inventée, aucun code écrit.
