# dev : Liste paginée CTT-16 en TDD (2026-12-15)


---

**Agent principal** · 2026-12-15 18:15 UTC

Story CTT-16 — liste paginée des commandes d'un client (GET /customers/{id}/orders). Branche active : feature/CTT-16-liste-commandes-client (ne change pas de branche, ne commite pas). Répertoire : <projet>.
Story validée : docs/stories/CTT-16-liste-commandes-client.md (CA1 à CA11, section 3 = décision C14, réponses Q7-Q9 en fin de fichier). Décisions : docs/decisions.md (A12, C10, C13, C14, codes d'erreur). Lis CLAUDE.md.
JDK 21 : /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home (défaut = 17). Docker démarré.

Points d'attention :
- Architecture Modulith : la route `/customers/{id}/orders` est servie par le module `order` (c'est une vue des commandes) ; l'existence du client se vérifie via l'API publique `CustomerService` (racine du module customer), jamais via son repository. Aucune dépendance de customer vers order.
- Pagination faite EN BASE, sans HHH90003004 (pas de `JOIN FETCH` + `Pageable` sur la même requête) : 1) page d'identifiants (`ORDER BY created_at DESC, id DESC` + LIMIT/OFFSET) avec comptage, 2) chargement de ces commandes avec leurs lignes (fetch join), puis remise dans l'ordre de la page. ≤ 4 requêtes SQL, nombre fixe : test avec statistiques Hibernate (1 commande vs 10 commandes de 3 lignes) et vérification de l'absence de l'avertissement de pagination en mémoire si c'est simple.
- Index existant `orders(customer_id, created_at DESC)` : pas de nouvelle migration sauf nécessité argumentée.
- Validation des paramètres `page`/`size` (bornes, non numérique, hors int) → 400 VALIDATION_ERROR listant tous les champs en cause ; paramètre vide → défaut ; priorité URL → paramètres → 404 CUSTOMER_NOT_FOUND (propriété customerId). Réutilise l'ApiExceptionHandler existant et OrderResponse.from (aucune duplication de mapping).
- Enveloppe de réponse : DTO dédié `{ content, page, size, totalElements, totalPages }` avec les valeurs demandées.
- TDD (trace rouge → vert par comportement), données créées par le test (C9), nettoyage, volume raisonnable.
- Collection Postman docs/postman/order-management.postman_collection.json : dossier « CTT-16 - Liste d'un client » avec GET {{baseUrl}}/customers/3/orders (200, assertions sur l'enveloppe), page/size explicites, 400 (size=0) et 404 (client 999) ; JSON valide.
Fin : `./gradlew clean build` vert. Termine par « ## Rapport au lead » : fichiers, traces TDD, requêtes SQL mesurées, choix non couverts, nombre de tests, résultat du build.


**Agent** · 2026-12-15 18:15 UTC

Je commence par lire la story, les décisions et le code existant.


**Agent** · 2026-12-15 18:15 UTC

> *Outil `Bash`* : Read story and list source files


**Agent** · 2026-12-15 18:15 UTC

> *Outil `Bash`* : Read decisions and pending diff


**Agent** · 2026-12-15 18:15 UTC

> *Outil `Bash`* : Read main source files of order and customer modules


**Agent** · 2026-12-15 18:15 UTC

> *Outil `Bash`* : Read existing test files and build script


**Agent** · 2026-12-15 18:59 UTC

> *Outil `Bash`* : Read acceptance test, handler test, postman collection, journal


**Agent** · 2026-12-15 19:01 UTC

Je pars sur un nouveau test d'intégration `order/CustomerOrdersApiTest.kt`. Premier comportement : la liste triée, isolée par client, dans l'enveloppe.


**Agent** · 2026-12-15 19:01 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CustomerOrdersApiTest.kt


**Agent** · 2026-12-15 19:01 UTC

> *Outil `Bash`* : Run new test to see it fail


**Agent** · 2026-12-15 19:07 UTC

> *Outil `Bash`* : Show full failure output


**Agent** · 2026-12-15 19:07 UTC

> *Outil `Bash`* : Extract failure message from test report


**Agent** · 2026-12-15 19:07 UTC

