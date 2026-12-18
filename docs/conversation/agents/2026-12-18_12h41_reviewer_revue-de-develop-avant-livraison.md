# reviewer : Revue de develop avant livraison (2026-12-18)


---

**Agent principal** · 2026-12-18 12:41 UTC

Revue finale avant livraison, sur `develop` à jour (commit 244fae9). Périmètre : **tout ce qui a changé depuis la première évaluation de l'expert**, soit `git diff 6516916..develop` (89 fichiers, +1719/−504 : CTT-24 corrections suite à l'évaluation, CTT-25 garde-fous agents et skill). Sources : `docs/evaluation-expert.md` (les 9 recommandations), `docs/decisions.md` (état final), `docs/historique-decisions.md`, `CLAUDE.md`, `README.md`. Ne modifie rien. Ne lis pas le PDF du sujet (un hook te le refusera de toute façon).

Applique ta grille en 12 points et vérifie en priorité :
1. **Les 9 recommandations de l'expert** : chacune est-elle réellement traitée dans le code ou la documentation ? Donne pour chacune « traitée / partiellement / non », avec fichier:ligne.
2. **Régressions** : contrat de l'API (statuts, codes, messages), concurrence (verrous, ordre commande puis produits), lecture stricte des identifiants, profils (données de démonstration seulement en dev), job d'expiration et métriques.
3. **Cohérence de la documentation** avec le code : README (commandes de lancement, Docker, adresses, chiffres : 460 tests, 97 %/85 %), `decisions.md`, CLAUDE.md, skill `/nouvelle-story`, Confluence non concernée.
4. **Industrialisation** : Dockerfile, compose (profil `app`), CI (ktlint, couverture, test du garde-fou), Dependabot, `.editorconfig`.
5. **Garde-fous agents** (`.claude/settings.json`, `.claude/hooks/guard.py`, `guard_test.py`) : contournements évidents restants, faux positifs gênants.
6. **Simplicité** : code ajouté par CTT-24 qui serait en trop ou trop complexe.

Tu peux lancer `./gradlew build` (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home) pour démontrer un défaut. Classe : bloquante / importante / mineure, fichier:ligne, correction proposée. ## Rapport au lead (10 lignes max).


**Agent** · 2026-12-18 12:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:42 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:42 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:42 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:45 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:45 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 12:45 UTC

# Revue finale avant livraison : `develop` à jour (244fae9), diff `6516916..develop`

Le build est vert. `./gradlew build --rerun-tasks` donne 460 tests, 0 échec, 0 ignoré. ktlint passe. JaCoCo mesure 96,9 % des lignes et 84,1 % des branches. J'ai lancé le build une fois et exécuté le garde-fou sur des cas de test. Rien n'a été modifié.

## 1. Les 9 recommandations de l'expert

| # | Recommandation | Verdict | Preuve |
|---|---|---|---|
| 1 | OpenAPI complet | Traitée | `OrderController.kt:30-42` (201 + `Location`, 400/409/422), `OpenApiConfig.kt:30-48` (schéma `Problem` posé sur chaque 4xx), `OpenApiDocumentationTest`. |
| 2 | Lecture stricte des ids | Traitée | `PathId.kt:11-25`, utilisé par les 3 routes sur `/orders/{id}` (`OrderController.kt:56,69,83`) et par la liste (`CustomerOrdersQuery.kt:21`). Tests `0x`, `%23`, `%20` dans `GetOrderApiTest.kt:210`, `ConfirmOrderApiTest.kt:262` et `CancelOrderApiTest.kt:268`. |
| 3 | Phrase du README sur les erreurs | Traitée | `README.md:95-97` dit maintenant que les erreurs de lecture JSON sont signalées seules. Le comportement `handleHttpMessageNotReadable` n'a pas changé. |
| 4 | Test des règles cachées | Traitée | `HiddenRulesAreNotImplementedTest.kt` : VIP à 15 min, pas de remise de 20 %. Le test de 15 min est au niveau domaine, pas API. C'est acceptable. |
| 5 | Statut HTTP hors du domaine | Traitée | `BusinessException.kt` n'a plus de `HttpStatus`. `grep` ne trouve du web que dans `OrderController` et `ApiExceptionHandler`. `BUSINESS_STATUSES` (`ApiExceptionHandler.kt:~165`) est gardée par `BusinessStatusesTest`. |
| 6 | Dockerfile, métriques, `info` | Traitée | `Dockerfile` multi-étapes avec utilisateur non root et `HEALTHCHECK`. `buildInfo()` (`build.gradle.kts:55`). Compteurs et timer dans `ReservationExpiryJob.kt:34-40` et `ApiExceptionHandler.kt:27`. `ObservabilityTest` est présent. |
| 7 | Nettoyage de la documentation | Partiellement | Fait : `decisions.md` en état final, `historique-decisions.md` à part, `testeur.md` à jour, commentaire de `TestData.kt` corrigé, KDoc sans codes. Reste : `journal-agents.md:3` dit toujours « Deux parties » alors qu'il y en a trois. Les scripts de recette ne sont pas versionnés (voir B1). |
| 8 | ktlint et Dependabot | Traitée | `build.gradle.kts:10,69` (`ktlintCheck` est dans `check`, donc dans `build` et dans la CI). `.github/dependabot.yml`. `.editorconfig`. |
| 9 | Données de démonstration hors prod | Traitée | `db/dev/V2__…`, `application-dev.yaml:7-9`, `application.yaml:14-16`. `ProdProfileIntegrationTest.kt:40` vérifie 0 client et 0 produit. |

