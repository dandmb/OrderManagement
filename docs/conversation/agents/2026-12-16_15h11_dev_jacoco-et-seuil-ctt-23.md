# dev : JaCoCo et seuil CTT-23 (2026-12-16)


---

**Agent principal** · 2026-12-16 15:11 UTC

Implémente CTT-23 « Outillage qualité » sur la branche feature/CTT-23-outillage-qualite (déjà créée ; ne commite rien, ne change pas de branche ; ne touche pas à docs/, CLAUDE.md ni .claude/, déjà mis à jour par le lead). Décision du lead : couverture mesurée par JaCoCo et **bloquante** à **90 % des lignes et 80 % des branches**, en local et en CI. Mesure initiale (script temporaire) : 96,0 % lignes, 82,7 % branches.

- `build.gradle.kts` : plugin `jacoco` (version gérée par Gradle, pas de dépendance ajoutée) ; `jacocoTestReport` (HTML + XML) exécuté après `test` ; `jacocoTestCoverageVerification` avec deux règles (LINE COVEREDRATIO ≥ 0.90, BRANCH COVEREDRATIO ≥ 0.80) ; `check` dépend de la vérification, donc `./gradlew build` échoue sous le seuil. Exclusion **uniquement** du point d'entrée (`ApplicationKt` / `Application`) ; aucune autre exclusion pour gonfler le chiffre. Garde le fichier court et lisible.
- `.github/workflows/ci.yml` : rien à changer pour bloquer (le build lance `check`) ; ajoute seulement l'envoi du rapport JaCoCo HTML en artefact (sur succès et échec), sur le modèle de l'envoi existant des rapports de test.
- Preuve que le seuil bloque : monte temporairement le seuil des branches au-dessus de la valeur réelle, constate l'échec de `./gradlew build` (trace le message), puis remets 0.80.
- `./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ; relance une fois si Testcontainers/Ryuk). Donne les pourcentages finaux lus dans `build/reports/jacoco/test/jacocoTestReport.xml`.

## Rapport au lead (5 lignes max).


**Agent** · 2026-12-16 15:11 UTC

> *Outil `Read`* : <projet>/build.gradle.kts


**Agent** · 2026-12-16 15:11 UTC

> *Outil `Read`* : <projet>/.github/workflows/ci.yml


**Agent** · 2026-12-16 15:11 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 15:11 UTC

Pas de fichier de story CTT-23 dans `docs/stories/` ; je suis les consignes du lead. J'ajoute JaCoCo.


**Agent** · 2026-12-16 15:11 UTC

> *Outil `Edit`* : <projet>/build.gradle.kts


**Agent** · 2026-12-16 15:11 UTC

> *Outil `Edit`* : <projet>/build.gradle.kts


**Agent** · 2026-12-16 15:11 UTC

> *Outil `Edit`* : <projet>/.github/workflows/ci.yml


**Agent** · 2026-12-16 15:11 UTC

> *Outil `Bash`* : Raise branch threshold temporarily, build, then restore


**Agent** · 2026-12-16 15:13 UTC

Seuil bloquant confirmé, valeur remise à 0.80. Build final.


**Agent** · 2026-12-16 15:13 UTC

> *Outil `Bash`* : Run clean build and read final coverage


**Agent** · 2026-12-16 15:15 UTC

## Rapport au lead
- **Fichiers modifiés :** `<projet>/build.gradle.kts` (plugin `jacoco` de Gradle, rapport HTML et XML produit après `test`, seuils bloquants via `check`, seule exclusion : `Application*`) et `<projet>/.github/workflows/ci.yml` (rapport HTML de couverture envoyé en artefact `coverage-report`, `if: success() || failure()`). Aucune dépendance ajoutée.
- **Preuve que le seuil bloque :** avec le seuil des branches monté à 0.95, le build échoue : `Rule violated for bundle order-management: branches covered ratio is 0.84, but expected minimum is 0.95` → `BUILD FAILED`. J'ai remis 0.80 ensuite. Pas de TDD ici : la story ne touche que l'outillage, il n'y a pas de comportement métier à tester.
- **`./gradlew clean build` :** BUILD SUCCESSFUL. Couverture finale lue dans le XML : **96,6 % des lignes** (456/472) et **84,1 % des branches** (148/176). L'écart avec votre mesure initiale (96,0 / 82,7) vient très probablement de l'exclusion du point d'entrée.
- **À valider :** il n'y a pas de fichier de story CTT-23 dans `docs/stories/`, j'ai donc suivi uniquement vos consignes. L'artefact de rapport de test existant reste envoyé seulement en cas d'échec ; je n'y ai pas touché.
- Rien n'a été commité ; `docs/`, `CLAUDE.md` et `.claude/` sont intacts.
