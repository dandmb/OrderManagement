# dev : Annulation CTT-11 en TDD (2026-12-16)


---

**Agent principal** · 2026-12-16 00:11 UTC

Implémente CTT-11 « Annulation de commande » en TDD (test rouge d'abord, trace l'échec) sur la branche feature/CTT-11-annulation-commande (déjà créée ; ne commite rien, ne change pas de branche). Sources : docs/stories/CTT-11-annulation-commande.md (CA1-CA9, validée), docs/decisions.md (A5, A10, A13, C10, C13, C15b, **C16**, **C16b**), CLAUDE.md. Ne lis pas le PDF.

Le lead exige du code SIMPLE et COMPRÉHENSIBLE, sans abstraction inutile ; suis le modèle de la confirmation (CTT-10) déjà en place : `Order.confirm` + `OrderService.confirmOrder` (`@Transactional`, 3 lignes) + exceptions métier traduites par `ApiExceptionHandler`.

Points imposés :
- `POST /orders/{id}/cancel` sans corps (ignoré) → 200 + contrat C10. Mêmes validations d'URL que `/confirm`.
- `Order.cancel(now)` : vérifications successives **avant toute modification** : statut CANCELLED (toute raison) → `InvalidOrderStatusException` ; puis `!now.isBefore(createdAt + 24 h)` → nouvelle `CancellationWindowExpiredException` (409 `CANCELLATION_WINDOW_EXPIRED`, `orderId`, message « Order {id} can no longer be cancelled: the 24-hour cancellation window ended at {createdAt+24h}. ») ; sinon status CANCELLED, `cancellationReason` CUSTOMER_REQUEST, `reservationExpiresAt` = null (C16b). PENDING échue acceptée (L4).
- `InvalidOrderStatusException` : message générique par action, le plus simple possible (ex. paramètre décrivant l'action/les statuts autorisés) : confirmation inchangée « Order {id} is {status}: only a PENDING order can be confirmed. » ; annulation « Order {id} is {status}: only a PENDING or CONFIRMED order can be cancelled. ».
- C16b dans le code de CTT-10 : le message `RESERVATION_EXPIRED` pour une commande déjà CANCELLED/RESERVATION_EXPIRED calcule l'heure depuis `createdAt + RESERVATION_DURATION` (plus de `checkNotNull(reservationExpiresAt)` dans ce cas) ; adapte les tests CTT-10 si besoin (données de test CA6 : échéance à null).
- `OrderService.cancelOrder` : `@Transactional` ordinaire : charger (fetch join lignes), `order.cancel(now)`, `stockService.release(lignes)`, retourner la réponse.
- `catalog.StockService.release(quantities: Map<Long, Int>)` réintroduit : public à la racine du module, `@Transactional(propagation = MANDATORY)`, produits par id croissant, incrément atomique SQL (`stock = stock + :q`) ; tests (refus hors transaction, rollback de l'appelant annule l'incrément, ordre). Le module order ne touche ni entité ni repository de catalog.
- Concurrence : `@Version` + gestionnaire global existant ; tests CA8 (deux annulations : une 200, l'autre 409, stock rendu une fois) et CA9 (annulation et confirmation : seuls les deux états finaux autorisés) ; codes tolérés selon l'entrelacement.
- CA7 : annuler puis confirmer par l'API → 409 INVALID_ORDER_STATUS (message de confirmation) ; si un test CTT-10 (CA8) passait par des données en base, rejoue-le désormais par l'API.
- Comptage SQL d'une annulation : 2 + nombre de produits (SELECT, UPDATE commande, un UPDATE par produit), test avec 1 et 3 produits.
- Aucune migration.
- Postman : dossier « CTT-11 - Annulation » : 200 (sur une commande créée par une requête précédente ; utilise ou ajoute une variable comme `orderId`), 409 INVALID_ORDER_STATUS (réannulation) avec vérification du `detail`, 404, 400, 405 ; la fenêtre de 24 h est décrite, pas rejouée. Attention à l'ordre avec le dossier CTT-10 (qui confirme `orderId`) : une commande confirmée reste annulable, vérifie que la collection complète reste rejouable de bout en bout. JSON valide.
- `./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home).

Termine par ## Rapport au lead (10 lignes max) : fichiers, `Order.cancel` et `cancelOrder` cités en entier, traces rouge→vert principales, nombre de tests, choix à valider.


**Agent** · 2026-12-16 00:11 UTC

> *Outil `Bash`* : Read story, decisions diff, list source files


**Agent** · 2026-12-16 00:11 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-11-annulation-commande.md


**Agent** · 2026-12-16 00:11 UTC

> *Outil `Bash`* : List source files and grep decisions


**Agent** · 2026-12-16 00:11 UTC

> *Outil `Bash`* : Read main order and catalog code


**Agent** · 2026-12-16 00:11 UTC

Now the tests.


**Agent** · 2026-12-16 00:11 UTC

> *Outil `Bash`* : Read existing unit tests and test support


**Agent** · 2026-12-16 00:11 UTC

> *Outil `Bash`* : Read CTT-10 API and concurrency tests


**Agent** · 2026-12-16 00:11 UTC

> *Outil `Bash`* : Search history for release and recorder usage


**Agent** · 2026-12-16 00:12 UTC

> *Outil `Bash`* : Read OrderResponse and Postman collection outline


**Agent** · 2026-12-16 00:12 UTC

Je commence par le domaine : tests de `Order.cancel` (rouge attendu).


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/entity/OrderTest.kt


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/entity/OrderTest.kt


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Bash`* : Run OrderTest expecting red


**Agent** · 2026-12-16 00:13 UTC

Rouge de compilation. J'ajoute l'exception et un `cancel` vide pour obtenir un rouge comportemental.


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/exception/CancellationWindowExpiredException.kt


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Bash`* : Run OrderTest for behavioral red


**Agent** · 2026-12-16 00:13 UTC

Rouge obtenu (C16b : `AssertionError` sur `checkNotNull` ; annulation : `NotImplementedError`). Implémentation.


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 00:13 UTC

Je garde la comparaison de CTT-10 inchangée (seul le message est concerné par C16b).


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/exception/InvalidOrderStatusException.kt


**Agent** · 2026-12-16 00:13 UTC

Also update the `confirm` KDoc and check other usages of `InvalidOrderStatusException`.


**Agent** · 2026-12-16 00:13 UTC

> *Outil `Bash`* : Find usages and rerun OrderTest


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Bash`* : Check OrderTest results count


**Agent** · 2026-12-16 00:14 UTC

Vert. Je mets à jour le KDoc de `confirm`.


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 00:14 UTC

Étape 2 : `StockService.release` — tests d'abord.


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/catalog/StockServiceTest.kt


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/StockService.kt


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Bash`* : Run StockServiceTest expecting red


**Agent** · 2026-12-16 00:14 UTC

Rouge. Implémentation.


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/StockService.kt


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/repository/ProductRepository.kt


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/StockService.kt


**Agent** · 2026-12-16 00:14 UTC

> *Outil `Bash`* : Drop unused return type and rerun StockServiceTest


**Agent** · 2026-12-16 00:15 UTC

Vert (5 tests). Étape 3 : tests API de l'annulation (CA1–CA7, comptage SQL).


**Agent** · 2026-12-16 00:16 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderApiTest.kt


**Agent** · 2026-12-16 00:16 UTC

Rouge attendu : la route n'existe pas encore.


**Agent** · 2026-12-16 00:16 UTC

> *Outil `Bash`* : Run CancelOrderApiTest expecting red


**Agent** · 2026-12-16 00:16 UTC

> *Outil `Bash`* : Show red failure messages


**Agent** · 2026-12-16 00:16 UTC

Rouge (404, route absente). Service et contrôleur.


**Agent** · 2026-12-16 00:16 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-16 00:16 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/OrderController.kt


**Agent** · 2026-12-16 00:16 UTC

> *Outil `Bash`* : Run CancelOrderApiTest after implementation


**Agent** · 2026-12-16 00:17 UTC

Vert (18 tests). Maintenant C16b dans les données de test CTT-10 et CA8 de CTT-10 rejoué par l'API.


**Agent** · 2026-12-16 00:17 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/TestData.kt


**Agent** · 2026-12-16 00:17 UTC

Now CTT-10's CA8: replayed via the API (replacing the database setup).


**Agent** · 2026-12-16 00:17 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-16 00:17 UTC

> *Outil `Bash`* : Find other test usages of cancelled orders


**Agent** · 2026-12-16 00:17 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-16 00:17 UTC

Étape 4 : concurrence (CA8, CA9, cas strict entrelacé).


**Agent** · 2026-12-16 00:18 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderConcurrencyTest.kt


**Agent** · 2026-12-16 00:18 UTC

Ces tests caractérisent un comportement déjà assuré par `@Version` : pour tracer un rouge, je retire temporairement `@Version` (mutation), puis je le remets.


**Agent** · 2026-12-16 00:18 UTC

> *Outil `Bash`* : Mutation check: run concurrency tests without @Version, then restore


**Agent** · 2026-12-16 00:20 UTC

> *Outil `Bash`* : Show mutation failure, rerun with @Version restored


**Agent** · 2026-12-16 00:22 UTC

Rouge sous mutation (`[200, 200]`), vert une fois `@Version` restauré. Étape 5 : Postman.


**Agent** · 2026-12-16 00:22 UTC

> *Outil `Bash`* : Inspect Postman CTT-10 folder structure


**Agent** · 2026-12-16 00:23 UTC

> *Outil `Bash`* : Add CTT-11 folder to Postman collection and validate JSON


**Agent** · 2026-12-16 00:23 UTC

> *Outil `Bash`* : Show removed lines in Postman diff


**Agent** · 2026-12-16 00:23 UTC

Reformattage indésirable de lignes existantes : je restaure le fichier (non modifié avant moi) et j'insère le dossier textuellement.


**Agent** · 2026-12-16 00:23 UTC

> *Outil `Bash`* : Insert CTT-11 folder textually into the Postman collection


**Agent** · 2026-12-16 00:23 UTC

> *Outil `Bash`* : Inspect collection layout after restore


**Agent** · 2026-12-16 00:23 UTC

> *Outil `Bash`* : Generate and insert the CTT-11 Postman folder without reformatting


**Agent** · 2026-12-16 00:23 UTC

Build complet.


**Agent** · 2026-12-16 00:23 UTC

> *Outil `Bash`* : Run clean build and count tests


**Agent** · 2026-12-16 00:24 UTC

Build vert (578 tests). Vérification de la collection contre l'application locale, si possible.


**Agent** · 2026-12-16 00:24 UTC

> *Outil `Bash`* : Check newman, docker and local app availability


**Agent** · 2026-12-16 00:24 UTC

> *Outil `Bash`* : Start the application locally in background


**Agent** · 2026-12-16 00:24 UTC

> *Outil `Bash`* : Wait for application health endpoint


**Agent** · 2026-12-16 00:24 UTC

> *Outil `Bash`* : Replay the full Postman collection twice with newman


**Agent** · 2026-12-16 00:24 UTC

Collection rejouée deux fois de bout en bout, 0 échec. J'arrête l'application.


**Agent** · 2026-12-16 00:24 UTC

> *Outil `Bash`* : Stop local app and show git status


**Agent** · 2026-12-16 00:25 UTC

## Rapport au lead

CTT-11 est implémentée : `./gradlew clean build` passe avec 578 tests, 0 échec, aucune migration. La collection Postman a été rejouée deux fois de bout en bout contre l'application locale : 24 requêtes, 33 assertions, 0 échec.

1. **Fichiers** (sous `<projet>/src/`) :
   - code créé : `main/.../order/exception/CancellationWindowExpiredException.kt` ;
   - code modifié : `order/entity/Order.kt`, `order/exception/InvalidOrderStatusException.kt` (message générique avec un paramètre `allowed`), `order/service/OrderService.kt`, `order/controller/OrderController.kt`, `catalog/StockService.kt`, `catalog/repository/ProductRepository.kt` (`incrementStock`, sans flush automatique pour que les produits soient verrouillés avant la commande) ;
   - tests créés : `test/.../order/CancelOrderApiTest.kt`, `CancelOrderConcurrencyTest.kt` ;
   - tests modifiés : `OrderTest.kt`, `StockServiceTest.kt`, `ConfirmOrderApiTest.kt`, `support/TestData.kt` (échéance mise à null, C16b) ;
   - Postman : `<projet>/docs/postman/order-management.postman_collection.json`.
2. **`Order.cancel`** :
```kotlin
fun cancel(now: Instant) {
    if (status == OrderStatus.CANCELLED) {
        throw InvalidOrderStatusException(savedId(), status, "only a PENDING or CONFIRMED order can be cancelled")
    }
    val windowEnd = createdAt + CANCELLATION_WINDOW
    if (!now.isBefore(windowEnd)) throw CancellationWindowExpiredException(savedId(), windowEnd)
    status = OrderStatus.CANCELLED
    cancellationReason = CancellationReason.CUSTOMER_REQUEST
    reservationExpiresAt = null
}
```
3. **`cancelOrder`** :
```kotlin
@Transactional
fun cancelOrder(orderId: Long): OrderResponse {
    val order = orderRepository.findWithLinesById(orderId) ?: throw OrderNotFoundException(orderId)
    order.cancel(Instant.now(clock))
    stockService.release(order.lines.associate { it.productId to it.quantity })
    return OrderResponse.from(order)
}
```
4. **Traces rouge → vert** :
   - Domaine : `NotImplementedError at OrderTest.kt:215`. Pour C16b, `AssertionError at OrderTest.kt:177` (le `checkNotNull` sautait), puis 37/37.
   - `release` : `AssertionError at StockServiceTest.kt:61` (pas de refus hors transaction), puis 5/5. L'ordre des produits est vérifié par `cmin`, le numéro de l'instruction dans la transaction PostgreSQL.
   - API : `expected: 200 but was: 404`, puis 18/18. Le comptage SQL donne bien SELECT, un UPDATE par produit, puis UPDATE de la commande (2 + n, vérifié avec 1 et 3 produits).
   - Concurrence : ces tests passaient dès leur écriture, car `@Version` existait déjà. Pour prouver qu'ils peuvent échouer, j'ai retiré `@Version` temporairement : `[200, 200]` au lieu de `[200, 409]`, 6 échecs sur 11. Puis `@Version` remis, tout est vert.
5. **CA8 de CTT-10** : il passe désormais par l'API (instants 10:06 et 10:30), ce qui fait doublon avec CA7 de CTT-11 ; dis-moi si tu préfères n'en garder qu'un.

**À valider** :
- **Incohérences de la story avec C16b** : la ligne C16-L1 parle d'« échéance conservée », et CA7 attend une échéance à `10:15` après annulation. J'ai appliqué C16b (`null`) ; la story est à corriger.
- **Requête Postman ajoutée** au-delà de ta liste : « 409 - Confirmation d'une commande annulée », prévue par la section 6 de la story.
