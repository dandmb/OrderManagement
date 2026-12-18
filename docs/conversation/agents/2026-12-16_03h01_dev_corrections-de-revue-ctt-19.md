# dev : Corrections de revue CTT-19 (2026-12-16)


---

**Agent principal** · 2026-12-16 03:01 UTC

CTT-19, branche feature/CTT-19-verrou-annulation, code non commité en place (ton implémentation). Ne commite rien. Applique ces corrections validées par le lead :

1. Retire les `orderRepository.flush()` manuels des tests de concurrence où une transaction englobante « tient » la commande : CA1, CA2, CA3 de `CancelOrderConcurrencyTest`, CA4b de `ReservationExpiryConcurrencyTest`, et le même cas dans CA1 de `ConfirmOrderConcurrencyTest` (CTT-18). Ces `flush` envoyaient un UPDATE dont le verrou d'écriture masquait le verrou de la lecture : sans eux, seule la lecture verrouillée (`findForUpdateById`) tient la commande. Si un test exige que l'état modifié soit visible après validation, obtiens-le par le commit de la transaction englobante, pas par un flush intermédiaire ; adapte les commentaires (« the order is locked by its read »). **Prouve** que chacun de ces tests est désormais discriminant : retire temporairement `@Lock` de `findForUpdateById`, trace l'échec de chaque test, puis remets `@Lock`.
2. Réintroduis **un seul** test de rafale (job + annulations simultanées sur ~20 commandes, comme l'ancien CA9 de CTT-17) avec des assertions strictes : chaque réponse d'annulation est 200 ou 409 `INVALID_ORDER_STATUS`, **jamais** `CONCURRENT_MODIFICATION` ni 500 ; aucun log « could not be expired » ni « database unavailable » ; stock final exact ; pas d'interblocage (attentes bornées).
3. KDoc de `ProductRepository.incrementStock` : remplace la mention du flush de l'appelant par « No automatic flush needed: the order is already locked by its read (C18, C20). ».

`./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home). ## Rapport au lead (6 lignes max) : tests modifiés, traces d'échec sans `@Lock`, test de rafale, nombre de tests.


**Agent** · 2026-12-16 03:01 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:01 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CancelOrderConcurrencyTest.kt


**Agent** · 2026-12-16 03:01 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpiryConcurrencyTest.kt


**Agent** · 2026-12-16 03:01 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderConcurrencyTest.kt


**Agent** · 2026-12-16 03:01 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:01 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:01 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:02 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:02 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:02 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:02 UTC

Now the ProductRepository KDoc and the burst test.


**Agent** · 2026-12-16 03:02 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/repository/ProductRepository.kt


**Agent** · 2026-12-16 03:02 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpiryConcurrencyTest.kt


**Agent** · 2026-12-16 03:02 UTC

Now the discrimination proof: temporarily removing `@Lock` from `findForUpdateById`.


**Agent** · 2026-12-16 03:02 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:03 UTC

Getting the exact failure reason for each target test from the XML reports.


**Agent** · 2026-12-16 03:03 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:03 UTC

Each target test fails without `@Lock`, and so does the burst test. Restoring `@Lock` and running the full build.


**Agent** · 2026-12-16 03:03 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:04 UTC

## Rapport au lead

- **Flushes retirés, 5 tests** : CA1, CA2 et CA3 de `CancelOrderConcurrencyTest`, CA4b de `ReservationExpiryConcurrencyTest`, CA1 de `ConfirmOrderConcurrencyTest`. Le commentaire devient « nothing flushed: the order is locked by its read ». La commande modifiée devient visible au commit de la transaction englobante, ce qui suffit aux assertions de version. Dans `ConfirmOrderConcurrencyTest`, `orderRepository` ne servait plus à rien et je l'ai retiré. La KDoc de `ProductRepository.incrementStock` est remplacée par le texte demandé.
- **Sans `@Lock`, chaque test échoue** : CA1 annulation, `expected "INVALID_ORDER_STATUS" but was "CONCURRENT_MODIFICATION"`. CA2 et CA3 annulation, ainsi que CA1 confirmation, `Expecting code to raise a throwable.` : la requête ne bloque plus. CA4b, `TimeoutException at ReservationExpiryConcurrencyTest.kt:110` : le passage reste bloqué sur la ligne produit. Le retrait fait aussi échouer CA2, CA3 et CA4 de CTT-18 ainsi que CA4a. `@Lock` est remis en place et `OrderRepository.kt` est identique à l'original (diff vide).
- **Test de rafale** (`ReservationExpiryConcurrencyTest`) : 20 commandes partagent les produits A et B, un passage du job tourne en même temps que les annulations. Chaque réponse doit être 200 ou 409 `INVALID_ORDER_STATUS`, et l'état stocké doit correspondre. Le stock final doit valoir exactement 40 et 20, aucun log « could not be expired » ni « database unavailable » ne doit apparaître, et chaque attente est bornée à 30 s.
- **Il échoue sans `@Lock`** sur les 5 répétitions : 3 fois `CONCURRENT_MODIFICATION`, 2 fois `expected 409 but was 500`.
- **À valider** : j'ai mis ce test en `@RepeatedTest(5)` comme l'ancien CA9. C'est une seule méthode, mais elle compte pour 5 exécutions.
- **`./gradlew clean build`** : BUILD SUCCESSFUL, 600 tests, 0 échec, 0 ignoré. Rien n'est commité.
