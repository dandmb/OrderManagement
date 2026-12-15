# CTT-16 — F3b : liste paginée des commandes d'un client (GET /customers/{id}/orders)

Statut : révision 2 (pagination), à valider par Dan. Branche : `feature/CTT-16-liste-commandes-client`.
Sources : `docs/decisions.md` (A7c, A8, A12 corrigée : liste **paginée**, C2 à C5, C7, C9 à C13, codes d'erreur et erreurs du framework, choix techniques « Index » et « N+1 »), `docs/stories/CTT-15-consultation-commande.md` (contrat de commande et traitement des identifiants d'URL repris comme acquis), `CLAUDE.md`.

## 1. User story

En tant que **client de l'API Carbookr** (appelant de `GET /customers/{id}/orders`),
je veux **lister page par page les commandes d'un client, de la plus récente à la plus ancienne**,
afin de **parcourir l'historique de ce client tel qu'il a été enregistré, sans voir les commandes des autres clients et sans charger tout l'historique d'un coup**.

Périmètre : `GET /customers/{id}/orders` uniquement (lecture paginée, 200, erreurs 404 et 400, ordre, absence de N+1).

## 2. Règles applicables

| Réf. | Règle appliquée dans cette story |
|---|---|
| A12 (corrigée) | Liste **paginée**, triée par `createdAt` décroissant puis `id` décroissant. Client inconnu → 404. Les détails de pagination sont proposés en section 3 (la décision C14 correspondante n'existe pas encore dans `decisions.md`). |
| C5 | Client inconnu dans l'URL → **404 `CUSTOMER_NOT_FOUND`** (et non 422 `UNKNOWN_CUSTOMER`). |
| C13 (mêmes règles) | Identifiant d'URL non numérique, ≤ 0 ou hors `BIGINT` → 400 `VALIDATION_ERROR`, champ `id` ; propriété `customerId` dans le 404 (Q5 tranchée). |
| C2, C10 | Chaque élément de `content` a le contrat de commande C10 complet, **lignes incluses** (Q2 tranchée) : même corps que `GET /orders/{id}` et que la réponse du `POST`. |
| A7c, A8, C3, C4 | Montants, prix, poids et statut client lus **tels qu'enregistrés**, jamais recalculés. |
| C7 | Identifiants `BIGINT` identity ; sert au départage (Q3 tranchée : `id` décroissant, **sans nouvel index**). |
| C9 | Les tests insèrent leurs clients et produits ; les commandes passent par `POST /orders`. |
| C11, C12 | `ProblemDetail` + `code`, messages en anglais, `errors[{field, message}]` ; 405 avec `code` ; pas de 500 ni de détail technique. |
| Choix techniques | Pas de N+1 (`open-in-view=false`, fetch join / `@EntityGraph`, test qui compte les requêtes) ; index existant `orders(customer_id, created_at DESC)`. |
| CLAUDE.md | Contrôleur mince, DTO de sortie : l'enveloppe est un DTO propre, pas un `Page` Spring exposé ; temps via `Clock`. Le module `order` obtient l'existence du client par l'API racine de `customer`. |
| Q6 tranchée | La liste contient **toutes** les commandes du client, quel que soit leur statut (aujourd'hui seul `PENDING` existe). |

## 3. Décisions de pagination — validées par le lead (2026-12-15), décision C14

Propositions du lead, intégrées aux critères ; elles deviennent une décision (C14) après validation.

| # | Proposition | CA |
|---|---|---|
| P1 | Paramètres de requête `page` (base 0, défaut 0) et `size` (défaut 20, **minimum 1, maximum 100**). | CA5, CA6, CA7 |
| P2 | Tri **fixe** `createdAt` desc puis `id` desc ; aucun paramètre de tri. | CA1, CA2 |
| P3 | Réponse en **enveloppe** `{ "content": [ …commandes C10… ], "page", "size", "totalElements", "totalPages" }` (remplace l'ancienne Q1, tableau brut). `totalPages` = ⌈`totalElements` / `size`⌉, soit 0 si aucune commande. | tous |
| P4 | Page au-delà de la dernière → **200**, `content` vide, totaux corrects. Client connu sans commande → 200, `content` vide, `totalElements` 0, `totalPages` 0. | CA3, CA6 |
| P5 | `page` < 0, `size` < 1, `size` > 100, valeur non numérique → **400 `VALIDATION_ERROR`** avec le champ en cause (`page` ou `size`). | CA7 |
| P6 | Priorité : identifiant d'URL invalide (400) → paramètres invalides (400) → client inconnu (404). Client inconnu → 404 quel que soit `page`. | CA8, CA9 |
| P7 | Pas de N+1 **ni de pagination en mémoire** : nombre de requêtes SQL fixe, **≤ 4** (client, comptage, identifiants de la page, commandes avec lignes), identique pour une page de 1 commande et une page de 10 commandes à plusieurs lignes. | CA11 |

## 4. Conventions des critères

- **Horloge** : `MutableClock`, fixée à `2026-12-15T10:00:00Z` sauf mention contraire ; le test la déplace (y compris vers le passé) entre deux `POST`.
- **Données (C9)** : chaque critère insère ses clients et produits ; `{idK}`, `{idL}`, `{idA}`, `{idO1}`… sont les identifiants générés.
- **Appel par défaut** = sans paramètre : `page` 0, `size` 20.
- **Enveloppe** : « totaux E/P » = `totalElements` E et `totalPages` P. Les dates sont comparées en tant qu'instants ; « identique » = même texte JSON pour un élément.
- Notation : ST = sous-total, RC = remise client, AC = après remise client, RV = remise volume.

## 5. Critères d'acceptation

**CA1 — Tri par date décroissante, isolation entre clients, tri respecté à cheval sur deux pages**
- Given un client K STANDARD et un client L PREMIUM ; un produit A (prix 40,00 ; poids 0,500 kg ; stock 20) ; quatre commandes FRANCE créées par `POST /orders` dans cet ordre (`idO1 < idO2 < idO3 < idOL`) :
  - O1 de K `[ { idA, 1 } ]`, horloge à **10:10:00Z** ; O2 de K `[ { idA, 2 } ]`, horloge à **10:00:00Z** ; O3 de K `[ { idA, 3 } ]`, horloge à **10:05:00Z** ;
  - OL de L `[ { idA, 1 } ]`, horloge à **10:07:00Z** (chronologiquement entre O3 et O1).
- When `GET /customers/{idK}/orders` ; puis `?size=2` (page 0) et `?size=2&page=1` ; puis `GET /customers/{idL}/orders`
- Then **200** ; `Content-Type` JSON ;
  - appel par défaut : `page` 0, `size` 20, totaux **3/1**, `content` = **O1, O3, O2** (10:10, 10:05, 10:00 : ordre ni par `id` croissant ni décroissant, il prouve le tri sur `createdAt`) ; `reservationExpiresAt` 10:25, 10:20, 10:15 ; `amount.total` **40.00**, **116.00**, **80.00** ;
  - `size=2` : page 0 = **[O1, O3]**, page 1 = **[O2]**, totaux **3/2** dans les deux réponses ;
  - OL n'apparaît dans aucune page de K ; la liste de L : `content` = **[OL]** (`customer.status` `PREMIUM`, total **38.00**), totaux 1/1.
- Calcul : O1 : ST 40,00 ; 0,500 kg → port 0,00 ; total 40,00. O2 : ST 80,00 ; 1,000 kg non > 1 → port 0,00 ; AC 80,00 non > 100 → RV 0 ; total 80,00. O3 : ST 120,00 ; 1,500 kg → port 2 × ⌈1,500 − 1⌉ = 2,00 (ST 120,00 ≤ 150) ; AC 120,00 > 100 → RV = 6,00 ; total = 120,00 − 6,00 + 2,00 = **116,00**. OL : ST 40,00 ; RC 5 % = 2,00 ; AC 38,00 ; RV 0 ; port 0 ; total **38,00**. Pages : ⌈3 / 2⌉ = 2.

**CA2 — Départage à date identique, y compris à la frontière de deux pages (Q3)**
- Given un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 10) ; quatre commandes FRANCE `[ { idA, 1 } ]` créées dans cet ordre (`idOa < idOb < idOc < idOd`) : Oa et Ob à **10:00:00.000000Z** (même instant), Oc à **10:00:00.000001Z** (+1 µs), Od à **09:59:59.999999Z** (−1 µs)
- When `GET /customers/{idK}/orders?size=2` (page 0), puis `?size=2&page=1`, puis l'appel par défaut deux fois
- Then 200 ; ordre global **Oc, Ob, Oa, Od** : date décroissante (Oc la plus récente ; Od la plus ancienne bien qu'elle ait le plus grand `id`), puis `id` décroissant pour Oa / Ob ; page 0 = **[Oc, Ob]**, page 1 = **[Oa, Od]** (Ob et Oa, à égalité de date, sont séparées par la frontière de page : jamais de doublon ni d'oubli) ; totaux **4/2** ; les deux appels par défaut sont identiques ; chaque `amount.total` = **10.00**.
- Calcul : ST 10,00 ; RC 0 ; AC 10,00 non > 100 → RV 0 ; 0,100 kg → port 0 ; total 10,00. Pages : ⌈4 / 2⌉ = 2.

**CA3 — Client connu sans commande : 200, contenu vide**
- Given un client K STANDARD sans commande ; un client L avec une commande
- When `GET /customers/{idK}/orders`
- Then **200** (et non 404) ; corps = `{ "content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0 }` ; la commande de L n'apparaît pas.

**CA4 — Chaque élément de `content` respecte C10, identique à `GET /orders/{id}`**
- Given l'horloge à **2026-12-15T10:00:00.123456789Z** ; un client K PREMIUM ; produit A (prix 40,00 ; poids 0,500 kg ; stock 10) ; produit B (prix 25,00 ; poids 0,300 kg ; stock 5), `idA < idB` ; une commande FRANCE créée avec les lignes dans l'ordre B puis A : `[ { idB, 1 }, { idA, 2 } ]`
- When `GET /customers/{idK}/orders` et `GET` sur l'en-tête `Location` du POST
- Then 200 ; totaux 1/1 ; `content` a **1 élément** dont le texte JSON est **identique** au corps du `GET /orders/{id}` et du POST :
  - `status` `PENDING`, `shippingZone` `FRANCE`, `customer` = `{ id: {idK}, status: "PREMIUM" }` ;
  - `lines` par `productId` croissant : A (2, 40.00, 0.500, 80.00) puis B (1, 25.00, 0.300, 25.00) ;
  - `amount` : subtotal 105.00, customerDiscount 5.25, volumeDiscount 0.00, shippingFee 2.00, total 101.75 ;
  - `createdAt` `2026-12-15T10:00:00.123456Z`, `reservationExpiresAt` `2026-12-15T10:15:00.123456Z` (tronquées) ; aucune entité exposée.
- Calcul : ST = 2 × 40,00 + 25,00 = 105,00 ; poids = 2 × 0,500 + 0,300 = 1,300 kg ; RC = 5,25 ; AC = 99,75 (non > 100 → RV 0,00) ; port = 2 × ⌈0,300⌉ = 2,00 (ST ≤ 150) ; total = 99,75 + 2,00 = **101,75**.

**CA5 — Pagination par défaut : 21 commandes, page de 20**
- Given un client K STANDARD ; un produit A (prix 10,00 ; poids 0,100 kg ; stock 100) ; **21 commandes** `[ { idA, 1 } ]` créées à une minute d'écart (de 10:00 à 10:20)
- When `GET /customers/{idK}/orders`, puis `?page=1`
- Then 200 ; première réponse : `page` 0, `size` **20**, `content` de **20** commandes (de 10:20 à 10:01, décroissant), totaux **21/2** ; seconde : `page` 1, `size` 20, `content` de **1** commande (celle de 10:00), totaux 21/2 ; les deux pages réunies = 21 commandes distinctes ; chaque `total` = 10.00.
- Calcul : ⌈21 / 20⌉ = 2 pages ; page 1 = 21 − 20 = 1 commande ; total par commande : ST 10,00, port 0, total 10,00.

**CA6 — Bornes valides de `page` et `size`, page au-delà de la dernière**
- Given les 21 commandes de CA5
- When `?size=1` (page 0), `?size=1&page=20`, `?size=1&page=21`, `?size=21`, `?size=100`, `?page=2`
- Then toujours **200**, `size` et `page` de la réponse = valeurs demandées :
  - `size=1`, page 0 : 1 commande (la plus récente, 10:20), totaux **21/21** ; page 20 : 1 commande (la plus ancienne, 10:00), totaux 21/21 ;
  - `size=1&page=21` (première page vide) : `content` **vide**, totaux **21/21** ;
  - `size=21` : 21 commandes, totaux **21/1** (taille = total exact) ; `size=100` (maximum) : 21 commandes, totaux 21/1 ;
  - `page=2` (size 20, au-delà de la dernière) : `content` **vide**, `page` 2, totaux **21/2**.
- Calcul : ⌈21 / 1⌉ = 21 ; ⌈21 / 21⌉ = 1 ; ⌈21 / 100⌉ = 1 ; ⌈21 / 20⌉ = 2.

**CA7 — Paramètres invalides : 400 `VALIDATION_ERROR` avec le champ en cause**
- Given un client K existant
- When `?page=-1`, `?page=abc`, `?page=1.5`, `?size=0`, `?size=-1`, `?size=101`, `?size=abc`
- Then pour chacun : **400** ; `code` `VALIDATION_ERROR` ; `errors` contient `{ field: "page" | "size", message }` selon le paramètre fautif ; ni 200, ni 404, ni 500. `size=100` et `page=0` restent valides (CA6).

**CA8 — Client inconnu : 404 `CUSTOMER_NOT_FOUND` (C5), quelle que soit la page**
- Given aucun client `{idX}` (d'abord 9223372036854775807, puis plus grand identifiant client + 1000000)
- When `GET /customers/{idX}/orders`, puis `?page=0&size=5`, puis `?page=3`
- Then chaque fois **404** ; `code` `CUSTOMER_NOT_FOUND` (ni `NOT_FOUND`, ni `UNKNOWN_CUSTOMER`) ; propriété `customerId` = `{idX}` ; `detail` en anglais citant `{idX}` ; aucune donnée modifiée.

**CA9 — Identifiant d'URL invalide : 400 (comme C13) et priorité 400 → 400 → 404**
- When `GET /customers/{valeur}/orders` pour `abc`, `1.5`, `1e3`, `0`, `-1`, `9223372036854775808`
- Then chaque fois **400** `VALIDATION_ERROR`, `errors` contient `{ field: "id", message }`, jamais 404 ni 500.
- When en outre `GET /customers/{idX}/orders?size=0` avec `{idX}` **inexistant** mais valide
- Then **400** `VALIDATION_ERROR` avec le champ `size` (les paramètres invalides priment sur le client inconnu), et non 404. Avec `abc` dans l'URL et `size=0`, la réponse est 400 et `errors` contient `id` (Q7 pour le cumul).

**CA10 — Format des erreurs et méthode non supportée**
- When les requêtes de CA7 à CA9 sont envoyées ; puis `POST /customers/{idK}/orders`
- Then 404 et 400 : `Content-Type` `application/problem+json`, `status` = statut HTTP, `title`, `detail` lisible, `code` ; corps sans trace de pile, sans nom de classe ou de paquet (`Exception`, `com.carbookr`, `org.springframework`), sans SQL. Le `POST` : **405** `METHOD_NOT_ALLOWED` avec `code`, aucune commande créée.

**CA11 — Pas de N+1 ni de pagination en mémoire : requêtes SQL fixes et bornées**
- Given produits P1, P2, P3 (prix 10,00 ; poids 0,100 kg ; stock 100 chacun) ; un client K STANDARD avec **1 commande d'une ligne** `[ { idP1, 1 } ]` ; un client L STANDARD avec **12 commandes de 3 lignes** `[ { idP1, 1 }, { idP2, 1 }, { idP3, 1 } ]` ; toutes créées par `POST /orders` FRANCE ; un compteur d'instructions SQL (statistiques Hibernate ou proxy de datasource) remis à zéro avant chaque `GET`
- When `GET /customers/{idK}/orders` puis `GET /customers/{idL}/orders?size=10`
- Then 200 ; K : 1 élément d'une ligne (total **10.00**), totaux 1/1 ; L : **10 éléments** de 3 lignes (total **30.00** chacun), totaux **12/2** ; le nombre d'instructions SQL du GET de L est **égal** à celui du GET de K et **≤ 4** ; l'instruction qui sélectionne la page est limitée par SQL (clause `LIMIT` / `FETCH FIRST`, visible dans le proxy) et les logs ne contiennent pas l'avertissement Hibernate de pagination en mémoire (`firstResult/maxResults specified with collection fetch`).
- Calcul : K : ST 10,00 ; 0,100 kg → port 0 ; total 10,00. L, par commande : ST = 3 × 10,00 = 30,00 ; AC 30,00 non > 100 → RV 0 ; 0,300 kg → port 0 ; total **30,00**. Pages : ⌈12 / 10⌉ = 2.

## 6. Cas limites

| Limite | Valeur | Résultat | CA |
|---|---|---|---|
| Nombre de commandes | 0 | 200, `content` vide, totaux 0/0 | CA3 |
| Nombre de commandes / taille de page | 20 par défaut ; 21 commandes | 20 + 1, totaux 21/2 | CA5 |
| `size` | 1 ; 21 (= total) ; 100 (max) | 200, totaux 21/21 ; 21/1 ; 21/1 | CA6 |
| `size` | 0 ; -1 ; 101 ; `abc` | 400 `VALIDATION_ERROR`, champ `size` | CA7 |
| `page` | 0 ; dernière (20 pour size 1) ; première vide (21) | 200 ; 1 commande ; `content` vide | CA6 |
| `page` | -1 ; `abc` ; `1.5` | 400, champ `page` | CA7 |
| `createdAt` identique, frontière de page entre les deux | Ob / Oa | `id` décroissant, ni doublon ni oubli | CA2 |
| `createdAt` écart de 1 µs | 10:00:00.000001 / 09:59:59.999999 | l'écart décide, pas l'`id` | CA2 |
| `createdAt` | `.123456789` | `.123456` (troncature, C10) | CA4 |
| Identifiant client | 9223372036854775807 inexistant | 404 `CUSTOMER_NOT_FOUND` | CA8 |
| Identifiant client | 9223372036854775808 ; 0 ; -1 ; `abc` ; `1.5` | 400, champ `id` | CA9 |
| Priorité | client inconnu + `size=0` | 400 (`size`), pas 404 | CA9 |
| Requêtes SQL | page de 1 commande d'1 ligne / page de 10 commandes de 3 lignes | même nombre, ≤ 4 | CA11 |

Non applicables (lecture seule, ni calcul, ni stock, ni délai) : seuils 100,00 / 100,01 et 150,00 / 150,01, poids 1,000 / 1,001 kg (montants lus tels qu'enregistrés ; formats vérifiés par CTT-15 CA4 ; CA1 lit 1,000 kg et 1,500 kg), délais 14 min 59 s / 15 min et 23 h 59 / 24 h, stock exact.

## 7. Hors périmètre

- Paramètre de tri, filtres (statut, dates), pagination par curseur, recherche.
- Confirmation, expiration automatique, annulation et restitution du stock (CTT-10, CTT-17, CTT-11) ; `cancellationReason` sera ajouté au contrat avec la première story qui annule (C13).
- Création et consultation unitaire d'une commande (CTT-9, CTT-15), calcul du montant (CTT-8) : repris comme acquis.
- Sécurité et authentification (v2.0.0) : aucun contrôle de propriétaire en v1.

## 8. Questions ouvertes

Anciennes questions :
- **Q1 — Forme de la réponse : REMPLACÉE.** Le tableau brut n'a plus lieu d'être avec la pagination ; l'enveloppe est proposée en P3.
- **Q2, Q3, Q5, Q6 : tranchées par le lead** (lignes incluses ; `id` décroissant sans nouvel index ; mêmes règles que C13 pour l'identifiant client ; tous les statuts), intégrées ci-dessus.
- **Q4 — Borne SQL : proposition P7, ≤ 4**, à valider avec les autres propositions de la section 3.

Questions restantes :
- **Q7 — Plusieurs erreurs simultanées.** Si l'identifiant d'URL ET un paramètre sont invalides, ou `page` ET `size` le sont, `errors` doit-il lister **toutes** les erreurs ou seulement la première ? La priorité de P6 ne tranche qu'entre catégories. CA9 exige seulement la présence de `id`, CA7 teste un paramètre fautif à la fois.
- **Q8 — Cas non couverts par P1 à P7.** (a) `page` très grand (> 2 147 483 647, hors `int`) : 400 par échec de conversion (cohérent avec Q2 de CTT-15) ou 200 vide ? (b) paramètre vide (`?size=`) ou répété (`?size=1&size=2`) ? (c) paramètres inconnus (`sort`, `foo`) : ignorés ou refusés ? Proposition : ignorés, mais non tranché ; aucun critère ne les teste.
- **Q9 — `page` et `size` de la réponse.** CA6 suppose qu'ils reflètent les valeurs **demandées** (ex. `page` 2 sur une page vide, `size` 100 même avec 21 éléments). À confirmer.

## Rapport au lead

- Fichier mis à jour : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/stories/CTT-16-liste-commandes-client.md` (révision 2, pagination).
- 11 critères (CA1 à CA11). Modifiés : CA1 (enveloppe, tri piégé sur deux pages), CA2 (départage à la frontière de page), CA3, CA4 (enveloppe), CA8 (404 quelle que soit la page), CA9 (400 id et priorité), CA10, CA11 (SQL ≤ 4, `LIMIT`, pas de pagination en mémoire). Ajoutés : CA5 (21 commandes : 20 + 1, totaux 21/2), CA6 (bornes `size` 1/21/100, page au-delà), CA7 (paramètres invalides). L'ancien critère « sans pagination » est supprimé.
- Section 3 « Décisions de pagination proposées » (P1 à P7) à valider ; la décision C14 n'existe pas encore dans `decisions.md`.
- Q1 marquée remplacée ; Q2, Q3, Q5, Q6 tranchées ; Q4 devient P7.
- Questions restantes : Q7 (erreurs cumulées ou première seulement), Q8 (`page` hors `int`, paramètre vide ou répété, paramètres inconnus), Q9 (`page` et `size` renvoyés = valeurs demandées).

## Réponses du lead aux questions restantes (2026-12-15)
- **Q7** → `errors` liste **tous** les paramètres invalides (ex. `?page=-1&size=0` → deux entrées).
- **Q8** → `page`/`size` hors `int` → 400 ; paramètre vide → valeur par défaut ; paramètres inconnus (`sort`…) ignorés ; ces deux derniers cas sont documentés, non testés.
- **Q9** → `page` et `size` de la réponse reprennent les valeurs demandées (ou par défaut), même sur une page vide.
