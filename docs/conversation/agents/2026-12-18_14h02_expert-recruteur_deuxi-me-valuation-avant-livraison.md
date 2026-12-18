# expert-recruteur : Deuxième évaluation avant livraison (2026-12-18)


---

**Agent principal** · 2026-12-18 14:02 UTC

Deuxième évaluation, avant la livraison v1.0.0, à la demande du lead. État évalué : le dépôt tel qu'il est sur le disque (develop f7a4598 + la recette finale, pas encore commitée, dans `docs/recette/recette-v1.md` et `docs/recette/scripts/`). Ne modifie rien d'autre que `docs/evaluation-expert.md`. Ne lis pas le PDF du sujet (un hook le refuse ; le sujet visible est dans `docs/sujet-regles-visibles.md`).

Ta première évaluation (8,0/10, 9 recommandations) est dans `docs/evaluation-expert.md`. **Garde-la telle quelle** et ajoute à la fin une section `## Deuxième évaluation (2026-12-18, avant v1.0.0)` contenant :
1. Pour chacune des 9 recommandations : traitée / partiellement / non, avec la preuve (fichier:ligne).
2. La grille de 10 critères, avec une note par critère et l'écart avec la première évaluation.
3. La **note globale sur 10**, justifiée.
4. Ce qui reste à améliorer, trié par impact, en distinguant **ce qui mérite d'être fait avant la livraison de ce soir** (court, important) de ce qui relève des évolutions (déjà citées : JWT v2.0.0, CD/publication d'image).
5. Le regard d'un recruteur sur la démarche avec les agents IA : outillage (`.claude/` : agents, settings, hook, skill), journal, preuve du pilotage par le lead.

Tu peux lancer `./gradlew build` (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home) et `python3 .claude/hooks/guard_test.py`. Sois exigeant et factuel, comme un recruteur. ## Rapport au lead (10 lignes max) : note, écart, points avant livraison.


**Agent** · 2026-12-18 14:02 UTC

> *Outil `Read`* : <projet>/docs/evaluation-expert.md


**Agent** · 2026-12-18 14:02 UTC

> *Outil `Bash`* : Show history, status and file list


**Agent** · 2026-12-18 14:02 UTC

> *Outil `Bash`* : Run full build with tests in background


**Agent** · 2026-12-18 14:02 UTC

> *Outil `Bash`* : Diff stats since first evaluation baseline


**Agent** · 2026-12-18 14:02 UTC

> *Outil `Bash`* : Print key source files with line numbers


**Agent** · 2026-12-18 14:02 UTC

> *Outil `Bash`* : Read README and uncommitted diffs


**Agent** · 2026-12-18 14:03 UTC

> *Outil `Bash`* : Print infra, config, and hidden rules test


**Agent** · 2026-12-18 14:03 UTC

> *Outil `Bash`* : Check tags, internal codes, HTTP leaks, sizes


**Agent** · 2026-12-18 14:03 UTC

> *Outil `Bash`* : Summarize build result, tests and coverage


**Agent** · 2026-12-18 14:03 UTC

> *Outil `Bash`* : List executed tasks and run hook tests


**Agent** · 2026-12-18 14:03 UTC

> *Outil `Bash`* : Read agent tooling config and hook


**Agent** · 2026-12-18 14:03 UTC

> *Outil `Read`* : <transcripts>


**Agent** · 2026-12-18 14:04 UTC

> *Outil `Bash`* : Probe guard hook with sample commands (read-only)


**Agent** · 2026-12-18 14:04 UTC

> *Outil `Bash`* : Probe guard hook with sample commands (read-only)


**Agent** · 2026-12-18 14:04 UTC

> *Outil `Bash`* : Read decisions document


**Agent** · 2026-12-18 14:04 UTC

> *Outil `Bash`* : Read final acceptance report, script, testeur agent


**Agent** · 2026-12-18 14:05 UTC

> *Outil `Bash`* : Check version refs, tracked IDE files, authorship


**Agent** · 2026-12-18 14:05 UTC

> *Outil `Bash`* : Find journal entries for CTT-24 to 26


**Agent** · 2026-12-18 14:05 UTC

> *Outil `Bash`* : Check service, entity imports, test details


**Agent** · 2026-12-18 14:05 UTC

> *Outil `Bash`* : Check running containers and port 8081


**Agent** · 2026-12-18 14:05 UTC

> *Outil `Bash`* : Start the app on port 8081 and wait for health


**Agent** · 2026-12-18 14:05 UTC

> *Outil `Bash`* : Probe API behaviours, actuator and OpenAPI


**Agent** · 2026-12-18 14:05 UTC

> *Outil `Bash`* : Stop the application


**Agent** · 2026-12-18 14:05 UTC

> *Outil `Bash`* : Check journal header and doc drift


**Agent** · 2026-12-18 14:06 UTC

> *Outil `Bash`* : Find version references across repo


**Agent** · 2026-12-18 14:08 UTC

> *Outil `Write`* : <projet>/docs/evaluation-expert.md


**Agent** · 2026-12-18 14:08 UTC

> *Outil `Bash`* : Confirm only additions to the evaluation file


**Agent** · 2026-12-18 14:08 UTC

> *Outil `Bash`* : Check whether new commits appeared and .kotlin tracking


**Agent** · 2026-12-18 14:09 UTC

