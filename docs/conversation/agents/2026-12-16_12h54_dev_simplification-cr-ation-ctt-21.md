# dev : Simplification création CTT-21 (2026-12-16)


---

**Agent principal** · 2026-12-16 12:54 UTC

Implémente CTT-21 « Simplification de la création de commande » sur la branche feature/CTT-21-simplification-creation (déjà créée ; ne commite rien, ne change pas de branche). Spécification : docs/audit-simplification.md, points **C1 à C5** et section « Décisions de Dan ». C'est une simplification : **comportement et contrat inchangés** (messages d'erreur compris, y compris celui du validateur de doublons qui nomme les ids : NE PAS l'alléger). Code simple et lisible, sans nouvelle abstraction. Frontières Modulith (CLAUDE.md) respectées.

- C1 : supprime `NewOrder` et `CreateOrderRequestMapper` ; `OrderService.createOrder(request: CreateOrderRequest)` (les champs du DTO restent nullables pour le 400 C11 ; un seul `checkNotNull` lisible au début, pas de `!!`).
- C2 : `StockService.reserve(quantities: Map<Long, Int>)` symétrique de `release` : tri par id et boucle internes ; l'appelant passe `order.lines.associate { it.productId to it.quantity }`. Garde le tri des lignes dans `Order.create` (contrat C10). Adapte `StockServiceTest` (dont un test du tri interne, comme pour `release`) ; si les tests `MANDATORY` de reserve et release sont en double, une version paramétrée.
- C4 : remplace `CustomerSnapshot` par `CustomerService.findStatus(id): CustomerStatus?` (utilisé aussi par la liste : seul le `== null` compte) ; retire `ProductSnapshot.name`.
- C5 : produits inconnus par `minus` puis `minOrNull()` (même priorité : plus petit id inconnu) ; `flushAutomatically` de `decrementStock` : retire-le si `CreateOrderConcurrencyTest` reste vert, sinon justifie-le en une ligne ; KDoc de `Order` : une phrase par méthode, sans liste de numéros de décision, et ajoute une KDoc courte à `Order.create` ; constantes `RESERVATION_DURATION`/`CANCELLATION_WINDOW` en `private` si aucun test ne les lit ; tests unitaires en double d'`OrderTest` retirés seulement s'ils sont strictement couverts ailleurs.
- C3 : supprime `acceptance/Ctt9CreateOrderAcceptanceTest.kt` après comparaison cas par cas avec `CreateOrderApiTest`, `CreateOrderConcurrencyTest` et `OrderTest` ; reporte tout cas propre (en particulier la priorité 400 → 422 → 409 et l'absence de trace technique si elles n'existent pas ailleurs). Ajoute une ligne à `docs/recette/CTT-9-*.md` : tests d'acceptation fusionnés dans les tests du dev (CTT-21), noms historiques.

`./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home) ; si l'échec vient de Testcontainers/Ryuk (incident Docker), relance une fois. ## Rapport au lead (8 lignes max) : fichiers supprimés/modifiés, `git diff --stat develop` (dont production), tests avant/après et pour chaque test retiré le test qui le couvre, `createOrder` final cité, écarts éventuels.


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Bash`* : Read audit spec and list sources


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Bash`* : Read main production files


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Bash`* : Read Order entity and other callers


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Bash`* : Read tests and find usages


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Read`* : <transcripts>


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Bash`* : Read CTT-9 acceptance test


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Bash`* : Read dev create-order tests and support


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Read`* : <transcripts>


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Bash`* : Check pricing thresholds and recette doc


**Agent** · 2026-12-16 12:54 UTC

> *Outil `Bash`* : Baseline clean build and test count


**Agent** · 2026-12-16 12:58 UTC

> *Outil `Bash`* : Write StockServiceTest for reserve(Map), run red


**Agent** · 2026-12-16 13:01 UTC

> *Outil `Bash`* : Minimal reserve(Map) without sort, run tests


**Agent** · 2026-12-16 13:05 UTC

Red on the sort as expected. Now the internal sort and KDoc.


**Agent** · 2026-12-16 13:05 UTC

> *Outil `Bash`* : Add internal sort, rerun StockServiceTest


**Agent** · 2026-12-16 13:08 UTC

> *Outil `Bash`* : Rewrite createOrder (partial), remove NewOrder and mapper, compile


**Agent** · 2026-12-16 13:13 UTC

> *Outil `Bash`* : Finish C1/C4, compile, show createOrder


**Agent** · 2026-12-16 13:13 UTC

> *Outil `Bash`* : Remove flushAutomatically, simplify Order KDoc and constants


**Agent** · 2026-12-16 13:37 UTC

> *Outil `Bash`* : Shorten long lines and review Order diff


**Agent** · 2026-12-16 13:37 UTC

> *Outil `Bash`* : Report acceptance cases, delete acceptance test, run related tests


**Agent** · 2026-12-16 13:38 UTC

> *Outil `Bash`* : Verify executed test counts


**Agent** · 2026-12-16 13:38 UTC

> *Outil `Bash`* : Wrap long test lines, view CTT-8 recette header


