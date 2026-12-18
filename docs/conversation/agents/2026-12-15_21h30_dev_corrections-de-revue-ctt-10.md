# dev : Corrections de revue CTT-10 (2026-12-15)


---

**Agent principal** · 2026-12-15 21:30 UTC

CTT-10 (confirmation), branche feature/CTT-10-confirmation-commande, code non commité déjà en place (ton implémentation). Ne commite rien. Applique les corrections arbitrées par le lead :

1. `OrderService.confirmOrder` : commentaire anglais explicite (KDoc) : doit être appelée hors de toute transaction, car le `TransactionTemplate` (REQUIRED) rejoindrait une transaction englobante et l'exception levée après coup annulerait l'annulation pour expiration et la libération du stock. Pas de garde-fou ni de REQUIRES_NEW. (Le lead l'a aussi écrit dans C15.)
3. Ajoute un test qui fige le coût SQL du chemin « expirée » : 2 + nombre de produits requêtes (mesure pour 1 produit et pour 3 produits, via les statistiques Hibernate ou le moyen déjà utilisé dans ConfirmOrderApiTest). Écris-le d'abord, vérifie qu'il passe ; pour prouver qu'il détecte une régression, mute temporairement (ex. une lecture par ligne) et trace l'échec, puis annule la mutation.
7. Logs (SLF4J, identifiants seulement) : `info` quand une commande est annulée pour expiration à la confirmation (id de commande, stock rendu) ; `warn` sur un conflit de version (id de commande).
8. `ConfirmOrderConcurrencyTest` : remplacer le `Triple` de `storedOrder` par une petite `data class StoredOrder(...)` ; lignes ≤ 120 caractères.
9. Commentaire du catch de conflit dans OrderService : préciser que l'échec survient au flush ou au commit, et que la transaction perdante est annulée entièrement.

Ne touche à rien d'autre (les points 4 et le message INVALID_ORDER_STATUS sont reportés à CTT-11). `./gradlew clean build` vert avec JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home. Termine par ## Rapport au lead (8 lignes max) : fichiers, trace de la mutation du point 3, nombre de tests.


**Agent** · 2026-12-15 21:30 UTC

> *Outil `Read`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 21:30 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderConcurrencyTest.kt


**Agent** · 2026-12-15 21:30 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-15 21:30 UTC

> *Outil `Read`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/StockService.kt


**Agent** · 2026-12-15 21:30 UTC

> *Outil `Bash`* : Show product repository and existing logger usage


**Agent** · 2026-12-15 21:30 UTC

Point 3 first: write the SQL-cost test for the expired path.


**Agent** · 2026-12-15 21:30 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-15 21:30 UTC

> *Outil `Bash`* : Run new SQL-cost test


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Bash`* : Confirm the new test cases actually ran


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Bash`* : List executed test cases


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Bash`* : Check the failure match


**Agent** · 2026-12-15 21:32 UTC

Green for 1 and 3 products. Now the temporary mutation: one extra read per line during the release.


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/StockService.kt


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Bash`* : Run SQL-cost test against the mutation


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Bash`* : Extract failure messages from the mutation run


**Agent** · 2026-12-15 21:32 UTC

Mutation detected. Reverting it.


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/StockService.kt


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Bash`* : Verify mutation is fully reverted


**Agent** · 2026-12-15 21:32 UTC

Now points 1, 7 and 9 in `OrderService`.


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 21:32 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 21:33 UTC

The info log should only report a committed cancellation, so I'll move it after the transaction. Checking the response shape first.


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Bash`* : Inspect OrderResponse and ConfirmationResult


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 21:33 UTC

Point 8: `StoredOrder` and line lengths in the concurrency test.


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Bash`* : Replace Triple with StoredOrder and wrap long lines


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderConcurrencyTest.kt


**Agent** · 2026-12-15 21:33 UTC

Shortening the two test names (wording only, behaviour unchanged).


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderConcurrencyTest.kt


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderConcurrencyTest.kt


**Agent** · 2026-12-15 21:33 UTC

> *Outil `Bash`* : Check line lengths and run full clean build


**Agent** · 2026-12-15 21:34 UTC

> *Outil `Bash`* : Count tests and check log lines are emitted


**Agent** · 2026-12-15 21:34 UTC

## Rapport au lead
Les 5 corrections arbitrées sont faites. `JAVA_HOME=…/jdk-21.jdk/Contents/Home ./gradlew clean build` passe : **539 tests**, 0 échec, 0 ignoré. Rien n'est commité.

- **Fichiers modifiés (trois)** : `src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt` (points 1, 7, 9), `src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt` (point 3), `src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderConcurrencyTest.kt` (point 8).
- **Point 3** : nouveau test paramétré sur 1 et 3 produits, mesuré avec les statistiques Hibernate déjà utilisées dans `ConfirmOrderApiTest`. Il vérifie `2 + nombre de produits` requêtes et passe dès sa première exécution.
- **Mutation du point 3** : j'ai ajouté temporairement une lecture `findStockQuantity` par produit dans `StockService.release`. Le test échoue alors (`1 product(s) FAILED: expected: 3L but was: 4L` et `3 product(s) FAILED: expected: 5L but was: 8L`). Mutation annulée ensuite.
- **Point 7** : les deux logs apparaissent dans la sortie des tests. Le `warn` donne l'id de commande, l'`info` l'id et le stock rendu (`{143=3}`). Je ne les ai pas couverts par un test, ce n'était pas demandé.
- **À valider (point 7)** : le log `info` est écrit dans `confirmOrder`, après le commit, et non dans la transaction. Ainsi, une annulation annulée ensuite par un conflit n'est jamais loguée.
- **À valider (point 8)** : pour tenir sous 120 caractères, j'ai raccourci le nom de deux tests K7, sans changer leur comportement. J'ai aussi ajouté un petit helper `storedStatusAndReason` à la place des `it.first to it.second`.
- **Points 1 et 9** : KDoc et commentaire en anglais, rédigés comme arbitré. Aucun garde-fou ni `REQUIRES_NEW` ajouté.
