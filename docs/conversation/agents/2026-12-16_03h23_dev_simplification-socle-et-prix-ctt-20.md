# dev : Simplification socle et prix CTT-20 (2026-12-16)


---

**Agent principal** · 2026-12-16 03:23 UTC

Implémente CTT-20 « Simplification du socle et du calcul des prix » sur la branche feature/CTT-20-simplification-socle-prix (déjà créée ; ne commite rien, ne change pas de branche ; les modifications non suivies de docs/ sont celles du lead, ne les touche pas). Spécification : docs/audit-simplification.md, points **S1 à S5 et T1** et section « Décisions de Dan ». C'est une simplification : **comportement et contrat inchangés**, aucun test fonctionnel ne doit changer d'attendu. Code simple et lisible, sans nouvelle abstraction hors de celles listées.

À faire :
- S3 `ApiExceptionHandler` : une seule fonction privée qui construit la réponse d'erreur (statut, code, detail, propriétés) utilisée par tous les gestionnaires ; tri des erreurs fait une fois dans `validationError` ; `if` au lieu du `when` à une branche ; branche `null` fusionnée ; renommer notre `FieldError` interne (ex. `InvalidField`) pour supprimer l'alias d'import, sans changer le JSON (`field`, `message`) ; KDoc courts (le gestionnaire `@Version` : « Safety net: confirmation, cancellation and the expiry job lock the order (C20), so no known path produces this conflict. » + remarque sur « the order »). Ne supprime PAS le gestionnaire `BindException` ni `fieldErrorMessage` (CTT-22 s'en chargera).
- S1 : supprime `acceptance/Ctt8PricingAcceptanceTest.kt` ; reporte son seul cas propre (entrées `50` et `0.5`, montants à 2 décimales) dans le tableau d'`OrderPricingTest`. Vérifie qu'aucun autre cas n'est perdu (compare et liste-les dans ton rapport). Mets à jour `docs/recette/CTT-8-remises-frais-port.md` s'il cite ce fichier (une ligne : « tests d'acceptation fusionnés dans les tests du dev, CTT-20 »).
- S2 : `PriceBreakdownInvariantTest` ne garde que « montants ≥ 0, 2 décimales, plafonds de remise ».
- S4 : supprime `support/MutableClockTest.kt`, les tests CA28/CA29 en double d'`OrderPricingTest` (commentaires utiles reportés sur les lignes du tableau), le test « Flyway a appliqué toutes les migrations » d'`ApplicationIntegrationTest` ; fusionne les tests d'arrondi en double de `DiscountsTest` dans les tableaux existants.
- S5 : retire le bloc `springdoc` du profil dev (valeurs par défaut ; le test d'OpenAPI doit rester vert) ; KDoc de `TestcontainersConfiguration`, `BusinessException`, commentaire du plancher d'`OrderPricing` resserrés.
- T1 : crée `support/ApiTestSupport.kt` avec les helpers partagés (`assertProblem`, `postOrder` et ce qui va avec) et remplace les copies dans les classes de test, en alignant les variantes sans affaiblir aucune assertion.
- Ne retire pas `-Xemit-jvm-type-annotations` du build sans avoir vérifié par un build qu'il est inutile ; si tu le retires, dis-le.

`./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home). ## Rapport au lead (8 lignes max) : fichiers supprimés/modifiés, lignes retirées (via `git diff --stat develop`), nombre de tests avant/après et justification de chaque test retiré (doublon de quel test), écarts éventuels.


**Agent** · 2026-12-16 03:23 UTC

> *Outil `Bash`* : Read spec, status, file list and build file


**Agent** · 2026-12-16 03:23 UTC

> *Outil `Bash`* : Read production files to simplify


**Agent** · 2026-12-16 03:23 UTC

> *Outil `Bash`* : Read pricing tests


**Agent** · 2026-12-16 03:23 UTC

> *Outil `Bash`* : Read other pricing tests and integration test


**Agent** · 2026-12-16 03:24 UTC

> *Outil `Bash`* : Baseline build and save test results


**Agent** · 2026-12-16 03:24 UTC

> *Outil `Bash`* : Check config and find helper duplicates


**Agent** · 2026-12-16 03:24 UTC

> *Outil `Bash`* : Read GetOrderApiTest


**Agent** · 2026-12-16 03:24 UTC

> *Outil `Bash`* : Read Confirm and Cancel API tests headers


**Agent** · 2026-12-16 03:24 UTC

> *Outil `Bash`* : Read CustomerOrders, CreateOrder, Handler tests


**Agent** · 2026-12-16 03:24 UTC

> *Outil `Bash`* : Read concurrency tests


**Agent** · 2026-12-16 03:24 UTC

> *Outil `Bash`* : Read reservation and create concurrency tests


**Agent** · 2026-12-16 03:25 UTC

> *Outil `Bash`* : Find references in docs


**Agent** · 2026-12-16 03:25 UTC

> *Outil `Bash`* : Count baseline tests per class


**Agent** · 2026-12-16 03:26 UTC

> *Outil `Bash`* : Create temporary api-docs dump test


**Agent** · 2026-12-16 03:26 UTC

> *Outil `Bash`* : Dump OpenAPI doc before changes


**Agent** · 2026-12-16 11:41 UTC

Now the ApiExceptionHandler rewrite.


**Agent** · 2026-12-16 11:42 UTC

> *Outil `Bash`* : Refactor ApiExceptionHandler


**Agent** · 2026-12-16 11:42 UTC

> *Outil `Bash`* : Merge null branch and compile


**Agent** · 2026-12-16 11:48 UTC

Now S5 (dev profile, KDocs, pricing comment).


**Agent** · 2026-12-16 11:48 UTC

> *Outil `Bash`* : Apply S5 edits


**Agent** · 2026-12-16 11:48 UTC

Now the pricing tests (S1, S2, S4).


**Agent** · 2026-12-16 11:48 UTC

> *Outil `Bash`* : Edit OrderPricingTest and DiscountsTest


**Agent** · 2026-12-16 11:49 UTC

> *Outil `Bash`* : Trim invariant test and delete two test files


**Agent** · 2026-12-16 11:49 UTC

> *Outil `Bash`* : Remove flyway test and update recette doc


**Agent** · 2026-12-16 11:50 UTC

Now T1: the shared support file.


**Agent** · 2026-12-16 11:50 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/ApiTestSupport.kt


**Agent** · 2026-12-16 11:50 UTC

> *Outil `Bash`* : Count helper usages


**Agent** · 2026-12-16 11:51 UTC

> *Outil `Bash`* : Inspect CreateOrderApiTest helper calls


**Agent** · 2026-12-16 11:52 UTC

> *Outil `Bash`* : Replace duplicated helpers in API test classes


**Agent** · 2026-12-16 11:52 UTC

> *Outil `Bash`* : Redo helper replacement preserving import order


**Agent** · 2026-12-16 11:52 UTC

> *Outil `Bash`* : Replace helpers in concurrency tests


**Agent** · 2026-12-16 11:53 UTC

> *Outil `Bash`* : Remove unused imports in modified files


**Agent** · 2026-12-16 11:53 UTC

> *Outil `Bash`* : Red then green trace for unscaled row


**Agent** · 2026-12-16 11:55 UTC

> *Outil `Bash`* : Check use of type annotations


**Agent** · 2026-12-16 11:55 UTC

> *Outil `Bash`* : Drop compiler flag and compare OpenAPI doc


**Agent** · 2026-12-16 11:55 UTC

> *Outil `Bash`* : Full clean build and count tests


**Agent** · 2026-12-16 11:58 UTC

> *Outil `Bash`* : Check warnings and diff stat


**Agent** · 2026-12-16 11:58 UTC

> *Outil `Bash`* : Diff stats excluding lead's journal


**Agent** · 2026-12-16 11:58 UTC

## Rapport au lead

1. **Fichiers.** 2 fichiers supprimés : `acceptance/Ctt8PricingAcceptanceTest.kt` et `support/MutableClockTest.kt`. 1 fichier créé : `src/test/kotlin/com/carbookr/ordermanagement/support/ApiTestSupport.kt` (65 l.). 22 fichiers modifiés : `ApiExceptionHandler.kt`, `BusinessException.kt`, `OrderPricing.kt`, `application-dev.yaml`, `build.gradle.kts`, `docs/recette/CTT-8-remises-frais-port.md` (ligne « Tests : » seulement) et 16 classes de test. `git diff --stat develop`, sans ton journal : 24 fichiers, +196 / −708 lignes, auxquelles s'ajoutent les 65 lignes non suivies d'`ApiTestSupport.kt`. Côté production : +51 / −64.
2. **Nombre de tests : 600 avant, 456 après**, soit 144 de moins.
   - Les 138 de `Ctt8PricingAcceptanceTest` font doublon. CA1 à CA29 sont déjà, au centime près, dans le tableau d'`OrderPricingTest`. CA30 est couvert par `PriceBreakdownInvariantTest`. Les refus de quantité, de prix ou de poids nuls ou négatifs sont dans `PricingLineTest`, avec des valeurs de la même classe (-0.01 au lieu de -1.00, -0.001 au lieu de -0.500).
   - Le cas « entrées 50 et 0.5 » est reporté (+1 ligne au tableau).
   - Seul contrôle perdu : la formule du total vérifiée en propriété sur 99 combinaisons. Elle reste vérifiée exactement sur les 33 lignes du tableau.
3. **Autres tests retirés :**
   - les 4 de `MutableClockTest` (horloge utilisée par tous les tests de service) ;
   - CA28 et CA29 en double : mêmes lignes du tableau, commentaires reportés dessus ;
   - « Flyway a tout appliqué » : `ddl-auto: validate` et les tests sur les données initiales échouent si une migration manque.
   - Dans `PriceBreakdownInvariantTest`, les contrôles « port indépendant du statut » et « port offert en France » sont retirés. Ils sont garantis par la signature de `shippingFee` et par `ShippingFeesTest`.
   - `DiscountsTest` passe de 4 à 2 tableaux, toujours 17 cas.
4. **TDD.** C'est une refactorisation, sans nouveau comportement. Trace rouge sur la ligne ajoutée, en mettant volontairement « 50 » au lieu de « 50.00 » : `CA"1 unscaled": STANDARD FRANCE -> total "50.00" FAILED — 33 tests completed, 1 failed`. Vert une fois l'attendu remis.
5. **Écarts à valider :**
   - Les `@ExceptionHandler` renvoient maintenant `ResponseEntity<Any>` au lieu de `ResponseEntity<ProblemDetail>`, pour une seule fonction `problem(...)`. J'ai comparé le `/v3/api-docs` avant et après (avec aussi le retrait du bloc `springdoc`) : il est identique octet pour octet. Le test temporaire qui a servi à cette comparaison est supprimé.
   - `assertProblem` partagé ajoute aux classes qui ne les avaient pas : en-tête `Location` absent, `title` non vide, et la liste complète des mots interdits. Les assertions sont donc plus fortes, et toutes passent.
6. **`-Xemit-jvm-type-annotations` retiré.** Il n'y a aucune annotation de type (`List<@...>`) dans le code, et `./gradlew clean build` passe sans ce flag.
7. Le tableau de `docs/recette/CTT-8-remises-frais-port.md` cite encore les anciens noms de tests : seule la ligne « Tests : » a été remplacée, comme demandé. Rien n'est commité, `git rm` a été annulé, et `docs/journal-agents.md` et `docs/audit-simplification.md` n'ont pas été touchés.
8. **`./gradlew clean build`** (JDK 21) : BUILD SUCCESSFUL, 456 tests, 0 échec.
