# dev : Doublons : retrait et tests CTT-21 (2026-12-16)


---

**Agent principal** · 2026-12-16 14:00 UTC

CTT-21, branche feature/CTT-21-simplification-creation, code non commité en place (ton implémentation). Ne commite rien, ne touche pas à docs/. Corrections validées par le lead, qui exige que le refus des doublons soit **bien testé pour éviter toute fuite** :

1. Retire la vérification des doublons d'`Order.create` (Order.kt, lignes ~152-153 : `duplicates` + `require`) et son test unitaire dans `OrderTest` : elle est inatteignable (le service passe par une `Map`). La règle reste garantie par `@UniqueProductIds` (déclenché par `@Valid` dans le contrôleur) et par la contrainte `uq_order_line_order_id_product_id` en base.
2. Tests de non-fuite, à l'API (`CreateOrderApiTest`) : le test existant « a product appearing twice… » (400, ids dans le detail, stock inchangé, aucune commande) devient paramétré ou est complété par : doublon non adjacent parmi d'autres produits (A, B, A) ; deux produits chacun en double (A, B, A, B : les deux ids dans le detail) ; même produit trois fois ; doublon avec quantités différentes. Pour chacun : 400 `VALIDATION_ERROR` sur `lines`, ids cités, **aucune commande créée, stock de chaque produit inchangé**.
3. Test de la contrainte en base (dernier filet) : une écriture directe de deux `order_line` de la même commande pour le même produit est refusée (`DataIntegrityViolationException` ou équivalent), sans passer par l'API — au niveau repository/JDBC, le plus simple possible.
4. Ajoute `productId` négatif (ex. -3) au test paramétré des corps invalides de `CreateOrderApiTest`.
5. KDoc de `OrderService.createOrder` : une phrase, sans liste de numéros de décision.

Prouve que les tests de non-fuite sont discriminants : retire temporairement `@UniqueProductIds` du DTO, trace les échecs (le service fusionnerait les lignes silencieusement), puis remets l'annotation. `./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ; relance une fois si l'échec vient de Testcontainers/Ryuk). ## Rapport au lead (6 lignes max) : tests ajoutés, traces d'échec sans l'annotation, nombre de tests.


**Agent** · 2026-12-16 14:00 UTC

> *Outil `Read`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 14:00 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderApiTest.kt


**Agent** · 2026-12-16 14:00 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:00 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/entity/OrderTest.kt


**Agent** · 2026-12-16 14:00 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/TestData.kt


**Agent** · 2026-12-16 14:00 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:00 UTC

> *Outil `Read`* : <projet>/src/main/resources/db/migration/V3__create_orders_and_order_lines.sql


**Agent** · 2026-12-16 14:01 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:01 UTC

Imports still used. Now the API tests.


**Agent** · 2026-12-16 14:01 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:01 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderApiTest.kt


**Agent** · 2026-12-16 14:01 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:03 UTC

Green. Now the discrimination proof: removing `@UniqueProductIds` temporarily.


**Agent** · 2026-12-16 14:03 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:07 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:07 UTC

All 5 cases fail with 201, meaning the order was created with the lines silently merged. Restoring the annotation and running the full build.


**Agent** · 2026-12-16 14:07 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:08 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:09 UTC

## Rapport au lead
1. **Code et KDoc :** j'ai retiré `duplicates` + `require` de `Order.create`, ainsi que le test « same product twice » de `OrderTest`. La KDoc de `OrderService.createOrder` tient maintenant en une phrase. Le DTO de requête est identique à HEAD, `@UniqueProductIds` est bien en place.
2. **Tests ajoutés (`CreateOrderApiTest`) :** le test « product twice » est devenu un test paramétré de 5 cas : A,A ; A,B,A ; A,B,A,B (les deux ids dans le detail) ; A×3 ; A×2,B,A×5. Chaque cas vérifie un 400 `VALIDATION_ERROR` sur `lines`, les ids cités, aucune commande créée et le stock inchangé pour les 3 produits. J'ai aussi ajouté le cas « productId negative » (-3) au test paramétré des corps invalides.
3. **Contrainte en base :** un `INSERT` JDBC d'une seconde `order_line` (même commande, même produit) est refusé avec `DataIntegrityViolationException` qui cite `uq_order_line_order_id_product_id`, et il reste une seule ligne. Ce test est passé vert du premier coup, puisque la contrainte existe déjà depuis V3. Je n'ai pas prouvé qu'il échouerait sans elle, car il faudrait modifier une migration commitée.
4. **Sans `@UniqueProductIds` :** les 5 cas de doublon échouent tous avec `[HTTP status code] expected: 400 but was: 201`. La commande est donc créée et les lignes fusionnées sans erreur. L'annotation est remise.
5. **Nombre de tests :** 50 dans `CreateOrderApiTest`, 44 dans `OrderTest`, 435 au total, 0 échec.
6. **Build :** `./gradlew clean build` passe du premier coup. Je n'ai rien commité ni touché dans `docs/`. Fichiers modifiés : `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt`, `.../order/service/OrderService.kt`, `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderApiTest.kt`, `.../order/entity/OrderTest.kt`.
