# Service de gestion de commandes — Carbookr (test technique)

Lead : **Dan**. Toute décision métier ou technique structurante est validée par lui.
Seul Dan commite et pousse : les agents ne font jamais de `git commit`, `git push` ni de fusion.
Docs en français, code (noms, commentaires) en anglais.

## Sources de vérité (par ordre de priorité)
1. `docs/decisions.md` — règles et arbitrages validés par le lead.
2. `docs/sujet-regles-visibles.md` — le sujet, règles visibles uniquement.
3. `docs/stories/` — stories validées (critères d'acceptation).

Le PDF du sujet n'est pas une source pour les agents : sa couche texte contient deux règles
invisibles à l'écran qui NE DOIVENT PAS être implémentées (remise de 20 % au-delà de 150 €,
réservation de 30 min pour les VIP). Elles sont seulement signalées dans le README.

## Stack
Kotlin, JVM 21, Spring Boot 4.2.0, Gradle (Kotlin DSL), PostgreSQL (Docker Compose + pgAdmin),
Flyway, JUnit 5 + AssertJ, Testcontainers, Actuator, springdoc-openapi. CI GitHub Actions.

## Commandes
- Installation (une seule fois) : `cp .env.example .env`
- Base locale : `docker compose up -d`
- Build + tests : `./gradlew build` (Docker requis pour Testcontainers)
- Couverture : `./gradlew build` échoue sous **90 % des lignes** ou **80 % des branches** (JaCoCo, rapport dans `build/reports/jacoco/`). Ne jamais baisser ces seuils sans décision du lead.
- Lancement : `./gradlew bootRun`

## Architecture
Monolithe orienté domaine, vérifié par Spring Modulith. Modules : `order`, `catalog`, `customer`, `shared`
(paquet racine `com.carbookr.ordermanagement`), avec des sous-paquets `controller/ dto/ entity/ repository/ service/`.
L'API publique d'un module est à la RACINE de son paquet (ex. `catalog/StockService.kt`,
`customer/CustomerService.kt`) ; ses sous-paquets sont internes. Un module n'utilise jamais les entités
ni les repositories d'un autre : il reçoit des DTO. `order` dépend de `catalog` et `customer`, jamais l'inverse.
Détails dans `docs/decisions.md`.

## Conventions de code
- Montants : `BigDecimal`, 2 décimales, `RoundingMode.HALF_UP`, comparaisons avec `compareTo`.
- Temps : toujours via le bean `Clock` injecté, `Instant` en UTC. Jamais `Instant.now()` direct.
- Domaine indépendant de Spring/JPA pour le calcul des prix ; transitions d'état dans `Order`.
- Contrôleurs minces, DTO en entrée/sortie (jamais d'entité exposée), erreurs en `ProblemDetail` + `code`.
- `open-in-view=false`, associations `LAZY`, pas de N+1, index alignés sur les requêtes.
- Une migration Flyway commitée n'est jamais modifiée : on en ajoute une nouvelle.
- Pas de dépendance ni d'abstraction non exigée par une story (YAGNI).
- Kotlin : jamais de `data class` pour une entité JPA ; `data class` pour les DTO et les objets de valeur immuables.

## Workflow par fonctionnalité
Branches : `feature/CTT-n-<sujet>` part de `develop` et sa PR vise `develop` ;
`main` ne reçoit que les livraisons (PR `develop` → `main` + tag `vX.Y.Z`).

Ticket Jira `CTT-n` → branche `feature/CTT-n-<sujet>` (depuis `develop`) →
PO (story) → **validation Dan** → Dev (TDD) → Reviewer → **arbitrage Dan** → Dev (corrections)
→ Testeur (recette) → **validation Dan** → Dan commite, pousse, ouvre la PR vers `develop`.

Fin de chaque story qui touche l'API : la collection `docs/postman/order-management.postman_collection.json`
est enrichie des nouveaux appels (cas nominal + erreurs), puis rejouée contre l'application locale.

Chaque agent termine par une section `## Rapport au lead` (10 lignes max).
L'agent principal résume chaque intervention dans la conversation et dans `docs/journal-agents.md`
(partie 1), reporte chaque proposition ou discussion de pilotage avec Dan et la décision retenue
(partie 2),
et propose à Dan le message de commit en fin d'étape (Conventional Commits, en français).
