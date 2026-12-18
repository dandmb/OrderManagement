# dev : Simplification liste CTT-22 (2026-12-16)


---

**Agent principal** · 2026-12-16 14:27 UTC

Implémente CTT-22 « Simplification de la consultation et de la liste » sur la branche feature/CTT-22-simplification-consultation-liste (déjà créée ; ne commite rien, ne change pas de branche ; ne touche pas à docs/ sauf la recette CTT-15). Spécification : docs/audit-simplification.md, points **L1 à L5** et « Décisions de Dan » ; contrat C14 (docs/decisions.md) conservé. Seul écart accepté : les nombres hexadécimaux (`0x10`, `#10`) ou entourés d'espaces sont refusés (400 « must be an integer »). Code simple et lisible.

- L1 : remplace `bind(...)`, le `DataBinder` et la valeur de repli `UNCONVERTED_ID` par une validation manuelle courte : le contrôleur reçoit `@PathVariable id: String` et `@RequestParam page/size: String?` (garde les `@Parameter` OpenAPI typés integer), puis `CustomerOrdersQuery.parse(id, page, size)` convertit (`toLongOrNull` / bornes `Int` : une valeur hors `Int` → « must be an integer »), vérifie les bornes, **cumule toutes les erreurs** et lève une exception de validation portant la liste ; `ApiExceptionHandler` la traduit avec la fonction `validationError` existante. Supprime le gestionnaire `BindException` et `fieldErrorMessage` s'ils deviennent inutiles (vérifie qu'aucun autre chemin ne les utilise). Messages, ordre des erreurs, priorités (URL → paramètres → 404), `?id=` et en-têtes ignorés, paramètre vide → défaut : **inchangés**. TDD : ajoute d'abord les tests manquants (L3 : `?size=1&size=2` et `?page=0&page=1` → 400 sur le champ ; `?size=0x10` et `?size=%205` → 400), puis refactorise.
- L2 : unifie le comptage SQL des tests sur `SqlStatementRecorder` (migre `GetOrderApiTest`, `ConfirmOrderApiTest` et ce qui reste sur les statistiques Hibernate ; retire `generate_statistics`, les injections et le niveau de log devenus inutiles).
- L4 : supprime `acceptance/Ctt15GetOrderAcceptanceTest.kt` après comparaison cas par cas avec `GetOrderApiTest` ; reporte tout cas propre (ex. CA4, format 100,00 / 100,01). Remplace la ligne « Tests : » de `docs/recette/CTT-15-*.md` (tests fusionnés, CTT-22, noms historiques), sur le modèle de CTT-8.
- L5 : KDoc « as stored at creation » → « as stored » ; double `map` ; boucles de test superflues de `CustomerOrdersApiTest` (en-têtes, sous-cas `invalidId` en double).
- Garde `REPEATABLE_READ` et `OrderPageResponse.of` (décisions de Dan).

