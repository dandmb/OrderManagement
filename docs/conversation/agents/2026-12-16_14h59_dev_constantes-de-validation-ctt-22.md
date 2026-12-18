# dev : Constantes de validation CTT-22 (2026-12-16)


---

**Agent principal** · 2026-12-16 14:59 UTC

CTT-22, branche feature/CTT-22-simplification-consultation-liste, code non commité en place. Ne commite rien, ne touche ni à docs/ ni à .claude/. Proposition du lead validée : regrouper les **messages de validation** (et eux seuls) dans `src/main/kotlin/com/carbookr/ordermanagement/shared/ValidationMessages.kt` : `object ValidationMessages` avec des `const val` (utilisables dans les annotations), KDoc d'une ligne. Messages concernés (inventaire du lead) : « must be greater than 0 » (5 usages : `@Positive` des contrôleurs, `CustomerOrdersQuery`), « must be an integer » (2), « is invalid » (2), « must be greater than or equal to 0 », « must be between 1 and 100 », « is required », « has an invalid value », « must contain at least one line », « must not contain the same productId twice » (partie fixe ; la variante avec la liste des doublons construit son texte à partir de la constante), et le préfixe « Invalid request ». Remplace chaque littéral de `src/main` par la constante. **Ne touche pas** aux messages des exceptions métier (`*Exception.kt` de order) ni aux tests : les tests gardent les textes en clair, ils vérifient le contrat. Aucun texte ne doit changer (vérifie avec les tests existants). `./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ; relance une fois si Testcontainers/Ryuk). ## Rapport au lead (4 lignes) : constantes créées, nombre de remplacements, fichiers touchés.


**Agent** · 2026-12-16 14:59 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:59 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:59 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/ValidationMessages.kt


**Agent** · 2026-12-16 14:59 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 15:00 UTC

No remaining literal. Checking import order and building.


**Agent** · 2026-12-16 15:00 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 15:02 UTC

## Rapport au lead
- **Constantes créées** : j'ai ajouté `object ValidationMessages` dans `<projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/ValidationMessages.kt`. Il contient 10 `const val`, chacune avec un KDoc d'une ligne : `INVALID_REQUEST`, `REQUIRED`, `MUST_BE_POSITIVE`, `MUST_NOT_BE_NEGATIVE` (≥ 0), `PAGE_SIZE_OUT_OF_RANGE` (1 à 100), `MUST_BE_INTEGER`, `INVALID_VALUE`, `IS_INVALID`, `AT_LEAST_ONE_LINE` et `DUPLICATE_PRODUCT_ID`. Pour la variante qui liste les doublons, le texte est construit à partir de `DUPLICATE_PRODUCT_ID`.
- **Remplacements** : 25 au total. Ça fait 23 usages plus les 2 `private const val` locales supprimées dans `CreateOrderRequest`, qui passait aussi par `REQUIRED` (4 usages). « Invalid request » apparaît 3 fois au lieu de 2 dans l'inventaire : il y avait aussi le message de `ValidationException`. Aucun de ces messages ne reste en clair dans `src/main`. Les textes sont inchangés, et ce sont les tests existants qui le vérifient.
- **Fichiers modifiés (sous `src/main/kotlin/com/carbookr/ordermanagement/`)** : `order/dto/CreateOrderRequest.kt`, `order/dto/UniqueProductIds.kt`, `order/dto/CustomerOrdersQuery.kt`, `order/controller/OrderController.kt`, `shared/ValidationException.kt` et `shared/exception/ApiExceptionHandler.kt`. Je n'ai touché ni aux tests, ni aux exceptions métier, ni à `docs/` ou `.claude/`. Pas de trace rouge → vert : c'est un refactoring sans nouveau comportement.
- **`./gradlew clean build`** : BUILD SUCCESSFUL (41 s) dès le premier lancement, sans relance. À valider : les noms des constantes, et le fait que `"must be one of [...]"` est resté en clair. Ce message n'était pas dans l'inventaire et il est construit dynamiquement.
