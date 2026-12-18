# dev : Corrections de revue CTT-11 (2026-12-16)


---

**Agent principal** · 2026-12-16 00:34 UTC

CTT-11, branche feature/CTT-11-annulation-commande, code non commité en place (ton implémentation). Ne commite rien. Applique ces 2 corrections validées par le lead, rien d'autre :

1. Ordre des verrous (C16-L7 corrigée dans docs/decisions.md) : règle unique « commande d'abord, puis produits par id croissant », compatible avec le futur job CTT-17 (qui verrouille la commande puis les produits). Dans `OrderService.cancelOrder`, ajoute `orderRepository.flush()` juste après `order.cancel(...)` et avant `stockService.release(...)`, avec un commentaire anglais court (pourquoi : verrou de la commande pris avant ceux des produits ; un conflit de version échoue avant de toucher au stock). Corrige le commentaire de `ProductRepository.incrementStock` qui justifiait l'ordre inverse. Adapte le test d'ordre SQL de `CancelOrderApiTest` : l'UPDATE de la commande doit venir en premier, puis un UPDATE par produit (le total reste 2 + n). TDD : modifie d'abord le test, trace le rouge, puis le code.
2. Supprime le test CA8 de `ConfirmOrderApiTest` (doublon de CA7 de `CancelOrderApiTest`, plus complet) ; laisse à sa place un commentaire d'une ligne indiquant que ce cas est couvert par CA7 de CTT-11.

`./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home). ## Rapport au lead (5 lignes max) : fichiers, trace rouge, nombre de tests.


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Bash`* : Read service, repository, decision


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Bash`* : Locate relevant tests


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderApiTest.kt


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-16 00:34 UTC

Test first.


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderApiTest.kt


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderApiTest.kt


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Bash`* : Run lock-order test, expect red


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Bash`* : Show failure message


**Agent** · 2026-12-16 00:34 UTC

Red confirmed. Now the code.


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/repository/ProductRepository.kt


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Bash`* : Find stale lock-order comments


**Agent** · 2026-12-16 00:34 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderConcurrencyTest.kt


**Agent** · 2026-12-16 00:35 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderConcurrencyTest.kt


**Agent** · 2026-12-16 00:35 UTC

> *Outil `Bash`* : Full clean build and count tests


**Agent** · 2026-12-16 00:35 UTC

## Rapport au lead
- **Fichiers modifiés** : `OrderService.kt` (`orderRepository.flush()` juste après `order.cancel(...)`, avec un commentaire, et le KDoc mis à jour), `ProductRepository.kt` (commentaire de `incrementStock` corrigé), `CancelOrderApiTest.kt` (test d'ordre SQL : SELECT, puis UPDATE de la commande, puis un UPDATE par produit, total 2 + n), `ConfirmOrderApiTest.kt` (CA8 supprimé, remplacé par un commentaire d'une ligne qui renvoie à CA7 de CTT-11). Tous dans `<projet>/src/`.
- **Hors périmètre, à valider** : j'ai aussi corrigé le commentaire du test CA8 de `CancelOrderConcurrencyTest.kt`. Il disait que le conflit de version apparaît au commit et que la remise en stock est annulée avec la transaction ; c'est devenu faux avec le flush, et seul le commentaire a changé.
- **Trace rouge** : `a cancellation runs one SELECT, one UPDATE of the order, then one UPDATE per product > 1 product(s) FAILED` (idem pour 3 produits), avec `Expecting actual: "update product p1_0 set stock_quantity=(p1_0.stock_quantity+?) where p1_0.id=?" to start with: "update orders"`. Le test passe après l'ajout du flush.
- **`./gradlew clean build`** : BUILD SUCCESSFUL, 576 tests, 0 échec (la suppression de CA8 et de ses 2 cas retire 2 tests). Rien n'a été commité.