`./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ; relance une fois si l'échec vient de Testcontainers/Ryuk). ## Rapport au lead (8 lignes max) : `git diff --stat develop` (dont production), contrôleur et `parse` finaux cités, traces rouges, tests avant/après et pour chaque test retiré le test qui le couvre, écarts.


**Agent** · 2026-12-16 14:27 UTC

> *Outil `Bash`* : Read audit spec, C14 and list sources


**Agent** · 2026-12-16 14:27 UTC

> *Outil `Bash`* : Read controller, query, handler


**Agent** · 2026-12-16 14:27 UTC

> *Outil `Bash`* : Read list tests and recorder, grep usages


**Agent** · 2026-12-16 14:29 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CustomerOrdersApiTest.kt


**Agent** · 2026-12-16 14:29 UTC

> *Outil `Bash`* : Recorder and grep usages


**Agent** · 2026-12-16 14:29 UTC

> *Outil `Bash`* : Read service and GetOrderApiTest


**Agent** · 2026-12-16 14:29 UTC

> *Outil `Bash`* : Read Ctt15 acceptance test and confirm test parts


**Agent** · 2026-12-16 14:29 UTC

> *Outil `Bash`* : Read test support and recette Tests lines


**Agent** · 2026-12-16 14:30 UTC

> *Outil `Bash`* : Add L3 test cases and run them (red expected)


**Agent** · 2026-12-16 14:30 UTC

> *Outil `Bash`* : Extract failure messages


**Agent** · 2026-12-16 14:30 UTC

> *Outil `Bash`* : Extract failure messages


**Agent** · 2026-12-16 14:30 UTC

> *Outil `Bash`* : Read BusinessException and usages


**Agent** · 2026-12-16 14:31 UTC

> *Outil `Bash`* : Check other validation entry points


**Agent** · 2026-12-16 14:31 UTC

Now the production code.


**Agent** · 2026-12-16 14:31 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/ValidationException.kt


**Agent** · 2026-12-16 14:31 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/CustomerOrdersQuery.kt


**Agent** · 2026-12-16 14:31 UTC

> *Outil `Bash`* : Refactor controller and handler, run tests


**Agent** · 2026-12-16 14:33 UTC

> *Outil `Bash`* : Apply L5 edits


**Agent** · 2026-12-16 14:33 UTC

> *Outil `Bash`* : Migrate SQL counting, add CA4, delete Ctt15 test


**Agent** · 2026-12-16 14:33 UTC

> *Outil `Bash`* : Unstage deletion, update recette line


**Agent** · 2026-12-16 14:34 UTC

> *Outil `Bash`* : Run full clean build and count tests


**Agent** · 2026-12-16 14:34 UTC

> *Outil `Bash`* : Show diff stat against develop


**Agent** · 2026-12-16 14:35 UTC

> *Outil `Bash`* : Undo intent-to-add on the new file


**Agent** · 2026-12-16 14:35 UTC

## Rapport au lead
1. **Diff et build** : `git diff --stat develop` donne 10 fichiers, +101 / −410 lignes, dont la production : 5 fichiers, +49 / −81. Fichier créé : `shared/ValidationException.kt` (`Map` champ → message, API publique de `shared`). `./gradlew clean build` passe : 432 tests, 0 échec (435 avant, calcul fait à la main : −10 + 7). Aucun commit, branche inchangée.
2. **L1** : le contrôleur se réduit à `val query = CustomerOrdersQuery.parse(id, page, size)` et `orderService.listCustomerOrders(query.id, query.page, query.size)`, avec `@PathVariable id: String`, `@RequestParam page/size: String?` et les `@Parameter` integer conservés. `parse` lit `id.toLongOrNull()` ; pour page et size, une valeur vide ou absente donne le défaut, sinon `toIntOrNull()`. Il produit la liste des erreurs avec `check(field, value, message) { borne }` (valeur nulle → « must be an integer »), puis `throw ValidationException(errors)` si elle n'est pas vide. Supprimés : `DataBinder`, `UNCONVERTED_ID`, le validateur injecté, `handleBindException` et `fieldErrorMessage`. `handleMethodArgumentNotValid` (`@Valid` du POST) garde `defaultMessage` : les échecs de conversion n'y arrivent jamais, Jackson les traite avant.
3. **Traces rouges (L3)** : `?"size=0x10" FAILED`, `?"size=%2310" FAILED`, `?"size=%205" FAILED`, `?"page=0%20" FAILED`, puis `[HTTP status code] expected: 400 but was: 200`. Tous verts après L1. `size=1&size=2` et `page=0&page=1` étaient déjà verts (trou de test comblé, pas de rouge). La requête passe désormais par `URI.create` pour éviter un double encodage.
4. **L2 et L4** : `GetOrderApiTest` et `ConfirmOrderApiTest` comptent les requêtes avec `SqlStatementRecorder` ; `generate_statistics`, le niveau de log et `EntityManagerFactory` sont retirés. Plus aucune statistique Hibernate dans `src/`.
5. **Tests retirés (L4)** : `Ctt15GetOrderAcceptanceTest` est supprimé et chaque cas a un équivalent dans `GetOrderApiTest` : CA1 → `an existing order is returned with exactly the body of its creation` ; CA2 et CA3 → `…read as stored, never recomputed` ; CA5 → `an unknown order is a 404…` ; CA6 et CA7 → `an invalid order id is a 400…` ; CA8 → `reading an order runs the same small number…` ; CA9 → `assertProblem` (aucune trace technique) ; CA10 → `an unknown route is a 404…`. CA4 (seuils 100,00 / 100,01) est reporté dans un nouveau test, vert dès sa création puisqu'il vérifie un comportement existant. La ligne « Tests : » de la recette CTT-15 est remplacée.
6. **L5** : « as stored at creation » devient « as stored », le double `map` est fusionné, la boucle sur les en-têtes est réduite à une requête (`Page: 1`, `Size: abc`, `Id`). Le sous-cas `invalidId` en double est retiré : il est couvert par `every invalid parameter is listed…` (`listOrders("abc", "?page=-1&size=0")`), et le test devient `invalid parameters come before an unknown customer`. `REPEATABLE_READ` et `OrderPageResponse.of` sont conservés.
7. **Écarts à valider** : un `page=` ou `size=` qui ne contient que des espaces renvoie maintenant 400 (avant : la valeur par défaut), et l'`id` de l'URL refuse aussi l'hexadécimal et les espaces. Les deux découlent de l'écart accepté. `toIntOrNull` accepte encore `+5`, comme avant. `docs/journal-agents.md` était déjà modifié dans l'arbre de travail : je n'y ai pas touché.
