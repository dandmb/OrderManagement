# dev : Socle technique CTT-7 en TDD (2026-12-15)


---

**Agent principal** · 2026-12-15 00:06 UTC

Story : CTT-7 — Socle technique. Branche déjà active : feature/CTT-7-socle-technique (ne change pas de branche, ne commite pas).
Répertoire : <projet>. Lis d'abord CLAUDE.md et docs/decisions.md (sections « Choix techniques » et profils). Pas de story PO pour ce ticket : le périmètre ci-dessous, validé par le lead, fait foi.

## Environnement
- JDK par défaut = 17, JDK 21 dans /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home. Utilise une toolchain Gradle 21 (et lance Gradle avec JAVA_HOME pointant sur le JDK 21 si nécessaire).
- Docker est démarré (Testcontainers disponible).

## Étape 0 : versions (avant d'écrire le build)
Vérifie en ligne (start.spring.io / Maven Central via curl) que Spring Boot 4.2.0 est disponible, et choisis les versions compatibles de : Kotlin (2.x supporté par Boot 4.2), springdoc-openapi (ligne compatible Boot 4), Spring Modulith (ligne qui cible Boot 4.2), Testcontainers (géré par le BOM Boot si possible). Le plus simple : générer le squelette avec Spring Initializr (curl, type gradle-project-kotlin, language kotlin, bootVersion 4.2.0, javaVersion 21, groupId com.carbookr, artifactId order-management, packageName com.carbookr.ordermanagement), puis l'adapter. Si une dépendance n'a pas de version compatible, ne bricole pas : signale-le dans le rapport.

## Périmètre inclus
1. Projet Gradle Kotlin DSL + wrapper, Spring Boot 4.2.0, Kotlin 2.x, plugins kotlin-spring et kotlin-jpa, toolchain 21.
   Dépendances : web, data-jpa, validation, actuator, flyway (+ flyway-database-postgresql), driver postgresql, jackson module kotlin, springdoc (Swagger UI), spring-modulith (starter core + starter test), spring-boot-testcontainers + testcontainers postgresql, spring-boot-starter-test.