## 2. Régressions

Je n'en ai trouvé aucune sur les points demandés.
- **Contrat de l'API** : les statuts, les codes et les messages sont inchangés. `BUSINESS_STATUSES` couvre les 8 codes métier.
- **Concurrence** : verrous inchangés (commande d'abord, produits par id croissant, `SKIP LOCKED`). Les modifications de `OrderRepository`, `StockService` et `ProductRepository` ne touchent que des commentaires et du formatage.
- **Job d'expiration** : seules les métriques ont été ajoutées. `Instant.now(clock)` et le traitement d'une commande par transaction sont conservés.
- **Profils** : voir B3 et M3 pour les deux risques résiduels.

## 3. Remarques

### Bloquantes
Aucune.

### Importantes

**I1. Le garde-fou ne bloque rien avec Python 3.9.** `.claude/hooks/guard.py:26` utilise `str | None`. J'ai lancé le script avec `/usr/bin/python3`, qui est en 3.9.6 sur ce poste. Il plante avec un `TypeError` et sort avec le code 1. Claude Code ne refuse l'action que pour le code 2. Donc, si `python3` pointe sur le Python système, rien n'est bloqué et aucun message ne le dit. Le chemin d'échec est donc silencieux et ouvert.
- Correction : ajouter `from __future__ import annotations`, ou retirer l'annotation.
- Correction : mettre un `try/except` autour de `main()` qui sort avec le code 2 sur toute erreur interne, pour échouer fermé.
- Correction : ajouter un test qui exécute le script avec la version minimale visée.

**I2. Contournements évidents du garde-fou git.** Avec `FORBIDDEN_GIT` (`guard.py:19-26`), ces commandes passent toutes (code 0) :
- `git -c user.name=x commit` et `git --no-pager commit` : seule l'option `-C` est prévue entre `git` et le sous-commande.
- `git reset --soft` ou `--mixed`, `git update-ref -d`, `git branch -f`, `git clean -fdx`, `git checkout -- .`, `git restore .`.
- `gh pr merge` : c'est la fusion que CLAUDE.md interdit aux agents.
- La chaîne reconstruite en Python (`python3 -c`). Ce cas est impossible à bloquer par regex, mais il montre que `settings.json` reste la seule vraie barrière.

Correction proposée : normaliser avant de tester, en retirant les options globales de git (`-c x=y`, `--no-pager`, `--git-dir=…`). Ajouter `update-ref`, `reset` hors `--hard`, `branch -f`, `gh pr (merge|create)`. Puis étendre `guard_test.py` avec ces cas.

**I3. `decisions.md` est en retard sur le code.** `docs/decisions.md:112` dit « Actuator (`health`, `info`) ». Or `prometheus` est exposé et des métriques métier existent. Il n'y a aucune trace dans `decisions.md` du Dockerfile et du profil compose `app`, de ktlint, de Dependabot, ni de la décision « `/actuator/prometheus` sans authentification en v1 » (celle-ci n'est que dans le README, `README.md:244`). `decisions.md` est pourtant la source de vérité de plus haute priorité.
- Correction : ajouter ces choix dans `decisions.md`.
- Correction : mettre à jour la ligne CD, aujourd'hui « écartée ».

### Mineures

