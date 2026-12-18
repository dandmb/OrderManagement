# dev : CTT-24 étape 2 : OpenAPI (2026-12-16)


---

**Agent principal** · 2026-12-16 16:16 UTC

CTT-24, étape 2 (recommandation 1 de docs/evaluation-expert.md), branche feature/CTT-24-corrections-evaluation. Ne commite rien, ne change pas de branche. **Ne modifie pas** les fichiers de l'étape 1 encore non commités : `shared/BusinessException.kt`, `shared/exception/ApiExceptionHandler.kt`, `order/exception/*`, `catalog/InsufficientStockException.kt`, `BusinessStatusesTest.kt` ; ni docs/, ni README.md.

Objectif : un contrat OpenAPI (`/v3/api-docs`, Swagger UI) exact et exploitable, sans changer le comportement :
- `POST /orders` documenté en **201** (avec l'en-tête `Location`), pas 200 ;
- pour chaque route, les réponses d'erreur réellement possibles (400, 404, 409, 422 selon la route, cf. le tableau des codes de docs/decisions.md et le README) avec un schéma **ProblemDetail + `code`** (+ `errors` pour 400, propriétés métier comme `orderId`, `currentStatus` quand elles existent) ;
- un résumé (`summary`) court par opération et une description d'API (titre, version, description) ;
- le plus simple et lisible possible : préfère quelques annotations springdoc (`@Operation`, `@ApiResponse`) et, si les erreurs se répètent, une seule déclaration réutilisable (ex. un schéma de composant `Problem` déclaré une fois via un bean `OpenApiCustomizer` dans `shared/config`) plutôt que des annotations recopiées partout. Pas de nouvelle dépendance.
- Test : un test d'intégration léger qui lit `/v3/api-docs` et vérifie au moins : 201 sur la création, la présence des codes d'erreur attendus par route, le schéma du problème. Trace le rouge (le 201 manquant aujourd'hui).
- Vérifie que Swagger reste désactivé en prod (test existant).

`./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ; relance une fois si Testcontainers/Ryuk). ## Rapport au lead (6 lignes) : fichiers, approche, trace rouge, extrait du JSON pour POST /orders (réponses), nombre de tests.


**Agent** · 2026-12-16 16:16 UTC

> *Outil `Bash`* : Explore project structure and config


**Agent** · 2026-12-16 16:16 UTC

> *Outil `Bash`* : Read controllers, handler, exceptions, tests


**Agent** · 2026-12-16 16:16 UTC

> *Outil `Bash`* : Check docker, README error docs, query parsing


**Agent** · 2026-12-16 16:17 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/OpenApiDocumentationTest.kt


**Agent** · 2026-12-16 16:17 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/OpenApiDocumentationTest.kt


**Agent** · 2026-12-16 16:17 UTC

> *Outil `Bash`* : Run the new test to see it fail (red)


**Agent** · 2026-12-16 16:17 UTC

> *Outil `Bash`* : Show failure messages from test report


**Agent** · 2026-12-16 16:17 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/config/OpenApiConfig.kt


**Agent** · 2026-12-16 16:18 UTC

> *Outil `Bash`* : Read validation messages and order statuses


**Agent** · 2026-12-16 16:18 UTC

> *Outil `Bash`* : Annotate controllers; check sort order and cancel rules


**Agent** · 2026-12-16 16:18 UTC

> *Outil `Bash`* : Check cancellation releases stock


**Agent** · 2026-12-16 16:18 UTC

Now the default media type of success responses (`*/*` today → `application/json`).


**Agent** · 2026-12-16 16:18 UTC

> *Outil `Edit`* : <projet>/src/main/resources/application.yaml


**Agent** · 2026-12-16 16:18 UTC

> *Outil `Bash`* : Rerun OpenAPI tests


**Agent** · 2026-12-16 16:19 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/config/OpenApiConfig.kt


**Agent** · 2026-12-16 16:19 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/config/OpenApiConfig.kt


**Agent** · 2026-12-16 16:19 UTC

> *Outil `Bash`* : Run full clean build and summarize tests and coverage


**Agent** · 2026-12-16 16:20 UTC

> *Outil `Bash`* : Boot app, fetch OpenAPI JSON, then stop app


**Agent** · 2026-12-16 16:20 UTC

> *Outil `Bash`* : Confirm app stopped and list changed files


**Agent** · 2026-12-16 16:20 UTC

## Rapport au lead

1. **Ce qui a changé** : le contrat OpenAPI est corrigé. `POST /orders` est documenté en 201 avec l'en-tête `Location` et chaque route liste les erreurs qu'elle peut vraiment renvoyer. `./gradlew clean build` passe du premier coup : 445 tests, 0 échec, couverture 96,9 % des lignes et 83,3 % des branches. Le test qui vérifie que Swagger reste désactivé en prod passe toujours.
2. **Fichiers** : 2 créés, `shared/config/OpenApiConfig.kt` et `src/test/.../OpenApiDocumentationTest.kt`. 3 modifiés : `order/controller/OrderController.kt`, `order/controller/CustomerOrderController.kt` et `src/main/resources/application.yaml`. Aucun fichier de l'étape 1, ni `docs/` ni le README n'ont été touchés, et aucune dépendance n'a été ajoutée.
3. **Approche** : un seul bean `OpenApiCustomizer` déclare le titre, la version et la description de l'API, ainsi que le schéma `Problem`. Ce schéma contient `code`, `errors[{field, message}]`, `orderId`, `customerId`, `productId`, `currentStatus` et les quantités. Le même bean ajoute ce schéma, en `application/problem+json`, à toutes les réponses 4xx. Les contrôleurs n'ont donc qu'un `@Operation(summary)` et un `@ApiResponse(code, description)` par code, la description citant le `code` métier.
4. **Trace rouge** : 9 tests sur 9 échouaient au départ, par exemple `Expecting actual: {"200"={"content"={"*/*"=...OrderResponse}}, "description"="OK"} not to contain key: "200"` (le 201 manquait) et `Missing property in path $['components']['schemas']['Problem']`.
5. **Extrait de `POST /orders`** (vérifié sur l'application lancée en local, Swagger UI répond 200) : `"201": {headers: {Location: {schema: {type: string, format: uri}}}, content: {"application/json": OrderResponse}}`, puis `"400"`, `"409"` (INSUFFICIENT_STOCK) et `"422"` (UNKNOWN_CUSTOMER ou UNKNOWN_PRODUCT), tous en `{"application/problem+json": {"$ref": "#/components/schemas/Problem"}}`.
6. **À valider** :
   - Les réponses réussies sont maintenant documentées en `application/json` au lieu de `*/*`, via `springdoc.default-produces-media-type`. Seule la doc change, pas le comportement.
   - La version de l'API est fixée à `"1.0"`.
   - Le 409 CONCURRENT_MODIFICATION (filet de sécurité qu'aucun chemin connu ne déclenche), les codes 405, 415 et 500 ne sont pas documentés.
   - 9 tests ont été ajoutés, dont 5 cas paramétrés qui vérifient pour chaque route le résumé et la liste exacte des codes de réponse.