Rouge (route inexistante : 404). J'implémente : repository (comptage, page d'identifiants, chargement avec lignes), service, DTO d'enveloppe, contrôleur.


**Agent** · 2026-12-15 19:07 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/repository/OrderRepository.kt


**Agent** · 2026-12-15 19:07 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/OrderPageResponse.kt


**Agent** · 2026-12-15 19:08 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 19:08 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 19:08 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 19:08 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/CustomerOrderController.kt


**Agent** · 2026-12-15 19:08 UTC

> *Outil `Bash`* : Run test after implementation


**Agent** · 2026-12-15 19:08 UTC

Vert. Comportements suivants : départage par `id` (CA2), client sans commande (CA3), élément identique au `GET /orders/{id}` (CA4), pagination par défaut et bornes (CA5, CA6).


**Agent** · 2026-12-15 19:08 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CustomerOrdersApiTest.kt


**Agent** · 2026-12-15 19:08 UTC

Pour obtenir un rouge sur le départage (déjà implémenté), je retire temporairement `, o.id DESC` de la requête.


**Agent** · 2026-12-15 19:09 UTC

> *Outil `Bash`* : Run tests with tie-break removed, then restore


**Agent** · 2026-12-15 19:09 UTC

> *Outil `Bash`* : Mutate service ordering and offset guard, run, restore


**Agent** · 2026-12-15 19:11 UTC

La remise dans l'ordre est prouvée nécessaire. Le test des bornes a échoué sur l'ordre avant d'atteindre `page=Int.MAX_VALUE` ; je reteste la garde seule.


**Agent** · 2026-12-15 19:11 UTC

> *Outil `Bash`* : Mutate offset guard only, run, restore


**Agent** · 2026-12-15 19:11 UTC

Prochains comportements : 404 `CUSTOMER_NOT_FOUND` et validation des paramètres (tests écrits ensemble, rouges attendus distincts).


**Agent** · 2026-12-15 19:12 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CustomerOrdersApiTest.kt


**Agent** · 2026-12-15 19:12 UTC

> *Outil `Bash`* : Add imports and run error tests (expect red)


**Agent** · 2026-12-15 19:13 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/exception/CustomerNotFoundException.kt


**Agent** · 2026-12-15 19:13 UTC

> *Outil `Read`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 19:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 19:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 19:13 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/OrderPageRequest.kt


**Agent** · 2026-12-15 19:13 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/CustomerOrderController.kt


**Agent** · 2026-12-15 19:13 UTC

> *Outil `Bash`* : Run tests after validation implementation


**Agent** · 2026-12-15 19:13 UTC

> *Outil `Bash`* : Inspect failure for empty parameter case


**Agent** · 2026-12-15 19:13 UTC

> *Outil `Bash`* : Print bodies of empty and multi-error cases temporarily


**Agent** · 2026-12-15 19:14 UTC

> *Outil `Bash`* : Remove first draft of page request DTO


**Agent** · 2026-12-15 19:15 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/CustomerOrdersQuery.kt


**Agent** · 2026-12-15 19:15 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/CustomerOrderController.kt


**Agent** · 2026-12-15 19:15 UTC

Maintenant le gestionnaire d'erreurs : un échec de conversion lié (binding failure) doit donner le même message que pour un paramètre d'URL (`must be an integer`), sans détail technique.


**Agent** · 2026-12-15 19:15 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-15 19:15 UTC

> *Outil `Bash`* : Run tests after binding refactor


**Agent** · 2026-12-15 19:15 UTC

> *Outil `Bash`* : Locate spring-context sources jar


**Agent** · 2026-12-15 19:16 UTC

> *Outil `Bash`* : Extract DataBinder source and search validation of ctor args


**Agent** · 2026-12-15 19:16 UTC

> *Outil `Bash`* : Read DataBinder constructor-arg validation code


**Agent** · 2026-12-15 19:16 UTC

> *Outil `Bash`* : Probe Hibernate validateValue on primitive property


**Agent** · 2026-12-15 19:16 UTC

`validateValue` fonctionne. Le blocage est donc côté Spring MVC ; je lis `ModelAttributeMethodProcessor`.


**Agent** · 2026-12-15 19:16 UTC

