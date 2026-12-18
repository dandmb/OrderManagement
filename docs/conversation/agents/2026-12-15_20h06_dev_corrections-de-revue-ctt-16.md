# dev : Corrections de revue CTT-16 (2026-12-15)


---

**Agent principal** · 2026-12-15 20:06 UTC

CTT-16 (GET /customers/{id}/orders), branche feature/CTT-16-liste-commandes-client, code non commité déjà en place (ton implémentation précédente : CustomerOrderController, CustomerOrdersQuery, OrderService.listCustomerOrders, CustomerOrdersApiTest, SqlStatementRecorder). Ne commite rien. Applique en TDD (test rouge d'abord, trace l'échec) les corrections arbitrées par le lead :

1. BLOQUANT. Spring remplit CustomerOrdersQuery depuis les paramètres de requête avant les variables de chemin, puis les en-têtes en dernier recours. Constats reproduits : `GET /customers/1/orders?id=3` liste les commandes du client 3 (et `/customers/999/orders?id=3` → 200 au lieu de 404) ; l'en-tête `Size: 1` donne size=1, `Size: 0` donne 400. Exigé : l'identifiant client provient UNIQUEMENT du chemin, `page`/`size` UNIQUEMENT des paramètres de requête ; tout autre source est ignorée (`?id=` traité comme paramètre inconnu, Q8). Conserver le cumul de toutes les erreurs (Q7/CA9 : id invalide + size invalide → les deux erreurs). Choisis le mécanisme le plus simple et local au contrôleur (ex. contrôle des sources dans l'@InitBinder existant, binder restreint, ou construction explicite de l'objet depuis @PathVariable String + @RequestParam String puis validation unique) ; justifie-le en 2 lignes. Tests : `?id=` d'un autre client ignoré (seules les commandes du client du chemin ; et client inexistant du chemin + `?id=` existant → 404) ; en-têtes `Page`/`Size` ignorés (valeurs par défaut).
2. OrderService : remplacer `ids.mapNotNull { orders[it] }` par `orders.getValue(it)` (fail fast).
3. Test : paramètre inconnu `?sort=foo` → 200, tri fixe inchangé.
4. `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)` sur la lecture de la liste, avec un commentaire anglais court : comptage et page doivent lire le même instantané PostgreSQL ; pas de test de concurrence.
5. SqlStatementRecorder : commentaire indiquant l'hypothèse (requêtes de tous les threads ; valable tant qu'aucun job de fond ne tourne pendant le test, à revoir avec le job d'expiration CTT-17).

Ne touche pas aux autres comportements ni à la collection Postman (sauf si une requête existante devient fausse). `./gradlew clean build` vert avec JDK 21 (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home). Termine par ## Rapport au lead (10 lignes max) : fichiers modifiés, traces rouge→vert, nombre de tests.


**Agent** · 2026-12-15 20:06 UTC

> *Outil `Bash`* : Read current CTT-16 code


**Agent** · 2026-12-15 20:06 UTC

> *Outil `Bash`* : Read API test


**Agent** · 2026-12-15 20:07 UTC

> *Outil `Bash`* : Read exception handler, find Spring jars


**Agent** · 2026-12-15 20:07 UTC

> *Outil `Bash`* : Extract Spring binder sources


**Agent** · 2026-12-15 20:07 UTC

> *Outil `Bash`* : Read binder implementation


**Agent** · 2026-12-15 20:08 UTC

> *Outil `Bash`* : Locate construct/validate in DataBinder


**Agent** · 2026-12-15 20:08 UTC

> *Outil `Bash`* : Read construct and validate


**Agent** · 2026-12-15 20:08 UTC

> *Outil `Bash`* : Read ServletRequestDataBinder


**Agent** · 2026-12-15 20:09 UTC

> *Outil `Bash`* : Check MethodArgumentNotValidException constructors


**Agent** · 2026-12-15 20:10 UTC

> *Outil `Bash`* : Check binding-failure skip in validator