2. docker-compose.yml : PostgreSQL 17 + pgAdmin ; identifiants lus depuis .env (ajoute .env.example commité ; .env est déjà ignoré par .gitignore). Volume nommé pour les données.
3. src/main/resources : application.yaml (commun, aucun secret, spring.profiles.default: dev, open-in-view false, flyway, actuator exposant health et info uniquement, ddl-auto validate) ; application-dev.yaml (base du compose, Swagger UI actif) ; application-prod.yaml (DB_URL / DB_USER / DB_PASSWORD par variables d'environnement, Swagger UI et api-docs désactivés).
4. Flyway :
   - V1__create_customer_and_product.sql : table customer (id, name, status CHECK IN ('STANDARD','PREMIUM','VIP')), table product (id, name, unit_price NUMERIC(10,2) > 0, unit_weight_kg NUMERIC(10,3) > 0, stock_quantity INT >= 0). Pas de table orders (CTT-9).
   - V2__seed_customers_and_products.sql : 3 clients (un par statut) et ~5 produits avec prix, poids et stocks variés (dont un produit à stock faible pour les tests de stock futurs). Ids fixes et lisibles.
5. Paquet com.carbookr.ordermanagement : classe Application ; shared/config/ClockConfig (bean Clock UTC). Pas d'entités, pas de gestionnaire d'erreurs (reportés à CTT-9). Ne crée pas de modules vides inutiles.
6. Tests (TDD : écris chaque test, vois-le échouer, puis fais-le passer ; garde 2-3 lignes de sortie rouge par comportement) :
   - test Spring Modulith : ApplicationModules.of(Application::class.java).verify() ;
   - classe utilitaire de test MutableClock (Clock avec advance(Duration)) + un test unitaire de MutableClock ;
   - configuration Testcontainers partagée (@ServiceConnection PostgreSQL 17) réutilisable par les futurs tests ;
   - test d'intégration : le contexte démarre, Flyway a appliqué V1/V2, les données de départ sont présentes (3 clients, N produits) ;
   - /actuator/health renvoie UP ; /v3/api-docs répond 200.
   Le scheduler n'existe pas encore : rien à désactiver pour l'instant.
7. CI : .github/workflows/ci.yml, déclenché sur push et pull_request, ubuntu-latest, JDK 21 (temurin), setup-gradle avec cache, ./gradlew build (Docker est disponible sur les runners ubuntu pour Testcontainers).

## Hors périmètre
Gestionnaire ProblemDetail, entités, endpoints métier, Dockerfile, sécurité.

## Fin
`./gradlew build` doit passer localement. Vérifie aussi que `docker compose config` est valide (sans démarrer pgAdmin inutilement).
Termine par « ## Rapport au lead » (concis) : versions retenues et pourquoi, fichiers créés, traces TDD rouge → vert, écarts ou choix non couverts à valider, résultat de ./gradlew build.


**Agent** · 2026-12-15 00:06 UTC

> *Outil `Bash`* : List repo and read decisions


**Agent** · 2026-12-15 00:06 UTC

> *Outil `Bash`* : Check available Spring Boot versions


**Agent** · 2026-12-15 00:06 UTC

> *Outil `Bash`* : List relevant initializr dependency ids


**Agent** · 2026-12-15 00:06 UTC

> *Outil `Bash`* : Generate skeleton via Spring Initializr


**Agent** · 2026-12-15 00:06 UTC

> *Outil `Bash`* : Check Modulith, springdoc, Kotlin versions


**Agent** · 2026-12-15 00:06 UTC

> *Outil `Bash`* : Check springdoc and modulith Boot targets


**Agent** · 2026-12-15 00:06 UTC

> *Outil `Bash`* : Check Modulith 2.2.0 boot target


**Agent** · 2026-12-15 00:06 UTC

> *Outil `Bash`* : Check Boot BOM managed versions


**Agent** · 2026-12-15 00:07 UTC

> *Outil `Bash`* : Copy wrapper files into repo


**Agent** · 2026-12-15 00:07 UTC

Now the build file.


**Agent** · 2026-12-15 00:07 UTC

> *Outil `Write`* : <projet>/build.gradle.kts


**Agent** · 2026-12-15 00:07 UTC

> *Outil `Bash`* : Write modularity test and run it (expect red)


**Agent** · 2026-12-15 00:08 UTC

> *Outil `Bash`* : Show red failure reason


**Agent** · 2026-12-15 00:08 UTC

> *Outil `Bash`* : Add Application and rerun (expect green)


**Agent** · 2026-12-15 00:08 UTC

Now MutableClock: test first.


**Agent** · 2026-12-15 00:08 UTC

> *Outil `Bash`* : Write MutableClock test and run (expect red)


**Agent** · 2026-12-15 00:09 UTC

Compile-time red; I'll also show a behavioural red with a deliberately incomplete `advance`.


**Agent** · 2026-12-15 00:09 UTC

> *Outil `Bash`* : Stub MutableClock, run test (expect red on advance)


**Agent** · 2026-12-15 00:10 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/MutableClock.kt


**Agent** · 2026-12-15 00:10 UTC

> *Outil `Bash`* : Run MutableClock test (expect green)


**Agent** · 2026-12-15 00:11 UTC

Now the integration tests (written before the Testcontainers config, ClockConfig, YAML and migrations).


**Agent** · 2026-12-15 00:11 UTC

> *Outil `Bash`* : Write integration test and run (expect red)


**Agent** · 2026-12-15 00:11 UTC

> *Outil `Bash`* : Add Testcontainers config, run (expect red on behaviours)


**Agent** · 2026-12-15 00:11 UTC

Context fails on the missing `Clock` bean. Adding `ClockConfig`.


**Agent** · 2026-12-15 00:11 UTC

> *Outil `Bash`* : Add ClockConfig, rerun to see remaining reds


**Agent** · 2026-12-15 00:12 UTC

Clock, health, api-docs now green; Flyway/seed tests red (no tables). Let me check the subject for catalog hints before writing migrations.


**Agent** · 2026-12-15 00:12 UTC

> *Outil `Bash`* : Read subject and journal


**Agent** · 2026-12-15 00:12 UTC

> *Outil `Bash`* : Write Flyway V1 and V2 migrations


**Agent** · 2026-12-15 00:12 UTC

Now the YAML configuration.


**Agent** · 2026-12-15 00:12 UTC

> *Outil `Bash`* : Write YAML configs and run all tests


**Agent** · 2026-12-15 00:13 UTC

All green. Now Docker Compose, `.env.example` and CI.


**Agent** · 2026-12-15 00:13 UTC

> *Outil `Bash`* : Write compose, env example, CI; validate compose


**Agent** · 2026-12-15 00:13 UTC

> *Outil `Bash`* : Check latest GitHub Action versions


**Agent** · 2026-12-15 00:13 UTC

> *Outil `Bash`* : Bump action versions, require env vars in compose


**Agent** · 2026-12-15 00:14 UTC

Fixing the healthcheck line the sed over-matched.


**Agent** · 2026-12-15 00:14 UTC

> *Outil `Bash`* : Fix healthcheck, run full clean build


**Agent** · 2026-12-15 00:14 UTC

> *Outil `Bash`* : Summarize test results and git status


**Agent** · 2026-12-15 00:14 UTC

## Rapport au lead

Le socle CTT-7 est en place et `./gradlew clean build` passe (JDK 21) : 11 tests, 0 échec. `docker compose config` est valide avec `.env.example`, pgAdmin n'a pas été démarré. Rien n'est commité.

**Versions retenues** (vérifiées sur start.spring.io et Maven Central)
- **Spring Boot 4.2.0** : disponible, c'est la version par défaut d'Initializr.
- **Kotlin 2.4.21** : c'est la version que gère Boot 4.2.0.
- **Testcontainers 2.0.5** : géré par Boot, pas de version écrite à la main. Gradle 9.9.4 vient du wrapper généré.
- **Spring Modulith 2.2.0** : Initializr propose encore 2.2.0-M1, mais la version finale 2.2.0 existe sur Central et est construite avec Boot 4.2.0.
- **springdoc 3.3.0** : Initializr propose 3.2.1 ; la 3.3.0 est plus récente et utilise aussi Boot 4.2.0.
- **CI** : checkout v7, setup-java v6, setup-gradle v6 (dernières versions majeures).

**Fichiers créés** (dans `<projet>/`)
- Build : `build.gradle.kts`, `settings.gradle.kts`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`, `.gitattributes`.
- Environnement : `docker-compose.yml`, `.env.example`, `.github/workflows/ci.yml`.
- Code : `src/main/kotlin/com/carbookr/ordermanagement/Application.kt` et `shared/config/ClockConfig.kt`.
- Ressources : `src/main/resources/application.yaml`, `application-dev.yaml`, `application-prod.yaml`, `db/migration/V1__create_customer_and_product.sql`, `V2__seed_customers_and_products.sql`.
- Tests : `src/test/kotlin/com/carbookr/ordermanagement/ModularityTest.kt`, `ApplicationIntegrationTest.kt`, `support/MutableClock.kt`, `support/MutableClockTest.kt`, `support/TestcontainersConfiguration.kt`.

**Traces TDD (rouge → vert)**
- **Modulith** : `Unresolved reference 'Application'` → vert une fois `Application` créée.
- **MutableClock** : avec un `advance` volontairement vide, `advance moves the current instant forward by the given duration() FAILED` → vert.
- **Démarrage du contexte** : `NoSuchBeanDefinitionException` (pas de bean `Clock`), tous les tests d'intégration rouges → vert avec `ClockConfig`.
- **Flyway et données de départ** : `PSQLException` (tables absentes) sur les 3 tests concernés → vert avec V1/V2.
- **Limite du TDD sur 3 tests** : santé UP, `/v3/api-docs` et « actuator n'expose pas `/env` » n'ont échoué que parce que le contexte ne démarrait pas. Ce dernier passe même sans configuration, car Boot n'expose par défaut que `health` ; l'exposition `health,info` est quand même écrite explicitement.

**À valider**
1. **Identifiants** : `BIGINT` identity, avec des ids fixes 1–3 (clients) et 1–5 (produits), et les séquences recalées après l'insertion. UUID n'avait pas été tranché.
2. **Profil des tests** : les tests tournent avec le profil par défaut `dev`, et la base Testcontainers remplace celle du compose. Il n'y a pas de 3e profil, mais l'option « Swagger désactivé en prod » n'est pas testée : il faudrait `DB_URL`, ou une autre approche.
3. **Valeurs par défaut en dev** : `application-dev.yaml` a des valeurs de secours alignées sur `.env.example`, car Spring ne lit pas `.env`. Ce sont des identifiants locaux, pas des secrets.
4. **Choix pris sans consigne** :
   - Le compose s'arrête si une variable obligatoire manque (`${VAR:?}`).
   - J'ai ajouté un healthcheck à Postgres et fixé l'image `dpage/pgadmin4:9`.
   - Le produit 5 est volontairement à stock faible (stock 2).
   - Seul `spring-modulith-starter-core` est gardé côté main : Initializr ajoutait aussi les modules jpa, observability, actuator et runtime, que j'ai retirés (YAGNI).

Proposition de commit : `build(CTT-7): socle technique Spring Boot 4.2, PostgreSQL, Flyway, Modulith et CI`


**Agent** · 2026-12-15 00:33 UTC

> *Outil `Bash`* : Check setup-gradle wrapper validation option and upload-artifact version


**Agent** · 2026-12-15 00:33 UTC

`validate-wrappers` exists in setup-gradle v6 and is already on by default. I'll still set it explicitly so the intent is visible. Applying the compose and CI changes (1, 4).


**Agent** · 2026-12-15 00:33 UTC

> *Outil `Bash`* : Bind compose ports to localhost, rewrite CI workflow


**Agent** · 2026-12-15 00:33 UTC

> *Outil `Bash`* : Confirm host_ip binding and find CLAUDE.md line


**Agent** · 2026-12-15 00:33 UTC

> *Outil `Edit`* : <projet>/CLAUDE.md


**Agent** · 2026-12-15 00:33 UTC

> *Outil `Read`* : <projet>/build.gradle.kts


**Agent** · 2026-12-15 00:33 UTC

Now `build.gradle.kts` (3, 7). `testcontainers-junit-jupiter` is unused: no `@Testcontainers` or `@Container` anywhere.


**Agent** · 2026-12-15 00:33 UTC

> *Outil `Bash`* : Unify versions, drop unused dep, add allOpen


**Agent** · 2026-12-15 00:33 UTC

Now the YAML cleanup (8).


**Agent** · 2026-12-15 00:34 UTC

> *Outil `Bash`* : Remove default-valued config lines


**Agent** · 2026-12-15 00:34 UTC

Now the singleton container (5).


**Agent** · 2026-12-15 00:34 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/TestcontainersConfiguration.kt


**Agent** · 2026-12-15 00:34 UTC

Now the integration tests (2, 6). I'm rewriting the Flyway check and splitting the seed tests.


**Agent** · 2026-12-15 00:34 UTC

> *Outil `Bash`* : Rewrite flyway and seed tests, run them


**Agent** · 2026-12-15 00:34 UTC

> *Outil `Bash`* : Mutation: stop Flyway at V1, expect red, restore


**Agent** · 2026-12-15 00:35 UTC

> *Outil `Bash`* : Strengthen flyway check, rerun mutation, restore


**Agent** · 2026-12-15 00:36 UTC

> *Outil `Bash`* : Show flyway red detail; mutate seed stock, expect red, restore


**Agent** · 2026-12-15 00:36 UTC

Both mutations caught their regressions, and the files are restored. Next is the prod-profile test, written before touching anything else.


**Agent** · 2026-12-15 00:36 UTC

> *Outil `Bash`* : Write prod test, run with Swagger enabled in prod (expect red), restore


**Agent** · 2026-12-15 00:37 UTC

With Swagger turned on in prod the test is red (302 and 200 instead of 404). After restoring the prod config, I'm running the full clean build.


**Agent** · 2026-12-15 00:37 UTC

> *Outil `Bash`* : Full clean build, count tests and container starts


**Agent** · 2026-12-15 00:38 UTC

## Rapport au lead

Toutes les corrections arbitrées sont faites. Il y a un écart sur le point 2 et une ligne laissée de côté au point 8. `./gradlew clean build` passe : 14 tests, 0 échec, et `docker compose config` est valide.

1. **Ports du compose** : fait. Postgres et pgAdmin n'écoutent plus que sur `127.0.0.1`.
2. **Vérification Flyway** : fait, avec un écart. Une simple vérification « rien d'en attente ni en échec » laissait passer le cas où V2 n'est pas appliquée : en arrêtant Flyway à V1 (`spring.flyway.target: "1"`), V2 a l'état `ABOVE_TARGET` et non `PENDING`. Le test exige donc que toutes les migrations connues soient en `SUCCESS`, ce qui couvre aussi l'attente et l'échec. Trace : `expected: SUCCESS but was: ABOVE_TARGET` → vert.
3. **allOpen** : fait pour `Entity`, `MappedSuperclass` et `Embeddable`.
4. **CI** : fait.
   - Push limité à `main`, plus les pull requests.
   - `contents: read` et annulation des runs obsolètes.
   - La validation du wrapper existe dans setup-gradle v6 et y est déjà active par défaut ; je l'ai écrite explicitement pour que l'intention soit visible.
   - Les rapports de tests sont téléversés en cas d'échec (upload-artifact v7).
5. **Conteneur singleton** : fait. Il démarre une seule fois, reste exposé via `@ServiceConnection`, et fermer un contexte ne l'arrête plus (`destroyMethod = ""`). Un seul conteneur créé pour les deux contextes Spring ; KDoc mis à jour.
6. **Données de départ** : fait, en 3 tests (les 3 clients avec leur statut, les produits 1 à 5, le stock 2 du produit 5). Ces tests passent d'emblée puisque les données existent déjà ; je les ai donc fait échouer par modification temporaire, puis restaurée. Arrêter Flyway à V1 les fait échouer tous les trois, et passer le stock du produit 5 à 3 dans V2 fait échouer le test de stock.
7. **Versions et dépendance** : fait. Les versions sont deux `val`, et `testcontainers-junit-jupiter` est retiré car rien ne l'utilise.
8. **Valeurs par défaut** : fait pour les trois lignes citées. J'ai laissé `springdoc.*.enabled: true` dans `application-dev.yaml` : c'est aussi une valeur par défaut, mais elle documente « Swagger ouvert en dev ». À trancher.
10. **CLAUDE.md** : fait, seule la ligne de la commande de base locale a changé.

**Test du profil prod** (`ProdProfileIntegrationTest`) : rouge, puis vert.
- En activant Swagger dans `application-prod.yaml` le temps d'un essai, on obtient `expected: 404 but was: 200` sur `/v3/api-docs` et `expected: 404 but was: 302` sur `/swagger-ui.html`.
- Une fois la configuration restaurée, les deux tests passent, et les logs confirment que le profil actif est bien `prod`.

Nouveau fichier : `<projet>/src/test/kotlin/com/carbookr/ordermanagement/ProdProfileIntegrationTest.kt`. Rien n'est commité.
