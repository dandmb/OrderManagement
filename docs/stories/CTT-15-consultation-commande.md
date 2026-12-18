# CTT-15 — F3a : consultation d'une commande (GET /orders/{id})

Statut : à valider par Dan. Branche : `feature/CTT-15-consultation-commande`.
Sources : `docs/decisions.md` (A6, A7c, A8, C2, C3, C4, C7, C10, C11, C12, codes d'erreur et erreurs du framework, choix techniques « N+1 »), `docs/stories/CTT-9-creation-commande.md` (contrat de réponse déjà livré, repris comme acquis), `CLAUDE.md`.

## 1. User story

En tant que **client de l'API Carbookr** (appelant de `GET /orders/{id}`),
je veux **consulter une commande par son identifiant**,
afin de **retrouver exactement ce qui a été enregistré à la création (lignes, montants, statut client, échéance de réservation)**, même si le catalogue ou le client ont changé depuis.

Périmètre : `GET /orders/{id}` uniquement (lecture, 200, erreurs 404 et 400, absence de N+1).

## 2. Règles applicables

| Réf. | Règle appliquée dans cette story |
|---|---|
| C2 | Contenu de la réponse : id, client (id + statut), statut, zone, lignes, détail du montant, `createdAt`, `reservationExpiresAt`. |
| C10 | Contrat JSON identique à celui de `POST /orders` : mêmes noms, lignes par `productId` croissant, montants en nombres JSON à 2 décimales, dates ISO-8601 UTC tronquées à la microseconde. |
| A7c | Remises en montants positifs ; montants à 2 décimales ; poids à 3 décimales (à la lecture aussi). |
| A8, C3 | Prix et poids copiés dans la ligne, montants enregistrés à la création : **lus tels quels, jamais recalculés**. |
| C4 | Statut client **copié** dans la commande : lu tel quel, il ne suit pas le client. |
| C7 | Identifiant de commande `BIGINT`. |
| C11 | `VALIDATION_ERROR` avec `errors[{field, message}]` ; identifiant ≤ 0 : voir Q1. Messages en anglais. Propriété d'erreur nommée d'après la ressource (`productId`, `customerId`) : `orderId` proposé (Q3). |
| C12 | Toute erreur porte un `code` (405 et 404 de route inclus) ; erreur imprévue : 500 `INTERNAL_ERROR` sans détail technique. |
| Codes d'erreur | 404 `ORDER_NOT_FOUND` (ressource inexistante) ; framework : 400 `VALIDATION_ERROR` (`/orders/abc`), 404 `NOT_FOUND` (route inconnue), 405 `METHOD_NOT_ALLOWED`. |
| Choix techniques | Pas de N+1 : `open-in-view=false`, `@EntityGraph` / fetch join, test qui compte les requêtes. |
| CLAUDE.md | Contrôleur mince, DTO de sortie (jamais d'entité), `ProblemDetail` + `code`, temps via `Clock`. |

## 3. Conventions des critères

- **Horloge** : `MutableClock`, fixée à `2026-12-15T10:00:00Z` sauf mention contraire.
- **Données (C9)** : chaque critère crée ses propres clients et produits (insérés par le test) ; les commandes sont créées via `POST /orders` (CTT-9). `{idK}`, `{idA}`… désignent les identifiants générés.
- **Modifications après création** : faites par le test directement en base (aucune API d'administration en v1).
- **Corps de référence** : « corps du POST » = corps de la réponse 201 de la création, comparé champ par champ et en texte brut.
- Notation : ST = sous-total, RC = remise client, AC = après remise client, RV = remise volume.

## 4. Critères d'acceptation

**CA1 — Commande existante : 200, corps identique à celui de la création**
- Given l'horloge à **2026-12-15T10:00:00.123456789Z** (nanosecondes non nulles) ; un client K PREMIUM ; un produit A (prix 40,00 ; poids 0,500 kg ; stock 10) ; un produit B (prix 25,00 ; poids 0,300 kg ; stock 5), avec `idA < idB` ; une commande créée par `POST /orders` FRANCE avec les lignes **dans l'ordre B puis A** : `[ { idB, 1 }, { idA, 2 } ]`
- When `GET` sur l'URL de l'en-tête `Location` de la réponse du POST
- Then **200** ; `Content-Type` JSON ; le corps est **identique au corps du POST** (même texte JSON) et vaut :
  - `id` = id du POST, `status` = `PENDING`, `shippingZone` = `FRANCE`, `customer` = `{ id: {idK}, status: "PREMIUM" }` ;
  - `lines` **par `productId` croissant** (A avant B, bien que B soit envoyée en premier) : A `quantity` 2, `unitPrice` 40.00, `unitWeightKg` 0.500, `lineAmount` 80.00 ; B `quantity` 1, `unitPrice` 25.00, `unitWeightKg` 0.300, `lineAmount` 25.00 ;
  - `amount` : subtotal 105.00, customerDiscount 5.25, volumeDiscount 0.00, shippingFee 2.00, total 101.75 ;
  - `createdAt` = `2026-12-15T10:00:00.123456Z` et `reservationExpiresAt` = `2026-12-15T10:15:00.123456Z` : **tronquées** à la microseconde (`.123456`, et non arrondies à `.123457`).
- Calcul : lignes 2 × 40,00 = 80,00 et 1 × 25,00 = 25,00 → ST = 105,00 ; poids = 2 × 0,500 + 0,300 = 1,300 kg ; RC = 105,00 × 5 % = 5,25 ; AC = 99,75 ; RV = 0,00 (99,75 non > 100) ; port FRANCE = 2 × ⌈1,300 − 1⌉ = 2,00 (ST 105,00 ≤ 150) ; total = 99,75 + 2,00 = **101,75**.

**CA2 — Le statut client est lu tel qu'enregistré (C4)**
- Given un client K **STANDARD** ; un produit A (prix 50,00 ; poids 0,500 kg ; stock 10) ; une commande créée par `POST /orders` FRANCE `[ { idA, 1 } ]` ; puis le test passe K à **VIP** en base
- When `GET /orders/{id}`
- Then 200 ; `customer.status` = `STANDARD` ; `amount` = subtotal 50.00 / customerDiscount 0.00 / volumeDiscount 0.00 / shippingFee 0.00 / total **50.00** ; corps identique à celui du POST.
- Calcul : ST = 50,00 ; RC STANDARD 0 % = 0,00 ; AC 50,00 ; RV 0,00 ; 0,500 kg → port 0,00 ; total = 50,00. (Un recalcul avec VIP donnerait RC 5,00 et total 45,00 : c'est ce que le critère interdit.)

**CA3 — Prix, poids et montants sont lus tels qu'enregistrés (C3, A8)**
- Given un client K STANDARD ; un produit A (prix **20,00** ; poids **0,500 kg** ; stock 10) ; une commande créée par `POST /orders` FRANCE `[ { idA, 1 } ]` ; puis le test passe A à prix **30,00** et poids **1,500 kg** en base
- When `GET /orders/{id}`
- Then 200 ; ligne A : `unitPrice` 20.00, `unitWeightKg` 0.500, `lineAmount` 20.00 ; `amount` = subtotal 20.00 / customerDiscount 0.00 / volumeDiscount 0.00 / shippingFee **0.00** / total **20.00** ; corps identique à celui du POST.
- Calcul : ST = 20,00 ; RC 0,00 ; AC 20,00 ; RV 0,00 ; 0,500 kg → port 0,00 ; total = 20,00. (Un recalcul avec le catalogue modifié donnerait ST 30,00 + port 2 × ⌈1,500 − 1⌉ = 2,00, soit 32,00.)

**CA4 — Format à la lecture : 2 décimales conservées, aux seuils 100,00 / 100,01**
- Given un client K STANDARD ; produit A1 (prix **100,00** ; poids **1,000 kg** ; stock 5) ; produit A2 (prix **100,01** ; poids **1,001 kg** ; stock 5) ; deux commandes créées par `POST /orders` FRANCE, l'une `[ { idA1, 1 } ]`, l'autre `[ { idA2, 1 } ]`
- When `GET` de chacune
- Then 200 ; texte brut JSON de la première : `"unitPrice":100.00`, `"unitWeightKg":1.000`, `"lineAmount":100.00`, `"subtotal":100.00`, `"customerDiscount":0.00`, `"volumeDiscount":0.00`, `"shippingFee":0.00`, `"total":100.00` ; de la seconde : `"subtotal":100.01`, `"customerDiscount":0.00`, `"volumeDiscount":5.00`, `"shippingFee":2.00`, `"total":97.01`, `"unitWeightKg":1.001` ; jamais `100`, `0` ou `0.0` ; aucune valeur négative ; corps identiques à ceux des POST.
- Calcul : (1) ST 100,00 ; AC 100,00 (non > 100) ; RV 0,00 ; 1,000 kg non > 1 → port 0,00 ; total 100,00. (2) ST 100,01 ; AC 100,01 (> 100) ; RV = 100,01 × 5 % = 5,0005 → 5,00 ; 1,001 kg → port 2 × ⌈0,001⌉ = 2,00 (ST ≤ 150) ; total = 100,01 − 5,00 + 2,00 = **97,01**.

**CA5 — Commande inexistante : 404 `ORDER_NOT_FOUND`**
- Given aucune commande d'identifiant `{idX}` (ex. `{idX}` = 9223372036854775807, plus grand `BIGINT`, puis `{idX}` = id de la dernière commande + 1000000)
- When `GET /orders/{idX}`
- Then **404** ; `code` = `ORDER_NOT_FOUND` (et non `NOT_FOUND`, réservé aux routes inconnues) ; propriété `orderId` = `{idX}` (proposition, Q3) ; `detail` en anglais citant `{idX}` ; aucune commande créée ni modifiée.

**CA6 — Identifiant non numérique : 400 `VALIDATION_ERROR`**
- When `GET /orders/abc`
- Then **400** ; `code` = `VALIDATION_ERROR` ; `errors` non vide, avec un élément `{ field, message }` qui désigne l'identifiant de l'URL ; pas de 404 ni de 500.
- Variantes, même résultat : `/orders/1.5`, `/orders/1e3`.

**CA7 — Identifiant 0 ou négatif : 400 `VALIDATION_ERROR` (proposition, sous réserve de Q1)**
- When `GET /orders/0` puis `GET /orders/-1`
- Then **400** `VALIDATION_ERROR` avec `errors[{field, message}]` (cohérent avec C11 : « identifiant ≤ 0 » = `VALIDATION_ERROR`). Si Dan tranche pour 404, ce critère devient 404 `ORDER_NOT_FOUND` avec `orderId` = 0 / -1.
- Contre-exemple de la limite : `GET /orders/{id}` avec un identifiant existant (≥ 1) → 200 (CA1).

**CA8 — Performance : pas de N+1 (nombre de requêtes SQL indépendant du nombre de lignes)**
- Given un client K STANDARD ; 20 produits P1 à P20 (prix 10,00 ; poids 0,100 kg ; stock 5 chacun) ; une commande X1 d'une ligne `[ { idP1, 1 } ]` et une commande X20 de 20 lignes (`{ idP1, 1 }` … `{ idP20, 1 }`), toutes deux créées par `POST /orders` FRANCE ; un compteur d'instructions SQL (statistiques Hibernate ou proxy de datasource) remis à zéro avant chaque `GET`
- When `GET /orders/{idX1}` puis `GET /orders/{idX20}`
- Then les deux réponses sont 200 ; X20 renvoie bien **20 lignes** avec `amount` subtotal 200.00 / customerDiscount 0.00 / volumeDiscount 10.00 / shippingFee 0.00 / total **190.00** ; le nombre d'instructions SQL du GET de X20 est **égal** à celui du GET de X1 et **≤ 2** (valeur proposée : Q6).
- Calcul X20 : ST = 20 × 1 × 10,00 = 200,00 ; RC 0,00 ; AC 200,00 ; RV = 200,00 × 5 % = 10,00 ; poids 2,000 kg mais ST brut 200,00 > 150 → port offert 0,00 ; total = 200,00 − 10,00 = **190,00**. (X1 : ST 10,00, total 10,00.)

**CA9 — Erreurs : `ProblemDetail` avec `code`, sans trace technique**
- Given les situations de CA5 (404) et CA6 (400)
- When chaque requête est envoyée
- Then pour chaque réponse : `Content-Type` = `application/problem+json` ; `status` égal au statut HTTP ; `title` ; `detail` non vide et lisible ; `code` (`ORDER_NOT_FOUND`, `VALIDATION_ERROR`) ; le corps ne contient ni trace de pile, ni nom de classe ou de paquet (`Exception`, `com.carbookr`, `org.springframework`), ni fragment SQL ; aucune réponse 500.

**CA10 — Route inconnue et méthode non supportée : codes du framework, distincts de `ORDER_NOT_FOUND`**
- When `GET /orders/1/inconnu` ; puis `DELETE /orders/{id}` sur une commande existante
- Then la première : **404** `NOT_FOUND` (pas `ORDER_NOT_FOUND`) ; la seconde : **405** `METHOD_NOT_ALLOWED` ; dans les deux cas `ProblemDetail` avec `code`, et la commande existante est inchangée.

## 5. Cas limites

| Limite | Valeur | Résultat | CA |
|---|---|---|---|
| Identifiant | 1 ou toute commande existante | 200 | CA1 |
| Identifiant | 9223372036854775807 (max `BIGINT`), inexistant | 404 `ORDER_NOT_FOUND` | CA5 |
| Identifiant | 9223372036854775808 (hors `BIGINT`) | non tranché | Q2 |
| Identifiant | 0 ; -1 | 400 proposé | CA7, Q1 |
| Identifiant | `abc` ; `1.5` | 400 `VALIDATION_ERROR` | CA6 |
| Seuil 100,00 / 100,01 | total lu 100.00 / 97.01 | 2 décimales conservées | CA4 |
| Poids 1,000 / 1,001 kg | port lu 0.00 / 2.00 ; `unitWeightKg` 3 décimales | idem | CA4 |
| Microseconde | `.123456789` → `.123456` (troncature) | lecture = réponse du POST | CA1 |
| Nombre de lignes | 1 ligne / 20 lignes | même nombre de requêtes SQL | CA8 |

Non applicables à cette story (la lecture ne dépend ni de l'horloge ni du stock) : seuil 150,00 / 150,01 (déjà lu via CTT-9 CA23 ; la lecture applique les mêmes règles de format que CA4), délais 14 min 59 s / 15 min et 23 h 59 / 24 h (confirmation, annulation), stock exact. Voir Q5 pour la lecture d'une réservation échue.

## 6. Hors périmètre

- Liste des commandes d'un client `GET /customers/{id}/orders`, 404 `CUSTOMER_NOT_FOUND` (CTT-16).
- Confirmation (`POST /orders/{id}/confirm`), expiration automatique (job de 60 s), annulation et restitution du stock : aucune écriture dans cette story ; les cas de lecture d'une commande `CONFIRMED` ou `CANCELLED` sont à couvrir dans ces stories (voir Q4).
- Sécurité et authentification (v2.0.0) : **aucun contrôle de propriétaire en v1**, toute commande est lisible par son identifiant.
- Pagination, filtres, ETag / cache HTTP, `@Version` exposé.
- Calcul du montant (CTT-8) : repris comme acquis, la lecture ne recalcule rien.

## 7. Questions ouvertes — tranchées par le lead (2026-12-15)

- **Q1** → identifiant 0 ou négatif : **400 `VALIDATION_ERROR`** (invalide, pas inexistant ; cohérent avec C11).
- **Q2** → identifiant hors `BIGINT` : **400 `VALIDATION_ERROR`** (échec de conversion).
- **Q3** → propriété **`orderId`** pour `ORDER_NOT_FOUND` ; champ **`id`** dans `errors[]`.
- **Q4** → contrat C10 inchangé ; `cancellationReason` sera ajouté quand une annulation sera possible (CTT-10, CTT-17, CTT-11).
- **Q5** → une réservation échue non encore traitée est lue **`PENDING`**, comme enregistrée (C3) ; la confirmation tardive est refusée par CTT-10 (A9).
- **Q6** → **≤ 2 requêtes SQL, identiques pour 1 et 20 lignes** ; la technique (jointure ou 2 requêtes) est laissée au dev.

Questions telles que posées par le PO :

- **Q1 — Identifiant 0 ou négatif : 400 ou 404 ?** Proposition : **400 `VALIDATION_ERROR`**. Pour : C11 range déjà « identifiant ≤ 0 » dans `VALIDATION_ERROR` (CTT-9) ; le tableau du framework met « paramètre d'URL invalide » en 400 ; C7 rend un identifiant ≤ 0 impossible, donc invalide plutôt qu'absent ; cohérence entre corps et URL. Contre : 404 évite une validation dédiée (`/orders/0` « n'existe pas » est vrai) ; la limite entre « invalide » et « inexistant » reste discutable. Le CA7 suit la proposition, à valider.
- **Q2 — Identifiant numérique hors `BIGINT`** (9223372036854775808) : 400 `VALIDATION_ERROR` (échec de conversion de type, par analogie avec C12) ou 404 ? Non décidé.
- **Q3 — Noms** : propriété `orderId` pour `ORDER_NOT_FOUND` (par analogie avec `productId` / `customerId` de C11) et nom du champ dans `errors[]` pour l'identifiant d'URL (proposition : `id`). À confirmer.
- **Q4 — Contrat et commandes non `PENDING`** : C2 / C10 n'exposent ni `cancellationReason` (A6) ni date de confirmation / d'annulation. Un `GET` sur une commande `CANCELLED` ne dit donc pas pourquoi. Faut-il étendre le contrat (en CTT-10 / CTT-11 / CTT-17) ? Cette story renvoie le contrat C10 tel quel, sans tester d'autre statut que `PENDING`.
- **Q5 — Réservation échue non traitée** : une commande `PENDING` dont `reservationExpiresAt` est dépassé, avant le passage du job (A9), est lue avec le statut enregistré `PENDING` (proposition, cohérente avec C3 : la lecture ne consulte pas l'horloge). À confirmer.
- **Q6 — Borne exacte du nombre de requêtes SQL** : CA8 exige « égal pour 1 et 20 lignes » et propose « ≤ 2 » (commande + lignes, ou 1 requête avec fetch join, le statut client étant copié dans la commande, C4). La borne définitive est à fixer avec le dev.

## Rapport au lead

- Fichier produit : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/stories/CTT-15-consultation-commande.md`.
- 10 critères d'acceptation (CA1 à CA10) : 200 identique au POST (ordre des lignes, microseconde), statut client et prix/poids figés, format à 2 décimales aux seuils, 404 `ORDER_NOT_FOUND`, 400 non numérique, 400 pour 0/négatif (proposition), N+1, format `ProblemDetail`, 404 `NOT_FOUND` / 405.
- 6 questions ouvertes : Q1 (0 ou négatif : 400 recommandé, argumenté), Q2 (hors `BIGINT`), Q3 (noms `orderId` / champ d'erreur), Q4 (contrat sans `cancellationReason`), Q5 (réservation échue lue `PENDING`), Q6 (borne SQL).
- Aucune règle inventée : les propositions sont signalées et rattachées à une question.
- Les seuils 150,00 / 150,01, les délais et le stock exact sont déclarés non applicables à une lecture (renvois motivés).
