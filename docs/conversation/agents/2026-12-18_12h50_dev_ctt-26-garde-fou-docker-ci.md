# dev : CTT-26 : garde-fou, Docker, CI (2026-12-18)


---

**Agent principal** · 2026-12-18 12:50 UTC

CTT-26, branche feature/CTT-26-corrections-revue-finale (déjà créée depuis develop). Ne commite rien, ne change pas de branche, ne touche ni à docs/, ni au README, ni à CLAUDE.md. Attention : un hook PreToolUse refuse toute commande Bash dont le texte contient une commande Git qui écrit l'historique ou le nom du PDF du sujet ; pour écrire des fichiers qui contiennent ces textes, utilise les outils Write/Edit, pas `echo` ou un heredoc dans Bash.

Corrections arbitrées par le lead (revue finale) :

1. **`.claude/hooks/guard.py`, robustesse (I1)** : compatible Python 3.9 (`from __future__ import annotations` ou suppression de l'annotation `str | None`) ; **échec fermé** : toute erreur interne (JSON illisible, exception) → message clair sur stderr et code 2.
2. **Contournements (I2)** : ignorer les options globales de git placées avant la sous-commande (`-c x=y`, `-C path`, `--no-pager`, `--git-dir=…`, `--work-tree=…`) ; bloquer aussi `reset` quand il déplace la branche (`--hard`, `--soft`, `--mixed`, `--merge`, `--keep`, ou une référence de commit ; `git reset` seul ou `git reset -- fichier` pour désindexer peut rester autorisé : choisis la règle la plus simple et sûre, justifie-la en une ligne), `update-ref`, `branch -f/--force`, `clean -f`, `gh pr merge`, `gh pr create`.
3. **Faux positifs (M6)** : ne repérer une commande Git/gh qu'**en tête de commande** ou après un séparateur (`&&`, `||`, `;`, `|`, début de ligne, `$(`), pour que `grep "git commit" CLAUDE.md` ou `echo 'git push'` ne soient plus bloqués. Le contrôle du nom du PDF reste sur tout le texte (lecture = n'importe quelle commande qui le nomme).
4. **`.claude/hooks/guard_test.py`** : tous les nouveaux cas bloqués et autorisés (dont `grep "git commit" CLAUDE.md` autorisé, `git -c user.name=x commit` bloqué, `gh pr merge 3` bloqué, `git reset --soft HEAD~1` bloqué) ; plus un test qui exécute `guard.py` avec `/usr/bin/python3` (Python 3.9 du système) s'il existe, et vérifie qu'un `git commit` est bien refusé (code 2). Les tests doivent passer avec `python3` et avec `/usr/bin/python3`.
5. **Dockerfile (M3)** : `ENV SPRING_PROFILES_ACTIVE=prod` dans l'étape d'exécution ; vérifie que le compose force toujours `dev` pour le service `app` (données de démonstration), sinon corrige-le.
6. **CI (M5)** : une étape `docker build` de l'image (sans publication) dans `.github/workflows/ci.yml`, après le build Gradle. **Dependabot** : ajoute l'écosystème `docker` (répertoire racine, vers develop, hebdomadaire, groupé) dans `.github/dependabot.yml`.

