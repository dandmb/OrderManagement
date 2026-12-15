# CTT-9 — F2 : création de commande (POST /orders)

Statut : à valider par Dan. Branche : `feature/CTT-9-creation-commande`.
Sources : `docs/decisions.md` (A1, A5, A6, A7c, A8, A11, A13, C1 à C9, codes d'erreur, bloc « Calcul du montant »), `docs/sujet-regles-visibles.md`, `docs/stories/CTT-8-remises-frais-port.md` (calcul du montant livré, repris comme acquis).

## 1. User story

En tant que **client de l'API Carbookr** (appelant de `POST /orders`),
je veux **créer une commande en indiquant mon client, la zone de livraison et mes lignes (produit + quantité)**, et obtenir en réponse la commande enregistrée avec son détail de montant et l'échéance de réservation,
afin de **réserver immédiatement le stock pendant 15 minutes et de connaître le montant exact à payer**, sans jamais vendre plus que le stock disponible.

Périmètre : `POST /orders` uniquement (validation, résolution du client et des produits, calcul du montant par le module de CTT-8, réservation atomique du stock, persistance, réponse, erreurs).

## 2. Règles applicables

| Réf. | Règle appliquée dans cette story |
|---|---|
| A1 | `shippingZone` (`FRANCE`, `EUROPE`, `WORLD`) est fournie à la création et enregistrée avec la commande. |
| A2, A3, A4, A7, A7b | Calcul du montant : **acquis de CTT-8**, non redétaillé. Cette story vérifie seulement que l'API renvoie le bon détail (CA21 à CA23). |
| A7c | Détail du montant : remises en montants **positifs** retranchés ; tous les montants à **2 décimales** dans le JSON ; poids à **3 décimales**. |
| A5 (partie création) | La création **décrémente** le stock de la quantité commandée. Le rendu du stock (annulation) est hors périmètre. |
| A8 | `customerId` dans la requête ; `productId` + `quantity` par ligne ; prix et poids lus dans le catalogue et **copiés dans la ligne**. |
| A11 | Au moins une ligne ; quantité ≥ 1 ; produit en double → 400 `VALIDATION_ERROR`. Stock insuffisant sur une ligne → **toute la commande est refusée**. |
| A13 (partie création) | Décrément atomique conditionnel du stock. (`@Version` et `SKIP LOCKED` concernent d'autres stories.) |
| C1 | Requête : `{ customerId, shippingZone, lines: [{ productId, quantity }] }`. |
| C2 | Réponse : id, client (id + statut), statut, zone, lignes (produit, quantité, prix unitaire, poids unitaire, montant), détail du montant (sous-total, remise client, remise volume, port, total), `createdAt`, `reservationExpiresAt`. |
| C3 | Montants calculés et **enregistrés à la création**, jamais recalculés. |
| C4 | Statut client **copié** dans la commande à la création. |
| C5 | Client inconnu dans le corps → 422 `UNKNOWN_CUSTOMER`. |
| C6 | Décrément atomique conditionnel par ligne, dans la transaction de création, lignes traitées par `productId` croissant ; un échec annule tout → 409 `INSUFFICIENT_STOCK` (produit, quantité demandée, quantité disponible). |
| C7 | Identifiant de commande `BIGINT` identity. |
| C8 | Test de concurrence : demandes simultanées sur les dernières unités → une seule réussit, stock jamais négatif. |
| C9 | **Chaque critère ci-dessous crée ses propres produits et clients** (prix, poids, stock précisés) et ne dépend pas du jeu de départ. |
| Sujet (visible) | Stock réservé 15 minutes à la création ; création impossible si stock insuffisant ; messages d'erreur clairs. |
| A6 | Statut initial `PENDING` ; pas de statut supplémentaire. |
| Codes d'erreur | 400 `VALIDATION_ERROR`, 422 `UNKNOWN_CUSTOMER`, 422 `UNKNOWN_PRODUCT`, 409 `INSUFFICIENT_STOCK`. |
| CLAUDE.md | Temps via le bean `Clock` (jamais `Instant.now()`), `Instant` UTC ; `BigDecimal` HALF_UP ; contrôleur mince, DTO en entrée et sortie, erreurs en `ProblemDetail` + `code`. |

## 3. Conventions des critères

- **Horloge** : `MutableClock` fixée, sauf mention contraire, à `2026-12-15T10:00:00Z`.
- **Données** : `{idK}`, `{idA}`, `{idB}`… désignent les identifiants générés (BIGINT) des clients et produits créés par le test. Les noms de champs JSON sont une **proposition** (voir Q1).
- **Fixtures** : produits et clients sont insérés par le test (repository ou SQL de test), pas via l'API. Les états avant/après (stock, lignes de commande) sont lus en base côté test, car `GET /orders/{id}` n'existe pas encore (CTT-15).
- **Notation** : ST = sous-total, RC = remise client, AC = après remise client, RV = remise volume. Tous les montants en euros. Les assertions sur les lignes se font par `productId`, sans dépendre de l'ordre (voir Q9).
- **Une seule anomalie par critère d'erreur** : aucun critère ne combine deux erreurs (voir Q6).

Forme de la réponse de référence (201) :
```json
{
  "id": 1,
  "customer": { "id": 1, "status": "PREMIUM" },
  "status": "PENDING",
  "shippingZone": "FRANCE",
  "lines": [
    { "productId": 1, "quantity": 2, "unitPrice": 40.00, "unitWeightKg": 0.500, "lineAmount": 80.00 }
  ],
  "amount": { "subtotal": 105.00, "customerDiscount": 5.25, "volumeDiscount": 0.00, "shippingFee": 2.00, "total": 101.75 },
  "createdAt": "2026-12-15T10:00:00Z",
  "reservationExpiresAt": "2026-12-15T10:15:00Z"
}
```

## 4. Critères d'acceptation

### 4.1 Création nominale

**CA1 — Création nominale : 201, corps conforme à C2**
- Given l'horloge à 2026-12-15T10:00:00Z ; un client K PREMIUM ; un produit A (prix 40,00 ; poids 0,500 kg ; stock 10) ; un produit B (prix 25,00 ; poids 0,300 kg ; stock 5)
- When `POST /orders` avec
  ```json
  { "customerId": {idK}, "shippingZone": "FRANCE",
    "lines": [ { "productId": {idA}, "quantity": 2 }, { "productId": {idB}, "quantity": 1 } ] }
  ```
- Then la réponse est **201** et le corps contient :
  - `id` (entier > 0), `status` = `PENDING`, `shippingZone` = `FRANCE`, `customer` = `{ id: {idK}, status: "PREMIUM" }` ;
  - ligne A : `quantity` 2, `unitPrice` 40.00, `unitWeightKg` 0.500, `lineAmount` 80.00 (2 × 40,00) ;
  - ligne B : `quantity` 1, `unitPrice` 25.00, `unitWeightKg` 0.300, `lineAmount` 25.00 (1 × 25,00) ;
  - `amount.subtotal` 105.00, `amount.customerDiscount` 5.25, `amount.volumeDiscount` 0.00, `amount.shippingFee` 2.00, `amount.total` 101.75 ;
  - `createdAt` = `2026-12-15T10:00:00Z`, `reservationExpiresAt` = `2026-12-15T10:15:00Z`.
- Calcul : lignes 80,00 + 25,00 → ST = 105,00 ; poids = 2 × 0,500 + 1 × 0,300 = 1,300 kg ; RC = 105,00 × 5 % = 5,25 ; AC = 99,75 ; RV = 0,00 (99,75 n'est pas > 100, le seuil porte sur AC et non sur ST) ; port FRANCE = 2 × ⌈1,300 − 1⌉ = 2 × 1 = 2,00 (ST 105,00 ≤ 150) ; total = 99,75 − 0,00 + 2,00 = **101,75**.

**CA2 — En-tête `Location`, persistance identique à la réponse, identifiants distincts**
- Given les mêmes données que CA1 (client K PREMIUM ; produits A et B aux stocks 10 et 5)
- When la requête de CA1 est envoyée une première fois, puis une seconde fois (même corps)
- Then les deux réponses sont 201 ; chacune porte un en-tête `Location` qui se termine par `/orders/{id}` où `{id}` est l'`id` du corps ; les deux `id` sont différents (deux commandes distinctes, voir Q13) ;
  - lue en base, chaque commande a : statut `PENDING`, zone `FRANCE`, statut client `PREMIUM`, 2 lignes avec prix et poids unitaires copiés, détail du montant (105,00 / 5,25 / 0,00 / 2,00 / 101,75), `createdAt` et `reservationExpiresAt` identiques à ceux de la réponse ;
  - le stock après les deux créations : A = 10 − 2 × 2 = 6 ; B = 5 − 2 × 1 = 3.

**CA3 — `reservationExpiresAt` = `createdAt` + 15 min exactement, horloge contrôlée**
- Given l'horloge à **2027-03-01T23:50:37Z** (secondes non nulles, échéance après minuit) ; un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 3)
- When `POST /orders` avec `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 1 } ] }`
- Then 201 ; `createdAt` = `2027-03-01T23:50:37Z` (lu sur l'horloge injectée, non sur l'heure système) ; `reservationExpiresAt` = `2027-03-02T00:05:37Z` ; l'écart est de **900 secondes exactement** (ni 899, ni 901).
- Calcul du montant : ST = 10,00 ; RC = 0,00 ; AC = 10,00 ; RV = 0,00 ; poids 0,100 ≤ 1 → port 0,00 ; total = **10,00**.

### 4.2 Montants et statut client figés (C3, C4)

**CA4 — Le statut client est copié à la création et ne suit pas les changements ultérieurs**
- Given un client K **STANDARD** ; un produit A (prix 50,00 ; poids 0,500 kg ; stock 10)
- When (1) `POST /orders` `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 1 } ] }` ; puis (2) le test passe K à **VIP** en base ; puis (3) la même requête est renvoyée
- Then
  - réponse 1 : 201, `customer.status` = `STANDARD`, `amount` = subtotal 50.00 / customerDiscount 0.00 / volumeDiscount 0.00 / shippingFee 0.00 / total 50.00 ;
  - réponse 2 : 201, `customer.status` = `VIP`, `amount` = subtotal 50.00 / customerDiscount 5.00 / volumeDiscount 0.00 / shippingFee 0.00 / total 45.00 ;
  - la commande 1, relue en base après le changement, porte toujours le statut client `STANDARD` et un total de 50,00.
- Calcul : commande 1 : ST 50,00 ; RC 0 % = 0,00 ; AC 50,00 ; RV 0,00 ; port 0,00 (0,500 kg) ; total 50,00. Commande 2 : RC = 50,00 × 10 % = 5,00 ; AC = 45,00 ; RV 0,00 ; port 0,00 ; total = **45,00**.

**CA5 — Prix et poids du catalogue copiés à la création (le corps reflète le catalogue au moment de la création)**
- Given un client K STANDARD ; un produit A (prix **20,00** ; poids **0,500 kg** ; stock 10)
- When (1) `POST /orders` `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 1 } ] }` ; puis (2) le test passe A à prix **30,00** et poids **1,500 kg** en base ; puis (3) la même requête est renvoyée
- Then
  - réponse 1 : 201, ligne A `unitPrice` 20.00, `unitWeightKg` 0.500, `lineAmount` 20.00, `amount.total` 20.00 ;
  - réponse 2 : 201, ligne A `unitPrice` 30.00, `unitWeightKg` 1.500, `lineAmount` 30.00, `amount.shippingFee` 2.00, `amount.total` 32.00 ;
  - la commande 1, relue en base après la modification du catalogue, a toujours `unit_price` 20,00, `unit_weight` 0,500 et un total de 20,00 (non recalculé, C3) ;
  - stock de A : 10 − 1 − 1 = 8.
- Calcul : commande 1 : ST 20,00 ; RC 0,00 ; AC 20,00 ; RV 0,00 ; 0,500 kg → port 0,00 ; total 20,00. Commande 2 : ST 30,00 ; RC 0,00 ; AC 30,00 ; RV 0,00 ; port = 2 × ⌈1,500 − 1⌉ = 2 × 1 = 2,00 (ST 30,00 ≤ 150) ; total = 30,00 + 2,00 = **32,00**.

### 4.3 Stock

**CA6 — Le stock est décrémenté de la quantité commandée, ligne par ligne**
- Given un client K STANDARD ; produit A (prix 10,00 ; poids 0,200 kg ; stock 10) ; produit B (prix 5,00 ; poids 0,100 kg ; stock 4) ; produit C non commandé (prix 7,00 ; poids 0,100 kg ; stock 6)
- When `POST /orders` `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 3 }, { "productId": {idB}, "quantity": 1 } ] }`
- Then 201 ; stock A = 10 − 3 = **7** ; stock B = 4 − 1 = **3** ; stock C = **6** (inchangé).
- Calcul du montant : lignes 3 × 10,00 = 30,00 et 1 × 5,00 = 5,00 → ST = 35,00 ; RC 0,00 ; AC 35,00 ; RV 0,00 ; poids = 3 × 0,200 + 0,100 = 0,700 kg → port 0,00 ; total = **35,00**.

**CA7 — Stock exactement suffisant : la commande passe, le stock tombe à 0, la suivante est refusée**
- Given un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock **5**)
- When (1) `POST /orders` `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 5 } ] }` ; puis (2) `POST /orders` avec la même structure et `"quantity": 1`
- Then
  - requête 1 : **201** ; stock A = 5 − 5 = **0** ; montant : ST = 5 × 10,00 = 50,00 ; RC 0,00 ; AC 50,00 ; RV 0,00 ; poids 0,500 kg → port 0,00 ; total **50,00** ;
  - requête 2 : **409**, `code` = `INSUFFICIENT_STOCK`, produit = `{idA}`, quantité demandée = 1, quantité disponible = **0** ; stock A reste 0 (jamais négatif) ; une seule commande en base pour K.

**CA8 — Stock insuffisant d'une unité : 409 `INSUFFICIENT_STOCK`**
- Given un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock **5**)
- When `POST /orders` `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 6 } ] }`
- Then **409** ; `code` = `INSUFFICIENT_STOCK` ; le corps identifie le produit `{idA}`, la quantité demandée **6** et la quantité disponible **5** ; stock A reste **5** ; aucune commande n'est créée pour K ; aucun en-tête `Location`.

**CA9 — Plusieurs lignes dont une seule insuffisante : rien n'est réservé**
- Given un client K STANDARD ; produits créés dans cet ordre (donc `idA < idB < idC`) : A (prix 10,00 ; poids 0,100 kg ; stock 10) ; B (prix 10,00 ; poids 0,100 kg ; stock **3**) ; C (prix 10,00 ; poids 0,100 kg ; stock 7)
- When `POST /orders` avec les lignes dans un ordre quelconque : `"lines": [ { "productId": {idC}, "quantity": 1 }, { "productId": {idB}, "quantity": 4 }, { "productId": {idA}, "quantity": 2 } ]`
- Then **409** `INSUFFICIENT_STOCK` ; produit = `{idB}`, quantité demandée **4**, quantité disponible **3** ; stock A = **10** et stock C = **7** (inchangés, y compris A, traité avant B par `productId` croissant : sa réservation est annulée) ; stock B = **3** ; aucune commande créée.

### 4.4 Concurrence (C8)

Chaque scénario est lancé avec des requêtes réellement simultanées (barrière de départ commune, plusieurs threads), et répété plusieurs fois avec des données neuves pour limiter les faux positifs.

**CA10 — Dernière unité demandée par 5 requêtes simultanées : une seule réussit**
- Given un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock **1**)
- When 5 requêtes `POST /orders` simultanées `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 1 } ] }`
- Then exactement **1** réponse 201 (total 10,00 : ST 10,00, aucune remise, port 0,00) et exactement **4** réponses 409 `INSUFFICIENT_STOCK` (quantité demandée 1, quantité disponible 0) ; aucune réponse 5xx ; stock A = **0** ; exactement 1 commande en base.

