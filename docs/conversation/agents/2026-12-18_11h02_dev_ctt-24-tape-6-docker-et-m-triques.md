# dev : CTT-24 étape 6 : Docker et métriques (2026-12-18)


---

**Agent principal** · 2026-12-18 11:02 UTC

CTT-24, étape 6 (recommandation 6 de docs/evaluation-expert.md), branche feature/CTT-24-corrections-evaluation (arbre propre). Ne commite rien, ne change pas de branche, ne touche ni à docs/ ni à README.md. Choix validés par le lead : `Dockerfile` multi-étapes + application dans le compose ; dépendance `micrometer-registry-prometheus` autorisée (aucune autre). Code et configuration simples et lisibles.

1. **Dockerfile multi-étapes** (+ `.dockerignore`) : étape de build avec un JDK 21 (`./gradlew bootJar -x test`, les tests tournent en CI), étape d'exécution sur un JRE 21 léger, utilisateur non root, port 8080, `HEALTHCHECK` sur `/actuator/health` si simple.
2. **Compose** : service `app` sous un profil `app` (le `docker compose up -d` actuel ne doit lancer que PostgreSQL et pgAdmin, comme aujourd'hui), construit depuis le Dockerfile, dépendant de PostgreSQL en bonne santé, exposé sur `127.0.0.1:${APP_PORT:-8080}`. Pour qu'un recruteur puisse tester tout de suite, l'application dans le compose tourne en profil **dev** (données de démonstration, Swagger) avec l'URL de la base surchargée par variable d'environnement vers le service PostgreSQL. Ajoute `APP_PORT` à `.env.example` si utilisé. Objectif : `cp .env.example .env` puis `docker compose --profile app up -d --build` → API sur le port 8080, sans JDK installé.
3. **Métriques** : `micrometer-registry-prometheus`, endpoint `/actuator/prometheus` exposé (avec `health`, `info`). Métriques métier simples via `MeterRegistry` : nombre de commandes expirées par le job (compteur), durée d'un passage du job (timer), conflits de version traduits en 409 (compteur). Tags sobres, pas d'identifiants en tag.
4. **`/actuator/info`** alimenté par le build (`springBoot { buildInfo() }`) : nom, version, date de build.
5. **Tests** : l'endpoint `/actuator/prometheus` répond et contient les métriques métier ; le compteur d'expirations augmente après un passage du job qui expire une commande ; `/actuator/info` contient la version. TDD : tests d'abord, trace le rouge. Seuil de couverture respecté.
6. **Vérification manuelle** (le port 8080 peut être occupé par une application du lead : utilise `APP_PORT=8082` pour le test) : `docker compose --profile app up -d --build`, puis `curl` sur `/actuator/health`, une création de commande et `/actuator/prometheus` ; ensuite `docker compose --profile app stop app` (ne supprime pas le conteneur PostgreSQL existant ni ses volumes).

`./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ; relance une fois si Testcontainers/Ryuk). ## Rapport au lead (8 lignes max) : fichiers, taille de l'image, résultat des vérifications manuelles, traces rouges, nombre de tests.


**Agent** · 2026-12-18 11:02 UTC

> *Outil `Bash`* : List project files and show build and config


**Agent** · 2026-12-18 11:02 UTC

> *Outil `Bash`* : Read job, handler, and related tests


**Agent** · 2026-12-18 11:02 UTC

> *Outil `Read`* : <transcripts>


**Agent** · 2026-12-18 11:03 UTC

> *Outil `Bash`* : Find constructor usages and settings


**Agent** · 2026-12-18 11:03 UTC

> *Outil `Bash`* : Read more test context


**Agent** · 2026-12-18 11:03 UTC

> *Outil `Bash`* : Add metric tests to existing test classes


**Agent** · 2026-12-18 11:03 UTC

Now the observability test (Prometheus endpoint and build info).


**Agent** · 2026-12-18 11:03 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/ObservabilityTest.kt


**Agent** · 2026-12-18 11:03 UTC

> *Outil `Bash`* : Compile tests to observe red


**Agent** · 2026-12-18 11:04 UTC

Red at compile time for the job. Now the job implementation.


**Agent** · 2026-12-18 11:04 UTC

> *Outil `Bash`* : Implement job metrics and run targeted tests


**Agent** · 2026-12-18 11:05 UTC

> *Outil `Bash`* : Show failure messages


**Agent** · 2026-12-18 11:05 UTC

Three reds captured. Now the handler counter.


**Agent** · 2026-12-18 11:05 UTC

> *Outil `Bash`* : Implement handler counter, prometheus, build info; rerun tests


**Agent** · 2026-12-18 11:06 UTC

All green. Now Dockerfile, `.dockerignore`, compose, `.env.example`.


**Agent** · 2026-12-18 11:06 UTC

> *Outil `Bash`* : Create Dockerfile, dockerignore, compose app service


**Agent** · 2026-12-18 11:06 UTC

> *Outil `Bash`* : Check env files and existing postgres container config


**Agent** · 2026-12-18 11:06 UTC

Profile isolation confirmed. Now the manual run on port 8082.


**Agent** · 2026-12-18 11:06 UTC

> *Outil `Bash`* : Build image and start app service on port 8082


**Agent** · 2026-12-18 11:08 UTC

> *Outil `Bash`* : Manual checks with curl against the container


**Agent** · 2026-12-18 11:08 UTC

Checks pass, PostgreSQL was not recreated. Stopping the app (and pgadmin, which wasn't running before).


**Agent** · 2026-12-18 11:08 UTC

> *Outil `Bash`* : Stop app and pgadmin containers


**Agent** · 2026-12-18 11:08 UTC

> *Outil `Bash`* : Run full clean build and summarize tests and coverage


**Agent** · 2026-12-18 11:09 UTC

## Rapport au lead
- **Fichiers créés** : `Dockerfile` (build sur `eclipse-temurin:21-jdk`, exécution sur `21-jre-alpine`, utilisateur `app` non root, `HEALTHCHECK` par wget), `.dockerignore`, `ObservabilityTest.kt`. **Modifiés** : `build.gradle.kts` (`micrometer-registry-prometheus` en runtimeOnly, `buildInfo()`), `docker-compose.yml` (service `app` sous le profil `app`, en profil dev), `.env.example` (`APP_PORT`), `application.yaml` (endpoint `prometheus` exposé), `ReservationExpiryJob.kt`, `ApiExceptionHandler.kt`, et 4 tests existants ajustés.
- **Métriques** : `orders_reservations_expired_total`, `orders_reservation_expiry_pass_seconds` (timer) et `orders_concurrent_modifications_total`. Aucun tag.
- **Image** : 282 MB. Sans profil, `docker compose config` ne liste que postgres et pgadmin. Avec le profil, le service `app` s'ajoute.
- **Vérification manuelle** sur le port 8082 : health renvoie `UP`, le conteneur est `healthy`, la création de commande renvoie 201, et `/actuator/prometheus` montre les 3 métriques. `/actuator/info` renvoie le nom, la version `0.0.1-SNAPSHOT` et la date de build. Le conteneur PostgreSQL n'a pas été recréé. J'ai ensuite arrêté `app`, ainsi que pgadmin que le `up` avait démarré.
- **Effets de bord à connaître** : il n'y a pas de `.env` sur le poste, j'ai donc lancé avec `--env-file .env.example`. La commande de test 1555 reste dans ta base locale.
- **Traces rouges** :
  - job : `Too many arguments for 'constructor(...)': ReservationExpiryJob` ;
  - conflits : `MeterNotFoundException: No meter with name 'orders.concurrent.modifications'` ;
  - prometheus : `expected: 200 but was: 404` ;
  - info : `Expecting "{}" To match JSON path "$.build.name"`.
- **À valider** : `/actuator/prometheus` est exposé sans authentification, en prod aussi. Le test d'info vérifie que la version est présente, pas sa valeur, pour ne pas casser à chaque montée de version.
- **Résultat** : `./gradlew clean build` passe, avec 460 tests et 0 échec. Couverture : 97 % des lignes, 85 % des branches.