Vérifie : `python3 .claude/hooks/guard_test.py` et `/usr/bin/python3 .claude/hooks/guard_test.py` verts ; `docker build .` réussit en local ; `./gradlew build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ; relance une fois si Testcontainers/Ryuk). ## Rapport au lead (8 lignes max) : fichiers, règle choisie pour `reset`, nombre de cas de test, résultats sous les deux versions de Python, résultat de `docker build`.


**Agent** · 2026-12-18 12:50 UTC

> *Outil `Bash`* : Inspect hooks, Docker and CI files


**Agent** · 2026-12-18 12:50 UTC

> *Outil `Read`* : <projet>/.claude/hooks/guard.py


**Agent** · 2026-12-18 12:50 UTC

> *Outil `Read`* : <projet>/.claude/hooks/guard_test.py


**Agent** · 2026-12-18 12:51 UTC

Je commence par les tests (rouge), puis la réécriture de `guard.py`.


**Agent** · 2026-12-18 12:51 UTC

> *Outil `Write`* : <projet>/.claude/hooks/guard_test.py


**Agent** · 2026-12-18 12:51 UTC

> *Outil `Bash`* : Run guard tests (expect red)


**Agent** · 2026-12-18 12:52 UTC

Rouge constaté (92 sous-cas en échec, dont `stdin=''` qui sort en code 1 au lieu de 2). Implémentation.


**Agent** · 2026-12-18 12:52 UTC

> *Outil `Write`* : <projet>/.claude/hooks/guard.py


**Agent** · 2026-12-18 12:52 UTC

Je simplifie la règle `reset` et le saut des préfixes avant de lancer les tests.


**Agent** · 2026-12-18 12:52 UTC

> *Outil `Edit`* : <projet>/.claude/hooks/guard.py


**Agent** · 2026-12-18 12:52 UTC

> *Outil `Edit`* : <projet>/.claude/hooks/guard.py


**Agent** · 2026-12-18 12:52 UTC

> *Outil `Bash`* : Run guard tests with both Pythons


**Agent** · 2026-12-18 12:53 UTC

Vert sous les deux versions. Je vérifie quelques cas limites hors suite (citations imbriquées) et compte les sous-cas.


**Agent** · 2026-12-18 12:53 UTC

> *Outil `Bash`* : Probe edge cases and count test subcases


**Agent** · 2026-12-18 12:55 UTC

> *Outil `Write`* : <dossier temporaire>


**Agent** · 2026-12-18 12:55 UTC

> *Outil `Bash`* : Run edge case probe


**Agent** · 2026-12-18 12:55 UTC

Garde-fou terminé. Je passe au Dockerfile, à la CI et à Dependabot.


**Agent** · 2026-12-18 12:55 UTC

> *Outil `Edit`* : <projet>/Dockerfile


**Agent** · 2026-12-18 12:55 UTC

> *Outil `Edit`* : <projet>/.github/workflows/ci.yml


**Agent** · 2026-12-18 12:55 UTC

> *Outil `Edit`* : <projet>/.github/dependabot.yml


**Agent** · 2026-12-18 12:55 UTC

Je vérifie qu'un profil `prod` existe bien, puis je lance `docker build` et `./gradlew build`.


**Agent** · 2026-12-18 12:55 UTC

> *Outil `Bash`* : Check for a prod Spring profile


**Agent** · 2026-12-18 12:55 UTC

> *Outil `Bash`* : Build the Docker image locally


**Agent** · 2026-12-18 12:56 UTC

> *Outil `Bash`* : Run full Gradle build


**Agent** · 2026-12-18 13:00 UTC

## Rapport au lead
Les six corrections sont faites et tout est vert. Rien n'a été commité ; `docs/`, le README et `CLAUDE.md` n'ont pas été touchés.

- **Fichiers modifiés :** `.claude/hooks/guard.py` (réécrit), `.claude/hooks/guard_test.py`, `Dockerfile`, `.github/workflows/ci.yml`, `.github/dependabot.yml`.
- **`guard.py` :** compatible Python 3.9, et toute erreur interne refuse l'action (message sur stderr, code 2). Une commande `git`/`gh` n'est plus repérée qu'en tête de commande : après `&&`, `||`, `;`, `|`, `&`, une nouvelle ligne, une parenthèse, `$(` ou un backtick (y compris entre guillemets doubles), ainsi que derrière `VAR=x`, `env`, `bash -c`, `sh -c` ou `eval`. Les options globales de git sont ignorées. Le nom du PDF reste cherché dans tout le texte.
- **Règle `reset` :** autorisé seulement seul ou sous la forme `git reset [-q] -- chemins`, tout le reste est bloqué. Justification : toute autre forme peut nommer un commit et déplacer la branche, et `git restore --staged` couvre le reste.
- **Tests :** 12 tests, environ 98 sous-cas, dont tous les cas demandés et un test qui lance `/usr/bin/python3`. Trace rouge : `FAILED (failures=92)`, par exemple `0 != 2 : {'command': 'grep "git commit" CLAUDE.md'}` et `2 != 1` (stdin vide). Après correction : `OK` avec `python3` (3.14.3) et avec `/usr/bin/python3` (3.9.6).
- **À valider :** une ligne `git push` à l'intérieur d'un heredoc dans Bash est maintenant refusée. Le garde-fou ne sait pas distinguer ce texte d'une commande, et refuser est le choix prudent ; il faut écrire ces contenus avec Write/Edit, comme tu l'as déjà demandé.
- **Docker :** `ENV SPRING_PROFILES_ACTIVE=prod` ajouté dans l'étape d'exécution, et `application-prod.yaml` existe bien. Le service `app` du compose force déjà `dev`, je ne l'ai pas modifié. La CI a une étape `docker build` après `./gradlew build`, et Dependabot couvre l'écosystème `docker` (groupe `docker-images`, vers develop, hebdomadaire).
- **Résultats :** `docker build .` réussit en local, et l'image porte bien `SPRING_PROFILES_ACTIVE=prod`. `./gradlew build` : BUILD SUCCESSFUL du premier coup.