**CA11 — Plusieurs unités par requête : le stock ne devient jamais négatif**
- Given un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock **5**)
- When 4 requêtes simultanées, chacune avec `"quantity": 2` sur A
- Then exactement **2** réponses 201 et **2** réponses 409 `INSUFFICIENT_STOCK` (demandé 2, disponible 1) ; stock A = 5 − 2 × 2 = **1** (≥ 0) ; exactement 2 commandes en base ; aucune réponse 5xx.
- Calcul : séquence possible des stocks 5 → 3 → 1 ; une troisième demande de 2 unités échoue car 1 < 2.

**CA12 — Deux commandes à deux lignes en ordre inverse : pas d'interblocage (C6)**
- Given un client K STANDARD ; produits A (prix 10,00 ; poids 0,100 kg ; stock **1**) et B (prix 10,00 ; poids 0,100 kg ; stock **1**) avec `idA < idB`
- When deux requêtes simultanées : X avec `"lines": [ { "productId": {idA}, "quantity": 1 }, { "productId": {idB}, "quantity": 1 } ]` ; Y avec `"lines": [ { "productId": {idB}, "quantity": 1 }, { "productId": {idA}, "quantity": 1 } ]`
- Then exactement **une** réponse 201 (ST = 20,00 ; poids 0,200 kg ; port 0,00 ; total **20,00**) et une réponse 409 `INSUFFICIENT_STOCK` ; aucune réponse 5xx ni erreur de verrou (deadlock) ; stock A = **0**, stock B = **0** ; exactement 1 commande en base.