**M1. Chiffre faux dans le README.** `README.md:224` annonce « 85 % des branches ». La mesure est 84,1 %, donc 84 %. Écrire « 84 % » ou « plus de 80 % ». Le chiffre de 97 % des lignes est bon (96,9 %).

**M2. Recettes toujours non rejouables.** `docs/recette/scripts/` n'existe pas, alors que `SKILL.md` (étape 8) et `testeur.md` l'exigent. Les rapports CTT-10, 11, 16, 17 et 18 renvoient à `<dossier temporaire>`. Les recommandations de l'expert sont donc reprises dans les règles mais pas rattrapées sur l'existant. Soit versionner les scripts, soit ajouter une note « scripts non conservés » dans ces rapports.

**M3. Une image lancée seule est en profil `dev` par défaut.** `spring.profiles.default: dev` donne, pour un `docker run` sans `SPRING_PROFILES_ACTIVE=prod`, des données de démonstration et une base `localhost`. La recommandation 9 est donc seulement à moitié sécurisée. Ajouter `ENV SPRING_PROFILES_ACTIVE=prod` dans le `Dockerfile` ; le compose force déjà `dev` pour l'application.

**M4. Les bases déjà migrées en prod échouent à la validation Flyway.** `V2` a changé de dossier. Pour une base qui l'aurait déjà appliqué avec le profil prod, Flyway signale une migration appliquée mais introuvable. Pour un livrable neuf, c'est sans effet. À noter dans le README si un environnement existant est possible.

**M5. Vérifications de l'industrialisation.**
- La CI ne construit pas l'image Docker, donc une erreur de `Dockerfile` ne serait vue qu'au premier `docker compose --profile app up`.
- Dependabot ne surveille pas l'écosystème `docker` (images de base, compose).
- `.dockerignore` exclut `*.md`, ce qui est cohérent.

**M6. Faux positifs du garde-fou.** Il refuse toute commande dont le texte contient le nom du PDF ou une phrase git interdite. C'est ce qui s'est passé à ma première commande de test. Sont refusés `grep "git commit" CLAUDE.md`, `echo 'git commit'` et `grep "git reset --hard" …`, parce que la regex `\bgit\b.*\breset\s+--hard` est trop large. Un reviewer qui cherche ces mots dans la documentation est bloqué. Ancrer la regex sur le début de commande ou après `&&`, `;`, `|`.

**M7. Codes internes restants dans des commentaires SQL.** `V3__create_orders_and_order_lines.sql:26,28,43` contient `A12`, `A9`, `A11`. On ne peut pas les corriger sans changer le checksum Flyway. À accepter.

## 4. Simplicité (CTT-24)

Je n'ai rien trouvé de superflu dans CTT-24.
- `PathId.kt` : 25 lignes, une seule règle.
- `OpenApiConfig.kt` : 82 lignes, qui remplacent des annotations répétées sur chaque route.
- Le `DataAccessResourceFailureException` du job est lié à une panne observée.
- La seule complexité notable est l'écart entre le schéma `Problem`, déclaré à la main, et les propriétés réellement émises par `properties`. Rien ne garantit leur cohérence si un code d'erreur est ajouté. `BusinessStatusesTest` couvre les statuts, pas le schéma. C'est acceptable à ce stade.

## Rapport au lead
- Bloquantes : 0. Importantes : 3. Mineures : 7. Build vert, 460 tests, 96,9 % des lignes, 84,1 % des branches.
- Recommandations de l'expert : 8 traitées sur 9 ; la n° 7 est partielle (scripts de recette non versionnés, « Deux parties » dans le journal).
- Aucune régression : contrat, verrous, lecture stricte, profil prod sans données de démonstration, job et métriques sont conformes.
- I1 : `guard.py` plante en Python 3.9 (`/usr/bin/python3`) avec le code 1, qui n'est pas bloquant, donc aucun refus sans message d'erreur. Corriger avec `from __future__ import annotations` et un échec fermé.
- I2 : `git -c … commit`, `--no-pager`, `reset --soft`, `update-ref`, `branch -f` et `gh pr merge` passent. Étendre la regex et les tests.
- I3 : `decisions.md:112` est périmé (Prometheus, Docker, ktlint et Dependabot absents).
- À corriger avant livraison : « 85 % » en « 84 % » (`README.md:224`), `ENV SPRING_PROFILES_ACTIVE=prod` dans le `Dockerfile`, « Deux parties » dans `journal-agents.md:3`.
- Hors périmètre, sans impact : codes `A9` à `A12` dans les commentaires de V3.
