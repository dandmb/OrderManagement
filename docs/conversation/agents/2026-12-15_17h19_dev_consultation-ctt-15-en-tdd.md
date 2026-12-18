# dev : Consultation CTT-15 en TDD (2026-12-15)


---

**Agent principal** · 2026-12-15 17:19 UTC

Story CTT-15 — consultation d'une commande (GET /orders/{id}). Branche active : feature/CTT-15-consultation-commande (ne change pas de branche, ne commite pas). Répertoire : <projet>.
Story validée : docs/stories/CTT-15-consultation-commande.md (CA1 à CA10, réponses du lead section 7). Décisions : docs/decisions.md (C10 à C13, tableau des codes d'erreur). Lis CLAUDE.md.
JDK 21 : /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home (défaut = 17). Docker démarré.

Périmètre : GET /orders/{id} uniquement, dans le module order existant (contrôleur, service, repository). Réutilise la réponse et le mapping existants de la création (même contrat C10) : aucune duplication de mapping. Rien pour CTT-16 (liste), CTT-10, CTT-17, CTT-11.
Points d'attention :
- lecture en transaction readOnly ; open-in-view=false déjà en place : charge les lignes explicitement (fetch join ou @EntityGraph), ≤ 2 requêtes SQL quel que soit le nombre de lignes, avec un test qui compte les requêtes (statistiques Hibernate ou équivalent) pour 1 et 20 lignes ;
- identifiant non numérique, ≤ 0 ou hors BIGINT → 400 VALIDATION_ERROR avec champ `id` ; inexistant → 404 ORDER_NOT_FOUND avec propriété `orderId` (exception métier sur la base existante BusinessException) ;
- la réponse est celle enregistrée, jamais recalculée ;
- tests : TDD (trace rouge → vert par comportement), données créées par le test (C9), nettoyage comme les tests existants ; volume raisonnable.
- Mets à jour la collection Postman docs/postman/order-management.postman_collection.json : un dossier « CTT-15 - Consultation » avec GET {{baseUrl}}/orders/{{orderId}} (200, avec assertions) et les erreurs 404 ORDER_NOT_FOUND et 400 (id non numérique), avec assertions ; JSON valide.
Fin : `./gradlew clean build` vert. Termine par « ## Rapport au lead » : fichiers, traces TDD, choix non couverts, nombre de requêtes SQL mesuré pour 1 et 20 lignes, nombre de tests, résultat du build.


**Agent** · 2026-12-15 17:19 UTC

> *Outil `Bash`* : Read story, decisions diff, list source files


**Agent** · 2026-12-15 17:19 UTC

> *Outil `Bash`* : Read order module and shared sources


**Agent** · 2026-12-15 17:19 UTC

> *Outil `Bash`* : Read build file and test support


**Agent** · 2026-12-15 17:19 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderApiTest.kt


**Agent** · 2026-12-15 17:19 UTC

> *Outil `Bash`* : Read handler test, acceptance test head, Postman collection


**Agent** · 2026-12-15 17:20 UTC

> *Outil `Bash`* : Check existing acceptance style and 404/405 tests


**Agent** · 2026-12-15 17:20 UTC

Step 1: tests for the nominal read (CA1, CA2/CA3 combined) and SQL count (CA8).


**Agent** · 2026-12-15 17:20 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:20 UTC

> *Outil `Bash`* : Run new test class (expect red)


**Agent** · 2026-12-15 17:21 UTC

> *Outil `Bash`* : Extract failure messages


**Agent** · 2026-12-15 17:21 UTC

Red as expected (404, no route). Implementing the read path.


**Agent** · 2026-12-15 17:21 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/repository/OrderRepository.kt


**Agent** · 2026-12-15 17:21 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 17:21 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/OrderController.kt


**Agent** · 2026-12-15 17:21 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/OrderController.kt


**Agent** · 2026-12-15 17:21 UTC

> *Outil `Bash`* : Run new test class (expect green)


**Agent** · 2026-12-15 17:21 UTC

Green: 1 SQL statement for both 1 and 20 lines. Let me confirm the fetch join applies `@OrderBy` in SQL.


**Agent** · 2026-12-15 17:21 UTC

> *Outil `Bash`* : Inspect generated SQL for the fetch join


**Agent** · 2026-12-15 17:21 UTC

> *Outil `Bash`* : Inspect generated SQL via env var


**Agent** · 2026-12-15 17:22 UTC

SQL is a single query with `order by ol1_0.product_id`. Step 2: 404 `ORDER_NOT_FOUND`.


**Agent** · 2026-12-15 17:22 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:22 UTC

> *Outil `Bash`* : Run 404 test (expect red)


**Agent** · 2026-12-15 17:22 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/exception/OrderNotFoundException.kt


**Agent** · 2026-12-15 17:22 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 17:22 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 17:22 UTC

Now step 3 (400 on invalid id) test, then run both together.


**Agent** · 2026-12-15 17:22 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:22 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:22 UTC

> *Outil `Bash`* : Run tests: 404 green, 400 red expected


**Agent** · 2026-12-15 17:23 UTC

> *Outil `Bash`* : Locate anchor in test file


**Agent** · 2026-12-15 17:23 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:23 UTC

> *Outil `Bash`* : Run tests: 404 green, 400 red expected


**Agent** · 2026-12-15 17:23 UTC

404 now green; the route/405 test passes without new code (already handled by the existing `ApiExceptionHandler`). The 400 cases are red (missing `errors[]`, and 0/-1 give 404). Implementing.


**Agent** · 2026-12-15 17:23 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/OrderController.kt


**Agent** · 2026-12-15 17:23 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/OrderController.kt


**Agent** · 2026-12-15 17:23 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-15 17:23 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-15 17:23 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-15 17:23 UTC

> *Outil `Bash`* : Run GET, handler and create tests (expect green)


**Agent** · 2026-12-15 17:24 UTC

All green. Checking validation messages are in English (Hibernate Validator default messages depend on locale).


**Agent** · 2026-12-15 17:24 UTC

> *Outil `Bash`* : Check how existing constraints set messages


**Agent** · 2026-12-15 17:24 UTC

> *Outil `Bash`* : Find message constants


**Agent** · 2026-12-15 17:24 UTC

Existing constraints use explicit English messages (C11). I'll make the test assert the exact message, see it fail or pass, then fix the controller.


**Agent** · 2026-12-15 17:24 UTC

> *Outil `Bash`* : Assert exact English messages and run


**Agent** · 2026-12-15 17:24 UTC

> *Outil `Bash`* : Send French locale header and run (expect red)


**Agent** · 2026-12-15 17:25 UTC

Real red. Fixing with an explicit message, as `CreateOrderRequest` does.


**Agent** · 2026-12-15 17:25 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/OrderController.kt


**Agent** · 2026-12-15 17:25 UTC

> *Outil `Bash`* : Run GET tests (expect green)


**Agent** · 2026-12-15 17:25 UTC

Green. Let me review the test file as a whole and remove the `println`.


**Agent** · 2026-12-15 17:25 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:25 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:25 UTC

Now the Postman collection.


**Agent** · 2026-12-15 17:25 UTC

> *Outil `Bash`* : Inspect collection formatting and folders


**Agent** · 2026-12-15 17:25 UTC

> *Outil `Bash`* : Check indentation width


**Agent** · 2026-12-15 17:25 UTC

> *Outil `Bash`* : Add CTT-15 folder to Postman collection


**Agent** · 2026-12-15 17:26 UTC

The round-trip altered some existing lines; let me check those deletions.


**Agent** · 2026-12-15 17:26 UTC

> *Outil `Bash`* : Show collection diff head


**Agent** · 2026-12-15 17:26 UTC

Formatting-only noise on existing entries. I'll restore the file and insert the new folder as text so the CTT-9 part stays untouched.


**Agent** · 2026-12-15 17:26 UTC

> *Outil `Bash`* : Restore collection and append CTT-15 folder textually


**Agent** · 2026-12-15 17:26 UTC

Additions only, valid JSON. Running the full `clean build`.


**Agent** · 2026-12-15 17:26 UTC

> *Outil `Bash`* : Run full clean build and count tests


**Agent** · 2026-12-15 17:27 UTC

## Rapport au lead

`GET /orders/{id}` est livré dans le module `order`. `./gradlew clean build` passe : 442 tests, 0 échec, `ModularityTest` compris. Rien n'est commité, la branche n'a pas changé.

**Fichiers**
- Créés :
  - `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/exception/OrderNotFoundException.kt` (404 `ORDER_NOT_FOUND`, propriété `orderId`, hérite de `BusinessException`)
  - `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt` (11 tests)
- Modifiés :
  - `order/controller/OrderController.kt` : `@GetMapping("/{id}")` avec `@Positive`.
  - `order/service/OrderService.kt` : `getOrder` en `@Transactional(readOnly = true)`, qui réutilise `OrderResponse.from`, donc aucun mapping dupliqué.
  - `order/repository/OrderRepository.kt` : `findWithLinesById` avec `LEFT JOIN FETCH` ; le SQL généré contient bien `order by ol1_0.product_id`.
  - `shared/exception/ApiExceptionHandler.kt` : redéfinition de `handleTypeMismatch` et `handleHandlerMethodValidationException` pour produire `errors[{field, message}]`.
  - `docs/postman/order-management.postman_collection.json` : dossier « CTT-15 - Consultation » (200, 404, 400) ajouté, sans retoucher le dossier CTT-9 (le diff ne contient que des ajouts). Le JSON est valide.

**Traces TDD (rouge → vert)**
- Lecture 200, statut client et prix figés, comptage SQL : `[HTTP status code] expected: 200 but was: 404` → vert.
- Commande inexistante : `expected: 404 but was: 500` → vert.
- Identifiant invalide : `PathNotFoundException: Missing property in path $['errors']` pour abc, 1.5, 1e3 et la valeur hors BIGINT, puis `expected: 400 but was: 404` pour 0 et -1 → vert.
- Messages en anglais avec `Accept-Language: fr-FR` : `["doit être supérieur à 0"] to contain exactly ["must be greater than 0"]` → vert grâce à un message explicite.
- Route inconnue et 405 (CA10) : pas de rouge, ce test passe dès sa création puisque le gestionnaire d'erreurs existant couvrait déjà ces cas.

**Requêtes SQL mesurées** (statistiques Hibernate) : 1 requête pour la commande d'une ligne, 1 pour celle de 20 lignes. Le test exige un nombre entre 1 et 2, identique dans les deux cas.

**Choix à valider**
1. Les messages d'erreur : « must be an integer » pour abc, 1.5, 1e3 et la valeur hors BIGINT (message existant réutilisé, un peu imprécis pour le cas hors BIGINT), « must be greater than 0 » pour 0 et -1.
2. Les deux redéfinitions dans `ApiExceptionHandler` s'appliquent à tous les paramètres d'URL de l'API, pas seulement à cet endpoint.
3. Les statistiques Hibernate ne sont activées que dans `GetOrderApiTest`, ce qui coûte un démarrage de contexte Spring de plus pendant les tests.
4. CA4 (format aux seuils 100,00 / 100,01) n'a pas de test dédié : il est couvert indirectement, le corps du GET étant comparé au texte exact de la réponse de création, dont le format est déjà testé en CTT-9. À vérifier en recette.


**Agent** · 2026-12-15 17:36 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:36 UTC

I'll add a dedicated test that inserts the lines in reverse order via SQL.


**Agent** · 2026-12-15 17:36 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:36 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt


**Agent** · 2026-12-15 17:36 UTC

Next, I'll remove `@OrderBy` temporarily to get the red.


**Agent** · 2026-12-15 17:36 UTC

> *Outil `Bash`* : Remove @OrderBy, run test (expect red), restore


**Agent** · 2026-12-15 17:37 UTC

Red without `@OrderBy`, and `Order.kt` is restored (no diff from HEAD). Now the controller comment.


**Agent** · 2026-12-15 17:37 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/OrderController.kt


**Agent** · 2026-12-15 17:37 UTC

> *Outil `Bash`* : Full clean build and test count


**Agent** · 2026-12-15 17:38 UTC

## Rapport au lead

- **Point 1, tri des lignes.** Nouveau test dans `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt` : la commande est insérée en SQL, et la ligne d'id le plus petit porte le `productId` le plus grand. Sans `@OrderBy` le test est rouge (`Expecting actual: [7L, 6L] to contain exactly (and in same order): [6L, 7L]`). Une fois `@OrderBy` rétabli, il est vert et `Order.kt` est identique à HEAD.
- **Point 2, commentaire.** Dans `OrderController.kt`, le commentaire est maintenant sur le paramètre `@Positive` et explique pourquoi : le message par défaut suit la langue de la requête, or les messages d'erreur doivent rester en anglais (C11). Rien d'autre n'a changé.
- **Tests.** 443 au total (`GetOrderApiTest` passe de 11 à 12), 0 échec.
- **Build.** `./gradlew clean build` passe. Rien n'est commité, la branche n'a pas changé.
