# dev : Verrou de l'annulation CTT-19 (2026-12-16)


---

**Agent principal** · 2026-12-16 02:53 UTC

Implémente CTT-19 « Verrouillage pessimiste de l'annulation » en TDD (test rouge d'abord, trace l'échec) sur la branche feature/CTT-19-verrou-annulation (déjà créée ; ne commite rien, ne change pas de branche). Sources : docs/stories/CTT-19-verrou-annulation.md (CA1-CA6, validée), docs/decisions.md (C18, C19, **C20**), CLAUDE.md. Ne lis pas le PDF. Code simple et lisible.

- `OrderService.cancelOrder` : utilise `orderRepository.findForUpdateById` (créé en CTT-18) à la place de `findWithLinesById` ; **retire** le `orderRepository.flush()` et son commentaire ; les lignes sont chargées ensuite (comme pour la confirmation). Si `findWithLinesById` n'est plus utilisé nulle part, signale-le (ne le supprime que s'il est vraiment mort ; il sert peut-être à `getOrder`).
- Ne touche ni au contrat, ni aux messages, ni à la règle des 24 h, ni à `@Version` et son gestionnaire.
- `ApiExceptionHandler` : mets à jour le KDoc du gestionnaire de conflit de version : plus de cas résiduel (la confirmation, l'annulation et le job verrouillent la commande) ; c'est un filet de sécurité.
- Tests : réécris CA8/CA9 de `CancelOrderConcurrencyTest` (CTT-11) et CA9 de `ReservationExpiryConcurrencyTest` (CTT-17) selon CA1-CA4 de la story : ordre forcé, un seul résultat attendu. Mets à jour le comptage SQL de l'annulation (2 + n → 3 + n, UPDATE de la commande en dernier, `for no key update` présent). CA6 : un test minimal qui prouve que `@Version` refuse une écriture périmée (par exemple deux lectures de la même commande dans deux transactions, la seconde écriture échoue avec `ObjectOptimisticLockingFailureException`) ; supprime les tests devenus sans objet qui forçaient ce conflit via l'annulation. Prouve le rouge : avec l'ancienne lecture non verrouillée, CA1 doit échouer (CONCURRENT_MODIFICATION au lieu de INVALID_ORDER_STATUS) et le comptage SQL aussi.
- Attentes bornées, nettoyage, pas d'interblocage. Aucune migration ; Postman inchangé.
- `./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home).

## Rapport au lead (8 lignes max) : fichiers, `cancelOrder` final cité, SQL généré, traces rouge→vert, nombre de tests, ce qui reste utile ou mort.


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Bash`* : Read story, decisions, list sources


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-19-verrou-annulation.md


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Bash`* : Locate C20 and list sources


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/repository/OrderRepository.kt


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderConcurrencyTest.kt


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderConcurrencyTest.kt


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpiryConcurrencyTest.kt


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Bash`* : Find usages of related symbols


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderApiTest.kt


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderApiTest.kt


**Agent** · 2026-12-16 02:53 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/TestData.kt


**Agent** · 2026-12-16 02:54 UTC

> *Outil `Bash`* : Read StockService, job, Order signatures


**Agent** · 2026-12-16 02:54 UTC

Les tests d'abord : réécriture de `CancelOrderConcurrencyTest`.


**Agent** · 2026-12-16 02:54 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderConcurrencyTest.kt


**Agent** · 2026-12-16 02:54 UTC

> *Outil `Bash`* : Read OrderResponse fields


**Agent** · 2026-12-16 02:54 UTC

Maintenant CA4 dans `ReservationExpiryConcurrencyTest` (remplace CA9a, CA9b et CA9 répété).


**Agent** · 2026-12-16 02:55 UTC

> *Outil `Bash`* : Replace CA9 tests with CTT-19 CA4 tests


**Agent** · 2026-12-16 02:55 UTC

Puis CA5 (comptage SQL) dans `CancelOrderApiTest`.


**Agent** · 2026-12-16 02:55 UTC

> *Outil `Bash`* : Replace SQL count test with CA5 tests


**Agent** · 2026-12-16 02:55 UTC

Rouge attendu avec l'ancien code.


**Agent** · 2026-12-16 02:55 UTC

> *Outil `Bash`* : Run new tests against old code (red)


**Agent** · 2026-12-16 02:55 UTC

> *Outil `Bash`* : Extract failure messages


**Agent** · 2026-12-16 02:55 UTC

Rouge conforme (CA1, CA2, CA4a : `CONCURRENT_MODIFICATION` ; CA5 : 4 au lieu de 5, 3 au lieu de 4). Passage au vert.


**Agent** · 2026-12-16 02:56 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-16 02:56 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-16 02:56 UTC

> *Outil `Bash`* : Run targeted tests after the fix (green)


**Agent** · 2026-12-16 02:56 UTC

> *Outil `Bash`* : Full clean build and count tests


**Agent** · 2026-12-16 02:57 UTC

## Rapport au lead

1. **Ce qui a été fait** : CTT-19 est implémentée et `./gradlew clean build` passe : 595 tests, 0 échec, 0 ignoré. Rien n'a été commité, aucune migration, Postman inchangé.
2. **Fichiers modifiés** :
   - `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt` (KDoc et corps de `cancelOrder`) ;
   - `<projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt` (KDoc seul : le 409 est un filet de sécurité, plus aucun chemin connu ne le produit) ;
   - les tests `CancelOrderConcurrencyTest.kt` (réécrit), `ReservationExpiryConcurrencyTest.kt` et `CancelOrderApiTest.kt`, dans `src/test/kotlin/com/carbookr/ordermanagement/order/`.
3. **`cancelOrder` final** : `val order = orderRepository.findForUpdateById(orderId) ?: throw OrderNotFoundException(orderId)` ; `order.cancel(Instant.now(clock))` ; `stockService.release(order.lines.associate { it.productId to it.quantity })` ; `return OrderResponse.from(order)`. Le `flush()` et son commentaire sont retirés.
4. **SQL généré (3 + n requêtes)** : lecture de la commande seule, sans jointure et avec `for no key update` ; lecture de ses lignes ; une mise à jour de stock par produit ; mise à jour de la commande en dernier. Cela fait 5 requêtes pour 2 produits et 4 pour 1. Avant : 2 + n, avec la jointure et l'UPDATE de la commande en 2e position.
5. **Rouge → vert** : avec l'ancienne lecture non verrouillée, CA1, CA2 et CA4a recevaient `CONCURRENT_MODIFICATION` au lieu du résultat attendu. CA1 et CA4a : `expected: "INVALID_ORDER_STATUS" but was: "CONCURRENT_MODIFICATION"`. CA2 : `expected: 200 but was: 409`. Le comptage SQL échouait aussi (`Expected size: 5 but was: 4`, et `4 but was: 3` pour un produit). Tout est vert après la correction.
6. **Tests passés au vert d'emblée** : CA3 et CA4b, car l'ancien `flush()` posait déjà le verrou sur la ligne. CA6 aussi : il vérifie un mécanisme existant (`@Version`), sans changement de code. Pour le faire échouer, il aurait fallu retirer `@Version`.
7. **Tests supprimés** : CA8 et CA9 répétés de CTT-11 avec le test qui forçait le conflit de version via l'annulation, et CA9 / CA9a / CA9b de CTT-17. L'ancien test paramétré « 2 + n » est remplacé par deux tests CA5.
8. **Choix à valider** : CA4 est découpé en deux tests (CA4a et CA4b), un par commande. CA6 est placé dans `CancelOrderConcurrencyTest` et la seconde transaction y est une confirmation. `findWithLinesById` n'est pas mort : `getOrder` l'utilise encore, je l'ai donc gardé.