**Agent** · 2026-12-16 13:38 UTC

> *Outil `Bash`* : Update recette doc and run full clean build


**Agent** · 2026-12-16 13:39 UTC

> *Outil `Bash`* : Find the failing test


**Agent** · 2026-12-16 13:39 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-16 13:39 UTC

> *Outil `Bash`* : Anchor regex on order objects, rerun clean build


**Agent** · 2026-12-16 13:40 UTC

> *Outil `Bash`* : Diff stat against develop


**Agent** · 2026-12-16 13:40 UTC

> *Outil `Bash`* : Unstage deletions, leave index untouched


**Agent** · 2026-12-16 13:41 UTC

## Rapport au lead

1. **Fichiers.** 3 fichiers de production supprimés (`NewOrder.kt`, `CreateOrderRequestMapper.kt`, `CustomerSnapshot.kt`) et `acceptance/Ctt9CreateOrderAcceptanceTest.kt`. Production modifiée : `OrderService`, `OrderController`, `StockService`, `ProductRepository`, `ProductSnapshot`, `CustomerService`, `Order`. Tests modifiés : `StockServiceTest`, `CreateOrderApiTest`, `OrderTest`, `ApiTestSupport`, `ConfirmOrderApiTest`. Dans `docs/recette/CTT-9-creation-commande.md`, j'ai remplacé la ligne « Tests : » qui pointait vers le fichier supprimé, sur le modèle de CTT-8. Rien n'est commité ni indexé.
2. **`git diff --stat develop`.** 17 fichiers, +116 / −719. Production seule : 10 fichiers, +40 / −88.
3. **TDD.** Rouge pour `reserve(Map)` : `Argument type mismatch: actual type is 'Map<Long, Int>', but 'Long' was expected`. Rouge pour le tri interne : `products are reserved by ascending id whatever the order of the given map() FAILED`, puis vert avec `toSortedMap()`. Rouge pour `findStatus` : `Unresolved reference 'findStatus'`. Les cas repris de l'acceptance sont passés au vert dès le premier lancement : ils décrivent un comportement qui existait déjà.
4. **Tests : 456 avant, 430 après.** Les 31 tests d'acceptance CTT-9 ont été retirés. Le détail des tests qui les couvrent :
   - CA1-9 et CA13-21 : `CreateOrderApiTest`.
   - CA10-12 : `CreateOrderConcurrencyTest`.
   - CA22-23 : `OrderPricingTest`, lignes 4, 5, 12, 15 et 16.
   - Priorité 422 → 409 et 400 → 422 client : déjà dans `CreateOrderApiTest`.
   - J'ai reporté ce qui manquait : le cas 400 → 422 produit (`an invalid request takes precedence over an unknown product`), `customerId` 0 et `customerId` 1.5 dans `invalidBodies`, et `SELECT`/`UPDATE` ajoutés aux mots interdits de `assertProblem`.
   - `OrderTest` : j'ai retiré seulement `a new order has no cancellation reason`. Ce cas est couvert par les tests de confirmation refusée et d'expiration anticipée, qui vérifient `cancellationReason` à null, et par la création côté API.
5. **`StockServiceTest` : 5 tests avant, 8 après.** Les deux tests `MANDATORY` (reserve et release) sont fusionnés en un test paramétré. J'ai ajouté trois tests pour `reserve` : quantités décomptées, refus avec la quantité disponible, tri par id.
6. **C5.** Les produits inconnus sont trouvés par `(quantities.keys - products.keys).minOrNull()`. `flushAutomatically` est retiré et `CreateOrderConcurrencyTest` reste vert (15 sur 15). `CANCELLATION_WINDOW` passe en `private`. `RESERVATION_DURATION` reste publique parce qu'`OrderTest` la lit. Les KDoc de `Order` font une phrase par méthode, et `create` a la sienne.
7. **`createOrder` final** (le message d'erreur des doublons n'a pas changé) :
   ```kotlin
   fun createOrder(request: CreateOrderRequest): OrderResponse {
       val customerId = checkNotNull(request.customerId)
       val shippingZone = checkNotNull(request.shippingZone)
       val quantities = checkNotNull(request.lines)
           .associate { checkNotNull(it.productId) to checkNotNull(it.quantity) }
       val customerStatus = customerService.findStatus(customerId) ?: throw UnknownCustomerException(customerId)
       // findProducts, minOrNull, Order.create(...), stockService.reserve(order.lines.associate { it.productId to it.quantity }), save
   ```
8. **Écarts, à valider :**
   - Je n'ai pas pu faire un seul `checkNotNull`, parce que `productId` et `quantity` des lignes sont aussi nullables. Il en reste un bloc de 3 lignes.
   - J'ai corrigé un défaut dans un test de CTT-10, `ConfirmOrderApiTest` CA12. Sa regex prenait `{"id":49,"status":…}` (le client) pour la commande 49 dès que les ids coïncidaient, ce qui est arrivé quand l'acceptance a été retirée. Elle commence maintenant par `"customer":`.
   - `./gradlew clean build` est vert (430 tests, 0 échec), sans relance. La collection Postman n'a pas été rejouée.
