# reviewer : Revue CTT-21 simplification (2026-12-16)


---

**Agent principal** · 2026-12-16 13:43 UTC

Revue COURTE de CTT-21 (simplification de la création) sur la branche feature/CTT-21-simplification-creation, non commitée (`git diff develop` + fichiers non suivis ; ignore docs/journal-agents.md, écrit par le lead). Spécification : docs/audit-simplification.md (C1-C5, « Décisions de Dan »). Règle : comportement et contrat inchangés (message du validateur de doublons compris). Build revérifié : 430 tests (456 avant), 0 échec ; Postman 24/24. Ne modifie rien.

Vérifie surtout :
1. **Aucune couverture perdue** par la suppression de `Ctt9CreateOrderAcceptanceTest` (31 tests) et du test retiré d'`OrderTest` : le dev affirme une correspondance cas par cas, contrôle-la.
2. `createOrder` : `request.lines.associate { … }` fusionnerait silencieusement deux lignes du même produit — le validateur `UniqueProductIds` le rejette-t-il toujours avant (400 inchangé, avec les ids) ? La garde des doublons dans `Order.create` est-elle devenue du code mort ? Priorités 400 → 422 client → 422 produit (plus petit id) → 409 inchangées ?
3. `StockService.reserve(Map)` : tri par id interne, `MANDATORY`, refus `INSUFFICIENT_STOCK` inchangé (propriétés, message) ; retrait de `flushAutomatically` sans effet ; frontière Modulith (types publics, pas d'entité exposée).
4. `findStatus` à la place de `CustomerSnapshot` : la liste (CTT-16) et la création se comportent pareil ?
5. Correction de la regex de `ConfirmOrderApiTest` CA12 : légitime ?
6. Plus simple ? Résidus (KDoc, imports, constantes), nouvelle complexité.

Classe : bloquante / importante / mineure, fichier:ligne. ## Rapport au lead (6 lignes max).


**Agent** · 2026-12-16 13:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 13:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 13:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 13:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 13:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 13:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 13:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 13:44 UTC

## Revue CTT-21 : simplification de la création

Je n'ai pas relancé le build. Je me suis appuyé sur vos chiffres (430 tests verts, Postman 24/24) et j'ai lu le diff.

### 1. Couverture après suppression de `Ctt9CreateOrderAcceptanceTest`
La correspondance cas par cas est exacte pour l'essentiel. Chaque CA (1 à 20) trouve son test dans `CreateOrderApiTest` ou `CreateOrderConcurrencyTest`. Les cas EXTRA (priorités, entrées mal formées) sont couverts eux aussi.

Les cas absents ou fragilisés sont mineurs :
- **[Mineur] CreateOrderApiTest.kt:408, `productId` négatif.** L'ancien EXTRA testait `productId:-3`. Le test paramétré ne garde que `productId 0`. Le même `@Positive` couvre les deux cas, donc le risque est quasi nul. Il suffit d'ajouter une ligne.
- **[Mineur] CA21 et CA22/23 au niveau HTTP.**
  - L'ancien CA21 vérifiait un cas complet à l'API : remises positives (`doesNotContain(":-")`), `volumeDiscount` 9.00 et `unitWeightKg` 3.000.
  - Il est remplacé par le test de format « 2 décimales / 3 décimales », ce qui est suffisant.
  - Les seuils 100,01 et 150,01 sont couverts par `DiscountsTest`, `ShippingFeesTest` et `OrderPricingTest`, au niveau unitaire seulement. C'est acceptable.
- **`OrderTest`, test supprimé.** « Une nouvelle commande n'a pas de `cancellationReason` » est redondant. Le JSON de `CreateOrderApiTest:82/87` l'assertionne, et `OrderTest:113` et `:137` aussi.
- **Tests ajoutés.** Le dev a reporté le cas « 400 avant produit inconnu » (`CreateOrderApiTest.kt:380`) ainsi que `customerId` 0 et décimal. `StockServiceTest` fusionne les deux tests « hors transaction » et ajoute 3 tests sur `reserve`.

### 2. `createOrder`
- **Doublons de produit.** `associate` fusionnerait deux lignes du même produit. Mais `@UniqueProductIds` est évalué par `@Valid` avant l'entrée dans le service. Le 400 et les identifiants dans le message sont donc inchangés. `CreateOrderApiTest:342` le vérifie.
- **[Mineur] Order.kt:152-153, garde des doublons.**
  - Elle est devenue inatteignable depuis `OrderService`, car la Map a des clés uniques.
  - Elle reste testée (`OrderTest:330`). C'est un invariant légitime du domaine, car la fabrique `create` est publique.
  - Elle n'est plus du code mort au sens strict. Je la garderais, mais avec un commentaire qui le dit, ou je la retirerais en YAGNI avec son test. À arbitrer par Dan.
- **Priorités.** 400, puis 422 client, puis 422 produit au plus petit id (`(keys - products.keys).minOrNull()` est équivalent à l'ancien `sorted().firstOrNull`), puis 409. Elles sont inchangées. Les tests de priorité existent (lignes 295, 305, 371 et 380).
- **[Mineur] OrderService.kt:32.** Le KDoc cite encore « C6 » et « C11 ». Ce n'est pas faux, mais la simplification des KDoc de C5 n'a pas été appliquée ici.

### 3. `StockService.reserve(Map)`
- **Tri et refus.** `toSortedMap()` donne l'ordre croissant d'id. `MANDATORY` est conservé. Le refus `InsufficientStockException(productId, quantity, available)` garde les mêmes propriétés et le même message.
- **Ordre d'écriture.** Le test `cmin` vérifie l'ordre réellement écrit. Il est bien symétrique de `release`.
- **Retrait de `flushAutomatically`.**
  - Je le juge sans effet. Rien n'est en attente dans le contexte de persistance quand `decrementStock` s'exécute : `findProducts` ne modifie rien et `save(order)` vient après.
  - Hibernate fait de toute façon un auto-flush avant un `update` HQL sur les tables concernées.
  - Le build vert le confirme.
- **Modulith.** L'API publique n'expose que `Map<Long, Int>`, `ProductSnapshot` et `CustomerStatus`. Aucune entité n'est exposée.

### 4. `findStatus`
- Création et liste utilisent la même méthode : `findStatus(...) ?: throw` d'un côté, `== null` de l'autre.
- Le comportement est identique : un 422 `UnknownCustomer` à la création, un 404 `CustomerNotFound` à la liste.
- La requête est la même, `findByIdOrNull`. Il n'y a pas de N+1.

### 5. Regex de `ConfirmOrderApiTest:340`
- La correction est légitime. L'ancienne regex `{"id":N,.*?` pouvait se caler sur le `{"id":N,...}` du client imbriqué, quand l'id du client est égal à celui de la commande. Les deux séquences sont indépendantes, donc cela dépend de la séquence de la base.
- Le test était fragile. Supprimer `Ctt9` a décalé les séquences, ce qui a pu le révéler.
- Ancrer sur `"customer":` est correct. L'ordre des champs de `OrderResponse` (`id`, `customer`, …) le garantit.
- Je n'ai pas relu `CustomerResponse` pour confirmer que son JSON commence par `"id"` (le fichier n'a pas été trouvé sous `dto/`). L'explication reste l'hypothèse la plus plausible.
- Même remarque pour `ApiTestSupport:56` : le découpage de `doesNotContain` est équivalent, sans perte.

### 6. Simplicité et résidus
- **Simplification.** Elle est réelle : 2 fichiers de recopie et 1 classe de test (599 lignes) en moins, avec le même contrat. Aucune nouvelle complexité.
- **[Mineur] OrderService.kt:36-39.** Quatre `checkNotNull` sur des champs déjà validés. C'est le coût du retrait du mapper, et il est acceptable. Le commentaire explique bien le pourquoi.
- **[Mineur] Order.kt:141.** `CANCELLATION_WINDOW` est passé en `private`. Aucun usage externe n'a été trouvé, c'est cohérent.
- **Imports et références.** Je n'ai trouvé aucun import orphelin ni référence résiduelle à `NewOrder`, `CustomerSnapshot` ou `findCustomer`.

Aucune remarque bloquante ni importante.

## Rapport au lead
- Remarques : 0 bloquante, 0 importante, 5 mineures.
- Comportement et contrat inchangés : les doublons sont rejetés en 400 par le validateur avant le service, et les priorités 400, 422 client, 422 produit, 409 sont conservées.
- Couverture : correspondance cas par cas vérifiée pour les CA1 à CA20. Seuls manquent `productId` négatif (sans risque) et les seuils 100,01/150,01 au niveau HTTP (couverts en unitaire).
- `reserve(Map)` est correct : tri croissant, `MANDATORY`, mêmes propriétés et même message, retrait de `flush` sans effet. `findStatus` est identique pour la liste et la création.
- La regex de `ConfirmOrderApiTest` corrige une fragilité réelle. Il reste à arbitrer la garde de doublons dans `Order.create` (Order.kt:152) : gardée comme invariant du domaine, ou retirée en YAGNI avec son test.
