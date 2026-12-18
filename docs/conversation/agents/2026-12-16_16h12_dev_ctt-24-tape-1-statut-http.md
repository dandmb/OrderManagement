# dev : CTT-24 étape 1 : statut HTTP (2026-12-16)


---

**Agent principal** · 2026-12-16 16:12 UTC

CTT-24, étape 1 (recommandation 5 de docs/evaluation-expert.md), branche feature/CTT-24-corrections-evaluation (déjà créée ; ne commite rien, ne change pas de branche ; ne touche ni à docs/ ni à README.md, modifiés par le lead).

Objectif : le domaine (`Order`) et le module `catalog` ne doivent plus dépendre du web. Aujourd'hui les exceptions métier (`shared/BusinessException` et ses sous-classes dans `order/exception`, `catalog/InsufficientStockException`, etc.) portent un `HttpStatus`. Retire ce champ : une exception métier porte seulement son `code`, son message et ses propriétés. `ApiExceptionHandler` (couche web, `shared/exception`) fait la correspondance code → statut HTTP en un seul endroit, le plus simplement possible (ex. une `Map` ou un `when` exhaustif sur les codes : 404 ORDER_NOT_FOUND/CUSTOMER_NOT_FOUND, 422 UNKNOWN_CUSTOMER/UNKNOWN_PRODUCT, 409 INSUFFICIENT_STOCK/RESERVATION_EXPIRED/CANCELLATION_WINDOW_EXPIRED/INVALID_ORDER_STATUS…). Un code inconnu ne doit pas passer inaperçu : ajoute un test qui vérifie que **chaque** sous-classe concrète de `BusinessException` a un statut (par exemple en listant les codes connus), plutôt qu'un défaut silencieux. Comportement et contrat HTTP **strictement inchangés** (statuts, `code`, `detail`, propriétés) : les tests d'API existants le prouvent. Vérifie qu'aucun import `org.springframework.http` ne reste dans `order/entity`, `order/exception`, `catalog/` (hors sous-paquets web s'il y en a) ; idéalement un test Modulith/ArchUnit léger n'est PAS demandé (YAGNI) : un grep dans ton rapport suffit.

Code simple et lisible. `./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ; relance une fois si Testcontainers/Ryuk), seuil de couverture compris. ## Rapport au lead (5 lignes) : fichiers, forme de la correspondance code → statut, test ajouté, grep des imports HTTP restants, nombre de tests.


**Agent** · 2026-12-16 16:12 UTC

> *Outil `Bash`* : Find exception classes and HTTP imports


**Agent** · 2026-12-16 16:12 UTC

> *Outil `Bash`* : Show exception classes, handler and its test


**Agent** · 2026-12-16 16:13 UTC

> *Outil `Bash`* : Check ValidationException and status usages


**Agent** · 2026-12-16 16:13 UTC

> *Outil `Bash`* : Find usages of exception status property


**Agent** · 2026-12-16 16:13 UTC

TDD first: the test, which will fail to compile (the map doesn't exist yet).


**Agent** · 2026-12-16 16:13 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/shared/exception/BusinessStatusesTest.kt


**Agent** · 2026-12-16 16:13 UTC

> *Outil `Bash`* : Run new test to observe red


**Agent** · 2026-12-16 16:13 UTC

Red. Now the handler map, then removing `status` from the exceptions.


**Agent** · 2026-12-16 16:13 UTC

> *Outil `Bash`* : Remove HttpStatus from business exceptions


**Agent** · 2026-12-16 16:13 UTC

Now the handler.


**Agent** · 2026-12-16 16:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-16 16:13 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-16 16:13 UTC

> *Outil `Bash`* : Run clean build and count tests


**Agent** · 2026-12-16 16:14 UTC

> *Outil `Bash`* : Grep remaining HTTP imports and status


**Agent** · 2026-12-16 16:14 UTC

## Rapport au lead

- **Fichiers :** `HttpStatus` est retiré de `shared/BusinessException.kt`, des 7 exceptions de `order/exception/` et de `catalog/InsufficientStockException.kt`. J'ai modifié `shared/exception/ApiExceptionHandler.kt` et créé `src/test/kotlin/com/carbookr/ordermanagement/shared/exception/BusinessStatusesTest.kt`. Rien n'a été touché dans `docs/` ni dans `README.md`.
- **Correspondance code → statut :** une seule `Map<String, HttpStatus>` (`BUSINESS_STATUSES`, 8 codes) dans le companion de `ApiExceptionHandler`, passé de `private` à `internal` pour que le test y accède. Il n'y a pas de statut par défaut : la lecture se fait avec `getValue(code)`. Le contrat HTTP est inchangé et tous les tests d'API existants passent.
- **Test ajouté :** `BusinessStatusesTest`, un test unitaire sans contexte Spring. Il parcourt le classpath et vérifie que la liste des sous-classes concrètes de `BusinessException` est exactement celle du test : une nouvelle exception non listée fait échouer le build. Il vérifie aussi le statut de chaque code et qu'aucun code de la map n'est orphelin. Trace du rouge : `e: BusinessStatusesTest.kt:47:44 Unresolved reference 'BUSINESS_STATUSES'.` suivi de `Task :compileTestKotlin FAILED`.
- **Grep :** `grep -rn "org.springframework.http" order/entity order/exception catalog shared/BusinessException.kt` ne renvoie rien (code de sortie 1). Les seuls imports HTTP restants sont dans `ApiExceptionHandler` et `OrderController`, qui sont la couche web.
- **Build :** `./gradlew clean build` passe (BUILD SUCCESSFUL), seuil JaCoCo compris, avec 436 tests, 0 échec et 0 ignoré. À valider : si un code manque dans la map à l'exécution, `getValue` lève une exception dans le handler et la réponse sort du format `ProblemDetail`. J'ai fait ce choix parce que le test l'empêche en amont.