> *Outil `Bash`* : Read ModelAttributeMethodProcessor.resolveArgument


**Agent** · 2026-12-15 19:17 UTC

> *Outil `Bash`* : Reproduce constructor binding validation in isolation


**Agent** · 2026-12-15 19:17 UTC

Le cas isolé fonctionne avec `LocalValidatorFactoryBean`. Je soupçonne que le validateur MVC de Spring Boot (`ValidatorAdapter`) n'implémente pas `validateValue`. Je vérifie.


**Agent** · 2026-12-15 19:17 UTC

> *Outil `Bash`* : Check Boot ValidatorAdapter for validateValue support


**Agent** · 2026-12-15 19:17 UTC

> *Outil `Bash`* : Remove scratch test and check Boot default validator bean


**Agent** · 2026-12-15 19:17 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/CustomerOrderController.kt


**Agent** · 2026-12-15 19:18 UTC

> *Outil `Bash`* : Run tests with InitBinder validator


**Agent** · 2026-12-15 19:18 UTC

Tout est vert (26). Dernier comportement : CA11, un nombre de requêtes SQL fixe et ≤ 4, la page limitée en SQL, et aucun avertissement de pagination en mémoire.


**Agent** · 2026-12-15 19:18 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CustomerOrdersApiTest.kt


**Agent** · 2026-12-15 19:18 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/SqlStatementRecorder.kt


**Agent** · 2026-12-15 19:18 UTC

> *Outil `Bash`* : Add SQL count test, run with N+1 mutation, restore


**Agent** · 2026-12-15 19:19 UTC

> *Outil `Bash`* : Mutate to in-memory pagination, run, restore


**Agent** · 2026-12-15 19:19 UTC

Aucun échec affiché ; je vérifie que le test a bien tourné sur la version mutée.


**Agent** · 2026-12-15 19:19 UTC

> *Outil `Bash`* : Inspect last test run result


**Agent** · 2026-12-15 19:19 UTC

> *Outil `Bash`* : Search captured output for Hibernate warnings


**Agent** · 2026-12-15 19:19 UTC

Avec la mutation `JOIN FETCH` + `Pageable`, le test passe et aucun avertissement n'apparaît. Je réexécute la mutation en affichant le SQL émis, pour comprendre ce que fait Hibernate 7.4.


**Agent** · 2026-12-15 19:20 UTC

> *Outil `Bash`* : Rerun in-memory mutation printing SQL


**Agent** · 2026-12-15 19:21 UTC

> *Outil `Bash`* : Show end of rewritten fetch-join SQL


**Agent** · 2026-12-15 19:21 UTC

> *Outil `Bash`* : Add fail-on-pagination property and import alias


**Agent** · 2026-12-15 19:22 UTC

Je vérifie rapidement que la documentation OpenAPI expose `id` comme paramètre de chemin et `page`/`size` comme paramètres de requête (test jetable).


**Agent** · 2026-12-15 19:22 UTC

> *Outil `Bash`* : Probe OpenAPI doc for the new endpoint


**Agent** · 2026-12-15 19:22 UTC

La doc est correcte, à un détail près : `page` et `size` y sont marqués `required: true` (propriétés Kotlin non nulles). J'ajoute `required = false`.


**Agent** · 2026-12-15 19:22 UTC

> *Outil `Bash`* : Mark page and size optional in OpenAPI


**Agent** · 2026-12-15 19:22 UTC

Collection Postman : j'ajoute le dossier CTT-16 sur le modèle du dossier CTT-15.


**Agent** · 2026-12-15 19:22 UTC

> *Outil `Bash`* : Inspect CTT-15 Postman folder and file formatting


**Agent** · 2026-12-15 19:22 UTC

> *Outil `Bash`* : Add CTT-16 folder to Postman collection


**Agent** · 2026-12-15 19:22 UTC

> *Outil `Bash`* : Diagnose JSON formatting differences


**Agent** · 2026-12-15 19:23 UTC

Le fichier est formaté à la main. Plutôt que de tout reformater, j'insère le nouveau dossier dans le texte brut, sans toucher au reste.


**Agent** · 2026-12-15 19:23 UTC

> *Outil `Bash`* : Insert CTT-16 folder preserving formatting