> *Outil `Bash`* : Check gitignore for .kotlin directory


**Agent** · 2026-12-18 14:09 UTC

> *Outil `Bash`* : Confirm first part matches committed version


**Agent** · 2026-12-18 14:11 UTC

> *Outil `Read`* : <projet>/docs/evaluation-expert.md


**Agent** · 2026-12-18 14:13 UTC

> *Outil `Write`* : <projet>/docs/evaluation-expert.md


**Agent** · 2026-12-18 14:13 UTC

> *Outil `Bash`* : Confirm the evaluation file only gained lines


**Agent** · 2026-12-18 14:13 UTC

J'ai ajouté la deuxième évaluation à la fin de `docs/evaluation-expert.md` : 160 lignes ajoutées, aucune supprimée, la première évaluation est restée intacte. La note passe de 8,0 à **9,1 / 10**. Les 9 recommandations sont toutes traitées. Quatre points courts restent à régler avant la livraison de ce soir.

**Vérifications faites**
- **Build** : `./gradlew build --rerun-tasks` passe avec 460 tests, aucun échec. Couverture : 96,9 % des lignes, 84,1 % des branches. ktlint tourne dans le build.
- **Garde-fou** : `guard_test.py` donne 12 tests OK sous Python 3.14.
- **Application** : je l'ai lancée sur le port 8081 sans créer de commande, puis arrêtée.
  - Les identifiants mal formés (`0x1`, ` 1`) sont refusés en 400 sur toutes les routes.
  - Swagger documente bien la création en 201, avec ses erreurs.
  - Les métriques Prometheus sont exposées.
  - `/actuator/info` annonce la version `0.0.1-SNAPSHOT`.
- **Règles cachées** : toujours non implémentées. Elles ont maintenant un test dédié (`HiddenRulesAreNotImplementedTest`) et sont couvertes par la recette.

**Notes par critère (écart avec la première évaluation)**

| Critère | Note | Écart |
|---|---|---|
| Conformité au sujet | 10 | +1 |
| Architecture | 9 | +1 |
| Qualité du code | 9 | +1 |
| Modèle de domaine | 9 | +1 |
| API REST | 9 | +2 |
| Persistance | 9 | +1 |
| Concurrence | 9 | = |
| Tests | 9 | +1 |
| Industrialisation | 8 | +2 |
| Démarche et pilotage | 9 | +1 |

**Avant la livraison de ce soir**
1. **Version** : passer à `1.0.0` dans `build.gradle.kts:12`, aligner la version de Swagger (codée en dur à `"1.0"` dans `OpenApiConfig.kt:29`) et le nom du jar dans `recette-v1.md`. Aucun test ne fixe la valeur exacte, donc rien ne casse.
2. **Fichier temporaire commité** : le commit de recette `01dae66`, fait pendant mon évaluation, contient `.kotlin/sessions/kotlin-compiler-13959854835487999045.salive`. C'est un fichier du compilateur Kotlin, créé par mon build qui tournait à ce moment-là. Il a déjà disparu du disque, d'où le ` D` dans `git status`. Il faut le retirer du dépôt et ajouter `.kotlin/` au `.gitignore`.
3. **Phrase trop absolue** : « aucun agent ne peut commiter… » (`README.md:276`, `decisions.md:132`) est faux. J'ai soumis au hook des commandes fabriquées, sans les exécuter : `G=git; $G commit`, `python3 -c "os.system('git commit …')"` et une lecture du PDF par motif glob passent toutes. La formule « garde-fou contre les erreurs, pas contre la malveillance » serait plus juste.
4. **Livraison** : CI verte, PR `develop` → `main`, puis tag `v1.0.0` avec quelques lignes de notes de version.

**Évolutions, après la livraison**
- Déjà prévues : JWT (v2.0.0) et publication automatique de l'image Docker.
- À ajouter :
  - logs structurés avec un identifiant de corrélation ;
  - `lock_timeout` sur les verrous de commande ;
  - index sur `order_line.product_id` (migration V4) ;
  - un objet du domaine à la place du DTO web dans `OrderService` ;
  - des classes de test d'API moins longues.

**Non vérifié** : je n'ai pas rejoué le script de recette ni la collection Postman, pas construit l'image Docker, et pas testé le garde-fou sous Python 3.9.

## Rapport au lead
- Note : **9,1 / 10** (8,0 → 9,1, soit +1,1). API et industrialisation +2, concurrence stable, les autres critères +1.
- Build : 460 tests, 0 échec, couverture 96,9 % / 84,1 %, ktlint OK ; garde-fou : 12 tests OK.
- Recommandations : 9 sur 9 traitées, la 7 close par le commit `01dae66`.
- Avant ce soir (1) : version `1.0.0` (`build.gradle.kts:12`, `OpenApiConfig.kt:29`, `recette-v1.md`).
- Avant ce soir (2) : retirer le fichier `.kotlin/sessions/…salive` commité dans `01dae66`, ajouter `.kotlin/` au `.gitignore`.
- Avant ce soir (3) : nuancer « aucun agent ne peut… » (`README.md:276`, `decisions.md:132`), hook contournable.
- Avant ce soir (4) : CI verte, PR vers `main`, tag `v1.0.0` avec notes de version.
- Seul `docs/evaluation-expert.md` a été modifié ; application arrêtée.