**Agent** · 2026-12-15 20:11 UTC

> *Outil `Bash`* : Check OpenAPI tests and Postman requests


**Agent** · 2026-12-15 20:11 UTC

> *Outil `Bash`* : Check OpenAPI test content


**Agent** · 2026-12-15 20:11 UTC

> *Outil `Bash`* : Add new tests and run them (expect red)


**Agent** · 2026-12-15 20:13 UTC

> *Outil `Bash`* : Show failure messages


**Agent** · 2026-12-15 20:13 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/CustomerOrderController.kt


**Agent** · 2026-12-15 20:13 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/CustomerOrdersQuery.kt


**Agent** · 2026-12-15 20:13 UTC

Now the BindException handler in ApiExceptionHandler, sharing the mapping with `handleMethodArgumentNotValid`.


**Agent** · 2026-12-15 20:14 UTC

> *Outil `Bash`* : Add BindException handler, rerun tests


**Agent** · 2026-12-15 20:14 UTC

> *Outil `Bash`* : Fix compile errors and rerun


**Agent** · 2026-12-15 20:15 UTC

> *Outil `Bash`* : Apply service and recorder edits


**Agent** · 2026-12-15 20:15 UTC

> *Outil `Bash`* : Run full clean build and count tests


**Agent** · 2026-12-15 20:16 UTC

## Rapport au lead

1. **Ce qui a été fait.** Les 5 corrections sont appliquées et `./gradlew clean build` passe avec le JDK 21 : 483 tests, 0 échec (30 dans `CustomerOrdersApiTest`). Rien n'a été commité, la collection Postman n'a pas été touchée.
2. **Mécanisme choisi (point 1).** Le contrôleur reçoit `@PathVariable id: String`, `@RequestParam page: String?` et `size: String?`, puis construit et valide lui-même l'objet avec un `DataBinder` limité à ces trois valeurs. Justification : `@InitBinder` permet de couper les en-têtes (`setHeaderPredicate`), mais Spring 7.1 ne permet pas de faire passer le chemin avant un `?id=`. Seule la construction explicite garde les sources fermées tout en conservant les conversions, les messages et le cumul des erreurs.
3. **Fichiers modifiés :**
   - `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/CustomerOrderController.kt`
   - `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/CustomerOrdersQuery.kt`
   - `<projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt`
   - `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt` (points 2 et 4)
   - `<projet>/src/test/kotlin/com/carbookr/ordermanagement/support/SqlStatementRecorder.kt` (point 5)
   - `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CustomerOrdersApiTest.kt`
4. **Rouge 1, `?id=` d'un autre client :** `Expecting actual: [3L] to contain exactly (and in same order)` ; le test couvre aussi client inexistant + `?id=` existant → 404. Vert après le nouveau mécanisme.
5. **Rouge 2, en-têtes `Page`/`Size` :** `expected: 0 but was: 1` (`Page: 1` était lu). Vert après le nouveau mécanisme.
6. **Tests verts dès le départ :** `?sort=foo` (point 3) et le cumul id invalide + page/size invalides ; ils servent de garde-fous pendant la refonte. Les points 2, 4 et 5 sont un refactor ou des commentaires, donc sans test rouge, conformément à la consigne.
7. **À valider (a) :** j'ai ajouté dans `ApiExceptionHandler` (module `shared`) un handler `BindException`, qui reprend le formatage du 400 existant.
8. **À valider (b) :** `CustomerOrdersQuery` accepte désormais `id: Long?`, avec une valeur de repli 0 jamais utilisée, pour que page et size soient validés même quand l'id ne se convertit pas. Les conversions passent par `DefaultConversionService`, qui applique les mêmes règles texte → nombre que MVC.
9. **À valider (c), non testé :** `?page=1&page=2` donne probablement « 1,2 », donc un 400. Dans OpenAPI, les trois paramètres sont déclarés `integer` via `@Parameter`/`@Schema`, mais je n'ai pas vérifié le rendu de `/v3/api-docs`.
