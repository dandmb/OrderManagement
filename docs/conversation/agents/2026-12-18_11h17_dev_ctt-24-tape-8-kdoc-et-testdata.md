# dev : CTT-24 étape 8 : KDoc et TestData (2026-12-18)


---

**Agent principal** · 2026-12-18 11:17 UTC

CTT-24, fin de l'étape 8 (recommandation 7 de docs/evaluation-expert.md), branche feature/CTT-24-corrections-evaluation (arbre propre). Ne commite rien, ne change pas de branche, ne touche ni à docs/ ni à README.md ni à .claude/.

1. **KDoc et commentaires sans codes internes** : dans `src/main` et `src/test`, les commentaires renvoient à des codes de documents internes (`C15-K5`, `Q13`, `C19-V1`, `A13`, `L7`, `CA12`… ex. `OrderResponse.kt:14-16`, `OrderService`). Un lecteur extérieur ne les comprend pas. Remplace chaque renvoi par l'explication courte de la règle elle-même (le « pourquoi »), ou supprime-le s'il n'apporte rien. Garde les commentaires courts. Exception tolérée : les noms de tests qui citent un critère d'acceptation (`CA3 …`) restent, ils relient le test à sa story. Donne le nombre de renvois retirés (grep avant/après sur un motif du type `\b(A|C|K|L|J|Q|V|W)[0-9]+[a-z]?\b` dans les commentaires).
2. **`TestData.kt:61-62`** (et alentours) : commentaire ou helper périmé signalé par l'expert (il décrit un état antérieur, avant le job d'expiration ou l'effacement de l'échéance). Mets-le en accord avec le comportement actuel.
3. Aucun changement de comportement.

`./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ; relance une fois si Testcontainers/Ryuk). ## Rapport au lead (5 lignes) : fichiers, nombre de renvois retirés, ce qui a été corrigé dans TestData, nombre de tests.


**Agent** · 2026-12-18 11:17 UTC

> *Outil `Bash`* : Find internal code references in comments


**Agent** · 2026-12-18 11:17 UTC

> *Outil `Bash`* : Count baseline references


**Agent** · 2026-12-18 11:17 UTC

> *Outil `Bash`* : Find test names with codes and token frequency


**Agent** · 2026-12-18 11:18 UTC

> *Outil `Bash`* : Inspect several files


**Agent** · 2026-12-18 11:18 UTC

> *Outil `Bash`* : Inspect multi-line comments in main


**Agent** · 2026-12-18 11:18 UTC

> *Outil `Bash`* : Inspect test comment contexts


**Agent** · 2026-12-18 11:18 UTC

> *Outil `Bash`* : Find usages of the helper


**Agent** · 2026-12-18 11:18 UTC

> *Outil `Bash`* : Inspect helper usages


**Agent** · 2026-12-18 11:18 UTC

> *Outil `Bash`* : More contexts


**Agent** · 2026-12-18 11:19 UTC

> *Outil `Write`* : <dossier temporaire>


**Agent** · 2026-12-18 11:19 UTC

> *Outil `Bash`* : Check references then run replacements


**Agent** · 2026-12-18 11:20 UTC

> *Outil `Bash`* : Verify remaining references and header widths


**Agent** · 2026-12-18 11:21 UTC

> *Outil `Bash`* : Restore section header widths


**Agent** · 2026-12-18 11:21 UTC

> *Outil `Bash`* : Check long lines and key diffs


**Agent** · 2026-12-18 11:21 UTC

> *Outil `Bash`* : Shorten lengthened lines


**Agent** · 2026-12-18 11:22 UTC

> *Outil `Bash`* : Fix last line and run full build


**Agent** · 2026-12-18 11:24 UTC

> *Outil `Bash`* : Check build artifacts and test results


**Agent** · 2026-12-18 11:24 UTC

## Rapport au lead

J'ai retiré les codes internes des commentaires de `src/main` et `src/test` (59 fichiers). Le comportement ne change pas et `./gradlew clean build` passe au premier essai : 460 tests, 0 échec, 0 ignoré, seuils JaCoCo respectés.

- **Fichiers** : les KDoc et commentaires des modules order, catalog, customer et shared, `application.yaml`, `application-prod.yaml`, `application-dev.yaml`, `src/test/resources/config/application.yaml` et les tests. Rien dans `docs/`, `README.md` ni `.claude/`.
- **Renvois retirés** : avant, le motif demandé trouvait 204 codes dans les commentaires ; après, il en trouve 3, soit 201 retirés. J'ai aussi renommé un test qui citait un code : `Q14 a body or a content type…` dans `ConfirmOrderApiTest.kt` devient `a body or a content type…`. Quand le code portait une règle, je l'ai remplacé par son explication (« deadline included », « never waits », « never recomputed »…) ; sinon je l'ai supprimé. La largeur des lignes de séparation `// --- … ---` est conservée.
- **À arbitrer** :
  - Les 3 codes restants sont dans `V3__create_orders_and_order_lines.sql` (A12, A9, A11). Je n'y ai pas touché : une migration commitée ne se modifie jamais, et la modifier changerait aussi sa somme de contrôle Flyway.
  - J'ai gardé dans les commentaires de tests les renvois `CAn` / `CTT-n` (lignes de tables paramétrées, en-têtes de classes de test). Le motif ne les compte pas et ils relient le test à sa story, comme les noms de tests autorisés. Si tu veux aussi les retirer, c'est à toi de trancher.
- **TestData** : le KDoc de `cancelOrderAndReleaseStock` disait « as the expiry job (CTT-17) will: this transition is not exposed by the API yet », ce qui est périmé. Il dit maintenant que l'aide annule en base avec le motif donné, comme le job ou l'annulation (statut CANCELLED, échéance effacée, stock rendu). Il précise qu'elle sert de raccourci, par exemple dans une transaction qui tient déjà le verrou de la commande (`ConfirmOrderConcurrencyTest`). L'en-tête de la classe ne cite plus C9. Le code SQL de l'aide n'a pas changé, il était déjà conforme.

Le script de remplacement est dans `<dossier temporaire>`.