### 4.5 Validation (A11) : 400 `VALIDATION_ERROR`

Pour CA13 à CA17 : un client K STANDARD et un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) existent. Dans chaque cas : réponse **400**, `code` = `VALIDATION_ERROR`, `detail` qui nomme le champ en cause, stock A inchangé (**10**), aucune commande créée, aucun `Location`.

**CA13 — Aucune ligne**
- When `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [] }`
- Then 400 `VALIDATION_ERROR`, détail mentionnant `lines`.
- Variante : `lines` absent ou `null` → même résultat.

**CA14 — Quantité à 0, négative ou absente**
- When `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 0 } ] }`
- Then 400 `VALIDATION_ERROR`, détail mentionnant `quantity`.
- Variantes, chacune en 400 `VALIDATION_ERROR` : `"quantity": -1` ; `quantity` absente ; ligne sans `productId`.
- Contre-exemple de la limite : `"quantity": 1` est accepté (201, vu en CA1 et CA7).

**CA15 — Produit en double dans la commande**
- When `"lines": [ { "productId": {idA}, "quantity": 1 }, { "productId": {idA}, "quantity": 2 } ]`
- Then 400 `VALIDATION_ERROR`, détail mentionnant le produit `{idA}` en double ; stock A reste 10 (la commande n'est pas fusionnée en 3 unités). Le même produit dans deux commandes distinctes reste autorisé (CA2).

**CA16 — Zone absente ou invalide**
- When `{ "customerId": {idK}, "lines": [ { "productId": {idA}, "quantity": 1 } ] }` (zone absente)
- Then 400 `VALIDATION_ERROR`, détail mentionnant `shippingZone`.
- Variantes, chacune en 400 `VALIDATION_ERROR` : `"shippingZone": "MARS"` ; `"shippingZone": ""` ; `"shippingZone": null`. (Casse : voir Q8.)

**CA17 — `customerId` absent**
- When `{ "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 1 } ] }`
- Then **400** `VALIDATION_ERROR` (et non 422 `UNKNOWN_CUSTOMER`), détail mentionnant `customerId`.
- Variante : `"customerId": null` → même résultat.

### 4.6 Références inconnues (C5)

**CA18 — Produit inconnu : 422 `UNKNOWN_PRODUCT`, rien n'est réservé**
- Given un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; un identifiant `{idX}` qui n'existe pas (ex. `idA + 1000000`)
- When `POST /orders` `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 2 }, { "productId": {idX}, "quantity": 1 } ] }`
- Then **422** ; `code` = `UNKNOWN_PRODUCT` ; le message cite `{idX}` ; stock A reste **10** (la ligne valide n'est pas réservée) ; aucune commande créée.

**CA19 — Client inconnu : 422 `UNKNOWN_CUSTOMER`**
- Given un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; un identifiant `{idY}` de client qui n'existe pas
- When `POST /orders` `{ "customerId": {idY}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 1 } ] }`
- Then **422** ; `code` = `UNKNOWN_CUSTOMER` (et non 404 `CUSTOMER_NOT_FOUND`, réservé à l'URL) ; le message cite `{idY}` ; stock A reste **10** ; aucune commande créée.

### 4.7 Format des erreurs

**CA20 — Toute erreur est un `ProblemDetail` avec `code`, sans trace technique**
- Given les situations de CA13 (400), CA8 (409) et CA18 (422)
- When chaque requête est envoyée
- Then, pour chaque réponse : `Content-Type` = `application/problem+json` ; le corps contient `status` (égal au statut HTTP), `title`, `detail` (non vide, lisible par un humain) et `code` (exactement `VALIDATION_ERROR`, `INSUFFICIENT_STOCK`, `UNKNOWN_PRODUCT`) ; le corps ne contient ni trace de pile, ni nom de classe ou de paquet (`Exception`, `com.carbookr`, `org.springframework`), ni fragment SQL ; aucune réponse 500 dans les cas ci-dessus. Pour 409 `INSUFFICIENT_STOCK`, les trois informations (produit, demandée, disponible) sont des propriétés du corps (noms : Q4).

### 4.8 Détail du montant de bout en bout (calcul acquis de CTT-8, 3 exemples)

Ces critères ne revalident pas le calcul : ils vérifient que l'API renvoie le bon détail, au bon format (A7c).

**CA21 — Format : 2 décimales, remises positives (VIP, 200,00 → 171,00)**
- Given un client K VIP ; un produit A (prix 200,00 ; poids 3,000 kg ; stock 5)
- When `POST /orders` `{ "customerId": {idK}, "shippingZone": "FRANCE", "lines": [ { "productId": {idA}, "quantity": 1 } ] }`
- Then 201 ; dans le **texte brut** du JSON : `"subtotal":200.00`, `"customerDiscount":20.00`, `"volumeDiscount":9.00`, `"shippingFee":0.00`, `"total":171.00` ; aucune valeur négative ; chaque montant a exactement 2 décimales (jamais `0`, `0.0` ni `171`) ; `unitWeightKg` = `3.000` (3 décimales) ; `unitPrice` = `200.00`.
- Calcul (CTT-8 CA10) : ST = 200,00 ; RC = 200,00 × 10 % = 20,00 ; AC = 180,00 ; RV = 180,00 × 5 % = 9,00 ; port = 0,00 (ST brut 200,00 > 150, offert malgré 3 kg) ; total = 180,00 − 9,00 + 0,00 = **171,00**.

**CA22 — Seuils 100,00 / 100,01 et poids 1,000 / 1,001 kg de bout en bout**
- Given un client K STANDARD ; produit A1 (prix **100,00** ; poids **1,000** kg ; stock 5) ; produit A2 (prix **100,01** ; poids **1,001** kg ; stock 5)
- When (1) `POST /orders` FRANCE avec `[ { "productId": {idA1}, "quantity": 1 } ]` ; (2) `POST /orders` FRANCE avec `[ { "productId": {idA2}, "quantity": 1 } ]`
- Then
  - (1) 201 : subtotal 100.00 ; customerDiscount 0.00 ; volumeDiscount **0.00** ; shippingFee **0.00** ; total **100.00** ;
  - (2) 201 : subtotal 100.01 ; customerDiscount 0.00 ; volumeDiscount **5.00** ; shippingFee **2.00** ; total **97.01**.
- Calcul : (1) ST 100,00 ; RC 0,00 ; AC 100,00 (non > 100) ; RV 0,00 ; poids 1,000 non > 1 → port 0,00 ; total = 100,00. (2) ST 100,01 ; RC 0,00 ; AC 100,01 (> 100) ; RV = 100,01 × 5 % = 5,0005 → 5,00 ; poids 1,001 > 1 → port = 2 × ⌈1,001 − 1⌉ = 2 × ⌈0,001⌉ = 2,00 (ST 100,01 ≤ 150) ; total = 100,01 − 5,00 + 2,00 = **97,01**.

**CA23 — Livraison offerte : seuil 150,00 / 150,01 de bout en bout**
- Given un client K STANDARD ; produit A1 (prix **150,00** ; poids 1,500 kg ; stock 5) ; produit A2 (prix **150,01** ; poids 1,500 kg ; stock 5)
- When (1) `POST /orders` FRANCE avec `[ { "productId": {idA1}, "quantity": 1 } ]` ; (2) idem avec `{idA2}`
- Then
  - (1) 201 : subtotal 150.00 ; customerDiscount 0.00 ; volumeDiscount 7.50 ; shippingFee **2.00** ; total **144.50** ;
  - (2) 201 : subtotal 150.01 ; customerDiscount 0.00 ; volumeDiscount 7.50 ; shippingFee **0.00** ; total **142.51**.
- Calcul (CTT-8 CA15, CA16) : (1) ST 150,00 (non > 150, port dû) ; AC 150,00 ; RV = 7,50 ; port = 2 × ⌈1,5 − 1⌉ = 2,00 ; total = 150,00 − 7,50 + 2,00 = **144,50**. (2) ST 150,01 (> 150, port offert) ; RV = 7,5005 → 7,50 ; port 0,00 ; total = 150,01 − 7,50 = **142,51**.

## 5. Cas limites (synthèse)

| Limite | Valeur pile / juste en dessous | Valeur juste au-dessus | CA |
|---|---|---|---|
| Remise volume (AC > 100) | 100,00 → pas de remise (total 100,00) | 100,01 → RV 5,00 (total 97,01 avec port) | CA22 (détail complet : CTT-8 CA4 à CA9) |
| Livraison offerte (ST brut > 150) | 150,00 → port 2,00 (total 144,50) | 150,01 → port 0,00 (total 142,51) | CA23 (CTT-8 CA15, CA16) |
| Poids FRANCE | 1,000 kg → port 0,00 | 1,001 kg → port 2,00 | CA22 (CTT-8 CA11 à CA14) |
| Stock exact | stock 5, demande 5 → 201, stock 0 ; stock 0, demande 1 → 409 (disponible 0) | stock 5, demande 6 → 409 (disponible 5) | CA7, CA8 |
| Dernière unité | stock 1, 5 demandes simultanées → 1 succès | — | CA10 |
| Quantité | 1 → accepté | 0 → 400 ; -1 → 400 | CA14 (et CA1, CA7 pour 1) |
| Nombre de lignes | 1 ligne → accepté | 0 ligne → 400 | CA13 (et CA3) |
| Échéance de réservation | `createdAt` + 900 s exactement (10:00:37 → 10:15:37, passage minuit) | — | CA3 |

Délais 14 min 59 s / 15 min et 23 h 59 / 24 h : **non testables dans cette story**. La création ne fait que calculer `reservationExpiresAt` (CA3). Le comportement à 14:59 / 15:00 relève de la confirmation (CTT-10) et de l'expiration automatique (CTT-17) ; celui à 23:59 / 24:00 de l'annulation (CTT-11). Cela corrige la mention de CTT-8 (section 5), qui renvoyait ces délais à CTT-9.

## 6. Hors périmètre

- `GET /orders/{id}` (CTT-15) : les relectures de ces critères se font en base côté test, pas par l'API ; l'en-tête `Location` pointe donc vers une ressource livrée plus tard.
- Liste des commandes d'un client, `GET /customers/{id}/orders`, 404 `CUSTOMER_NOT_FOUND` (CTT-16).
- Confirmation `POST /orders/{id}/confirm` (CTT-10) et ses erreurs (`RESERVATION_EXPIRED`, `INVALID_ORDER_STATUS`).
- Expiration automatique : job planifié de 60 s, `FOR UPDATE SKIP LOCKED` (CTT-17).
- Annulation `POST /orders/{id}/cancel`, restitution du stock, fenêtre de 24 h (CTT-11).
- `@Version` et `CONCURRENT_MODIFICATION` : aucune mise à jour de commande dans cette story.
- Sécurité et authentification (v2.0.0), administration des produits et clients.
- Le détail du calcul (30 cas de CTT-8) : repris comme acquis.
- Les deux règles invisibles du PDF (remise de 20 % au-delà de 150 €, réservation de 30 min pour les VIP) : non implémentées ; la réservation est de 15 minutes pour tous les statuts.

## 7. Questions ouvertes — tranchées par le lead (2026-12-15)

- **Q1** → noms proposés acceptés, **`shippingFee`** à la place de `shippingCost` (proposé par le PO, renommé dans toute la story) (nom du calcul de CTT-8).
- **Q2** → `Location` en **URL absolue** ; le test vérifie qu'elle se termine par `/orders/{id}`.
- **Q3** → dates ISO-8601 UTC, **tronquées à la microseconde** (précision PostgreSQL) : réponse = valeur persistée.
- **Q4** → `INSUFFICIENT_STOCK` : propriétés `productId`, `requestedQuantity`, `availableQuantity` ; `UNKNOWN_PRODUCT` / `UNKNOWN_CUSTOMER` : propriété `productId` / `customerId` en plus du message.
- **Q5** → seule la **première** ligne en rupture (par `productId` croissant) est rapportée.
- **Q6** → priorité **400, puis 422, puis 409**.
- **Q7** → aucune borne maximale (YAGNI).
- **Q8** → JSON mal formé, type erroné, identifiant ≤ 0, zone hors `FRANCE`/`EUROPE`/`WORLD` (casse comprise) : **400 `VALIDATION_ERROR`**.
- **Q9** → lignes renvoyées par **`productId` croissant**.
- **Q10** → messages en **anglais** ; `VALIDATION_ERROR` : `detail` lisible + propriété `errors` = liste `{ field, message }`.
- **Q11** → les tests insèrent eux-mêmes **produits et clients** (C9 étendue aux clients).
- **Q12** → montants en **nombres JSON à 2 décimales** (`171.00`), pas en chaînes.

Questions telles que posées par le PO :

- **Q1** — Noms des champs JSON : C2 liste les éléments mais pas leurs noms. Cette story propose `id, customer{id,status}, status, shippingZone, lines[{productId, quantity, unitPrice, unitWeightKg, lineAmount}], amount{subtotal, customerDiscount, volumeDiscount, shippingFee, total}, createdAt, reservationExpiresAt`. À confirmer ou à corriger (les noms de la requête `customerId`, `shippingZone`, `lines`, `productId`, `quantity` viennent de C1).
- **Q2** — Valeur de `Location` : chemin relatif (`/orders/1`) ou URL absolue ? Non précisé.
- **Q3** — Format des dates : ISO-8601 UTC (ex. `2026-12-15T10:00:00Z`) supposé ; précision des fractions de seconde (PostgreSQL stocke des microsecondes, `Instant` des nanosecondes) non décidée. Les critères utilisent des horloges à la seconde.
- **Q4** — Noms des propriétés d'erreur de `INSUFFICIENT_STOCK` (proposition : `productId`, `requestedQuantity`, `availableQuantity`) ; faut-il aussi exposer l'identifiant inconnu dans une propriété pour `UNKNOWN_PRODUCT` / `UNKNOWN_CUSTOMER` (ici : seulement dans le message) ?
- **Q5** — Plusieurs lignes en rupture : le 409 ne rapporte-t-il que la première (par `productId` croissant, C6) ou toutes ? Aucun critère n'a deux lignes insuffisantes. De plus, la « quantité disponible » est lue à l'instant de l'échec : sous concurrence elle peut différer de la valeur au début de la requête.
- **Q6** — Priorité quand plusieurs erreurs coexistent (ex. `lines` vide et client inconnu ; client inconnu et produit inconnu ; produit inconnu et stock insuffisant sur une autre ligne). Ordre supposé (400, puis 422, puis 409) non décidé ; aucun CA ne combine deux erreurs.
- **Q7** — Bornes maximales : quantité maximale par ligne, nombre maximal de lignes, montant maximal. Aucune règle ; aucun CA.
- **Q8** — Données invalides non listées en A11 : JSON mal formé, type erroné (`"quantity": "abc"`, `customerId` non numérique), casse de la zone (`"france"`), `productId` ou `customerId` ≤ 0 : 400 `VALIDATION_ERROR` attendu par analogie, mais non décidé.
- **Q9** — Ordre des lignes dans la réponse : ordre de la requête ou `productId` croissant (ordre de traitement C6) ? Les critères comparent par `productId` en attendant.
- **Q10** — Langue des messages d'erreur (`title`/`detail`) et structure du détail d'une `VALIDATION_ERROR` (simple phrase, ou liste de champs fautifs). Les critères exigent seulement un message lisible qui nomme le champ.
- **Q11** — Création des données de test : aucune API d'administration avant v2. Hypothèse : fixtures insérées par le test (repository ou SQL) pour produits **et** clients (C9 ne cite que les produits).
- **Q12** — Sérialisation des montants : nombre JSON à 2 décimales (`171.00`, hypothèse de CA21) plutôt que chaîne. Un client JavaScript perdrait le zéro final à la lecture ; à confirmer.
- **Q13** — Doublons : deux requêtes identiques créent deux commandes (CA2) ; pas de clé d'idempotence. Voulu ?