**Agent** · 2026-12-15 19:23 UTC

Collection valide (ajouts seuls). Je lance le build complet.


**Agent** · 2026-12-15 19:23 UTC

> *Outil `Bash`* : Run full clean build and count tests


**Agent** · 2026-12-15 19:24 UTC

> *Outil `Bash`* : List changed files and per-class test counts


**Agent** · 2026-12-15 19:24 UTC

## Rapport au lead

`GET /customers/{id}/orders` est en place, conforme à C14, et `./gradlew clean build` passe : 480 tests, 0 échec (453 avant, dont 27 nouveaux dans `CustomerOrdersApiTest`), vérification Spring Modulith comprise. Rien n'a été commité, la branche n'a pas changé.

1. **Fichiers créés** : `CustomerOrderController.kt` (dans `order/controller/`), `CustomerOrdersQuery.kt` et `OrderPageResponse.kt` (dans `order/dto/`), `CustomerNotFoundException.kt` (dans `order/exception/`), `support/SqlStatementRecorder.kt` et `order/CustomerOrdersApiTest.kt` côté tests. **Modifiés** : `OrderRepository.kt`, `OrderService.kt`, `ApiExceptionHandler.kt` (message fixe « must be an integer » pour une valeur non convertible) et la collection Postman (dossier « CTT-16 - Liste d'un client » : 200 par défaut, page/size explicites, 400 avec size=0, 404 sur le client 999 ; JSON valide, ajouts seuls). Aucune migration : l'index existant suffit. Le module `customer` n'est appelé que par `CustomerService.findCustomer`.
2. **Traces TDD (rouge → vert)** :
   - route : `expected: 200 but was: 404` ;
   - départage, `o.id DESC` retiré : `[24L, 22L] to contain exactly [24L, 23L]` ;
   - remise dans l'ordre de la page, retirée : `[47L, 48L, 49L]` au lieu de `[47L, 49L, 48L]` ;
   - garde « offset ≥ total », retirée : `page=2147483647` donne `expected: 200 but was: 500` ;
   - client inconnu : `expected: 404 but was: 200` ;
   - paramètres invalides : `size=0` donnait 500, `size=101` donnait 200, `page=abc` renvoyait un message technique, et `page=abc&size=101` ne listait que `page` ;
   - N+1, lignes chargées sans fetch join : nombres de requêtes différents entre les deux clients.
3. **SQL mesuré** : 4 requêtes pour 1 commande d'une ligne comme pour 10 commandes de 3 lignes (client, comptage, page d'identifiants avec `fetch first ? rows only`, commandes avec lignes). Une page vide en fait 3. Le test exige aussi `fail_on_pagination_over_collection_fetch=true` et l'absence de HHH90003004 dans les logs.
4. **Hibernate 7.4.15** : une requête unique `JOIN FETCH` + `Pageable` est désormais paginée en SQL (sous-requête), sans pagination en mémoire ni avertissement. J'ai gardé les deux étapes demandées. Conséquence : ce test ne peut pas devenir rouge avec cette mutation, il protège seulement contre une régression. Une requête unique (3 SQL) serait possible : à toi de décider.
5. **À valider (a)** : l'`id` du chemin, `page` et `size` sont liés dans un seul objet. C'est nécessaire pour lister toutes les erreurs (Q7) : avec `@Positive` sur la variable de chemin, une erreur de conversion masquait les autres. Effet de bord : `abc` dans l'URL avec `size=0` renvoie les erreurs `id` et `size`, pas seulement `id` (compatible avec CA9).
6. **À valider (b)** : le validateur MVC de Spring Boot 4.2 n'implémente pas `validateValue`, ce qui faisait ignorer `size=101` quand `page=abc`. Correctif local par `@InitBinder` dans ce contrôleur, avec le validateur standard de Boot. Une alternative globale existe (configuration MVC), plus large.
7. **À valider (c)** : `CustomerOrdersQuery` est une classe simple et non une `data class`, pour que `?size=` retombe sur la valeur par défaut. `totalPages` est un `Long`. Dans Swagger, `page` et `size` sont marqués optionnels. Paramètres inconnus ignorés et paramètre vide : seul le second est testé, alors que la consigne disait « documentés, non testés ».
