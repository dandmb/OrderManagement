# Évaluation du test technique — service de gestion de commandes Carbookr

Évaluateur : développeur back-end senior, extérieur au projet. Évaluation faite le 2026-12-16 sur la branche
courante (à jour de `develop`), sans modifier le projet.

## Ce qui a été vérifié

- **Build** : `./gradlew build --rerun-tasks` (JDK 21) → BUILD SUCCESSFUL, **433 tests, 0 échec, 0 ignoré**
  (rapports JUnit dans `build/test-results`). JaCoCo : **96,6 % des lignes, 84,1 % des branches**, seuil bloquant
  90 % / 80 % (`build.gradle.kts:85-97`).
- **Application** lancée sur le port 8081 avec la base PostgreSQL locale, sondée par HTTP (création, liste,
  confirmation, annulation, erreurs, OpenAPI, Actuator), puis arrêtée. La seule commande créée (VIP) a été annulée
  par l'API, ce qui a rendu son stock.
- **Lecture** : tout `src/main`, les tests de support, de prix et de concurrence, les migrations, la CI, Docker Compose,
  `README.md`, `docs/decisions.md`, `docs/journal-agents.md`, `docs/audit-simplification.md`, une recette, les agents.
  Je n'ai pas relu chaque story ni chaque classe de test ligne à ligne.

## Note globale : **8,0 / 10**

Pondération : conformité 15 %, puis 10 % pour l'architecture, la qualité du code, le domaine, l'API, la persistance,
la concurrence, les tests et la démarche, et 5 % pour l'industrialisation. La conformité pèse le plus parce que c'est
le premier filtre d'un test technique. L'industrialisation pèse moins parce que le sujet ne la demande pas.
Calcul : (9×15 + 8×10 + 8×10 + 8×10 + 7×10 + 8×10 + 9×10 + 8×10 + 6×5 + 8×10) / 100 = **8,05**, arrondi à 8,0.

## Les 10 critères

| # | Critère | Note | Justification |
|---|---|---|---|
| 1 | Conformité au sujet | 9 | Toutes les règles visibles sont implémentées : remises (`Discounts.kt:9-30`), port et kilo entamé (`ShippingFees.kt:18-36`), plancher à zéro (`OrderPricing.kt:17`), réservation de 15 min (`Order.kt:138`), libération par le job (`ReservationExpiryJob.kt:34-53`), annulation sous 24 h avec stock rendu (`Order.kt:109-118`, `OrderService.kt:105-110`). Les ambiguïtés sont tranchées et tracées (`decisions.md:9-21`). **Règles cachées absentes** : aucun taux de 20 % (`Discounts.kt:9-13`), durée « identical for every customer status » (`Order.kt:137-138`). Vérifié sur l'application : client VIP, 189,90 € → total 162,36 € (10 % puis 5 %, sans les 20 %) et échéance à `createdAt` + 15 min. Les règles cachées sont bien traitées : signalées dans le README (`README.md:9-12`), PDF exclu du dépôt (`.gitignore:22-23`) et interdit aux agents (`CLAUDE.md`). Il manque un test qui garde explicitement les 15 min pour un client VIP : `CreateOrderApiTest.kt:127` teste un client STANDARD. |
| 2 | Architecture | 8 | Le monolithe par domaine est vérifié par Spring Modulith (`ModularityTest.kt:10`, vert). Les API publiques sont à la racine des modules (`StockService.kt`, `CustomerService.kt`). Le module `order` ne voit que des DTO (`ProductSnapshot.kt`). Les choix écartés sont argumentés (`decisions.md:92-95`). Deux défauts : les exceptions métier portent un `HttpStatus` de Spring Web (`BusinessException.kt:6-11`), si bien que l'entité `Order` (`Order.kt:4-6`) et le module `catalog` (`InsufficientStockException.kt:12`) dépendent d'une notion HTTP. Le service reçoit aussi le DTO web aux champs nullables et refait des `checkNotNull` (`OrderService.kt:34-37`). |
| 3 | Qualité du code | 8 | Le code de production est court (1 430 lignes de Kotlin), bien nommé, sans `!!` ni `Instant.now()` direct (vérifié par grep). Les services font 3 à 4 lignes (`OrderService.kt:92-110`) et les commentaires expliquent le « pourquoi ». En revanche, beaucoup de KDoc renvoient à des codes internes (`C15-K5`, `Q13`, `C19-V1` : `OrderResponse.kt:14-16`, `OrderService.kt:86-89`) qu'un lecteur extérieur ne peut pas décoder. Deux façons de valider un identifiant d'URL cohabitent (`OrderController.kt:32` avec `Long` + `@Positive`, `CustomerOrdersQuery.kt:19-31` avec une analyse manuelle). Un commentaire est périmé (`TestData.kt:61-62` : « not exposed by the API yet »). |
| 4 | Modèle de domaine | 8 | Les transitions sont dans `Order` (`confirm`, `cancel`, `expire`, `Order.kt:98-128`) : contrôles avant toute modification, mutateurs `protected`, montants `updatable = false` et jamais recalculés (`Order.kt:69-95`). Le calcul des prix est pur et déterministe (`order/pricing`), et `PricingLine` échoue tôt sur une valeur invalide (`PricingLine.kt:11-15`). L'invariant « échéance présente = stock réservé » est explicite (`decisions.md:41`). Ce qui retient la note : le couplage HTTP des exceptions (critère 2), et le fait que la règle « seul un PENDING expire » soit un `check` (`Order.kt:122`), donc une erreur de programmation. C'est cohérent, mais le job s'appuie entièrement sur sa requête de verrouillage. |
| 5 | API REST | 7 | Les routes sont claires, avec 201 + `Location` absolue. Les erreurs suivent `ProblemDetail` avec un `code` stable, y compris pour 404, 405 et 500 (vérifié : `DELETE /orders/1` → 405 `METHOD_NOT_ALLOWED`, `/foo` → 404 `NOT_FOUND`), et la liste paginée valide ses paramètres. Faiblesses vérifiées : (a) **OpenAPI pauvre** : `POST /orders` y est documenté en `200` au lieu de `201`, aucune réponse d'erreur ni schéma `ProblemDetail`, aucun résumé (`/v3/api-docs`). (b) **Incohérence entre routes** : `GET /orders/0x1` et `GET /orders/%201` → 200 (commande 1), alors que `GET /customers/0x1/orders` → 400, contrairement à l'esprit de `decisions.md:37`. (c) Le README promet « toutes les erreurs listées d'un coup » (`README.md:74`), mais `{"shippingZone":"france","lines":[]}` ne renvoie que l'erreur de zone : `customerId` absent et `lines` vide ne sont pas signalés, car l'erreur de désérialisation court-circuite Bean Validation. |
| 6 | Persistance | 8 | Les migrations Flyway sont propres, avec des contraintes `CHECK` sur chaque énumération, les montants et le stock (`V1:16-18`, `V3:17-23`). L'index composite sert la liste et un index partiel sert le job (`V3:27-29`). L'unicité `(order_id, product_id)` sert aussi d'index (`V3:44`). On a `ddl-auto: validate` et `open-in-view: false` (`application.yaml:14-16`). Le N+1 est évité par fetch join et une pagination par identifiants (`OrderRepository.kt:17-41`), et un test compte les requêtes SQL (`SqlStatementRecorder.kt`). Réserves : le jeu de données de départ est une migration versionnée, donc appliqué aussi en prod (`V2__seed_customers_and_products.sql`). La clé étrangère `order_line.product_id` n'a pas d'index (`V3:41`), ce qui est sans effet aujourd'hui. |
| 7 | Concurrence et cohérence | 9 | C'est le point fort du projet. Le décrément est conditionnel et atomique (`ProductRepository.kt:16-23`), les produits sont verrouillés par id croissant (`StockService.kt:26`, `:40`) et `reserve` est en `MANDATORY` (`StockService.kt:24`). Une seule règle de verrouillage, « la commande d'abord, puis les produits », avec un verrou pessimiste à la lecture (`OrderRepository.kt:25-27`). Le job prend une transaction par commande avec `SKIP LOCKED` et revérifie la commande (`OrderRepository.kt:63-66`, `ReservationExpiryJob.kt:59-64`), et un passage s'arrête si la base tombe (`ReservationExpiryJob.kt:45-48`). `@Version` reste en filet de sécurité. La liste lit le comptage et la page dans un même instantané (`REPEATABLE_READ`, `OrderService.kt:70`). Seule limite, assumée : aucun délai maximal d'attente du verrou (`README.md:219-220`). |
| 8 | Tests | 8 | 433 tests sur un vrai PostgreSQL (Testcontainers), sans mocks. Les tables de prix reprennent les seuils exacts (`OrderPricingTest.kt:58-99`). Les tests de concurrence sont déterministes grâce à des transactions entrelacées (`ConfirmOrderConcurrencyTest.kt:134-189`), et les interblocages sont testés en rafale répétée (`CreateOrderConcurrencyTest.kt:115-130`). Le nombre de requêtes SQL est vérifié et l'horloge est pilotable (`MutableClock.kt`). Réserves : certaines classes sont très longues (`CreateOrderApiTest.kt`, 460 lignes ; `CustomerOrdersApiTest.kt`, 458). L'attente d'observation de 500 ms peut donner un faux succès sur une machine lente (`ConfirmOrderConcurrencyTest.kt:192`, reconnu dans le journal). Un test attend 3 s pour prouver une absence (`ReservationExpirySchedulingTest.kt:71`). Les scripts de recette ne sont pas versionnés (`docs/recette/CTT-17-expiration-reservations.md:9` renvoie à un répertoire temporaire), donc les recettes ne sont pas rejouables. |
| 9 | Industrialisation | 6 | Points positifs : CI GitHub Actions avec validation du wrapper, annulation des exécutions concurrentes, permissions minimales, rapports publiés et seuil de couverture bloquant (`ci.yml:8-45`). Deux profils, avec des secrets prod en variables d'environnement (`application-prod.yaml`) et un test du profil prod. Docker Compose avec contrôle de santé et ports en `127.0.0.1` (`docker-compose.yml:9`, `:12-16`). Manques : aucun `Dockerfile` ni image de l'application (CD écartée, `decisions.md:111`). Aucune métrique (`/actuator/metrics` → 404 ; seuls `health` et `info` sont exposés, `application.yaml:24-28`), `/actuator/info` vide. Pas de logs structurés ni d'identifiant de corrélation, pas d'analyse statique (ktlint, detekt), pas de mise à jour automatique des dépendances. |
| 10 | Démarche et pilotage | 8 | La traçabilité est exceptionnelle : décisions numérotées (`decisions.md`), une story et une recette par fonctionnalité, une branche et une PR par ticket (`git log` : 16 PR fusionnées), et un journal qui sépare les propositions de l'IA des décisions du candidat (`journal-agents.md:83-174`). L'esprit critique est réel et documenté : pagination imposée (`:111`), mécanisme de confirmation tardive jugé trop complexe et simplifié (`:120`), verrouillage pessimiste préféré à l'optimiste (`:128-129`), « comment résoudre ? » plutôt que documenter (`:130`). Le candidat a aussi commandé un audit de simplicité (`audit-simplification.md`). Contreparties : le processus est lourd pour un test technique (environ 2 600 lignes de documentation pour 1 430 de production), avec beaucoup de retouches (verrous refaits en CTT-18/19, environ 1 300 lignes retirées en CTT-20 à 22). `decisions.md` empile des révisions dans des cellules de tableau illisibles (`decisions.md:37-45`). Certains documents ont dérivé : l'agent `testeur` doit écrire des tests dans `acceptance/` (`.claude/agents/testeur.md:13`), qui n'existent plus ; le journal annonce « Deux parties » et en contient trois (`journal-agents.md:3`). |

## Points forts

1. **Concurrence maîtrisée et prouvée** : une règle de verrouillage unique, un décrément atomique ordonné, `SKIP LOCKED`
   pour le job, et des tests d'entrelacement déterministes. Peu de candidats vont jusque-là.
2. **Domaine net** : calcul des prix pur et testé aux seuils exacts, transitions dans `Order` qui contrôlent avant de
   modifier, montants figés à la création.
3. **Règles cachées repérées, isolées et non implémentées**, avec une trace claire dans le README et un garde-fou
   dans le processus : le PDF est interdit aux agents.
4. **Qualité vérifiée par l'outillage** : 433 tests sur un vrai PostgreSQL, couverture bloquante, Spring Modulith,
   comptage des requêtes SQL, CI.
5. **Pilotage critique et traçable** des propositions de l'IA, avec des remises en cause qui ont réellement
   simplifié le code (`confirmOrder` en 3 lignes).

## Points faibles (du plus grave au moins grave)

1. **Contrat d'API documenté de façon incomplète ou fausse** : l'OpenAPI annonce `200` pour la création, et aucune
   erreur n'y est décrite. Le README affirme que toutes les erreurs de validation sont listées en une fois, ce qui
   est faux dès qu'un champ est mal typé (vérifié).
2. **Validation incohérente entre routes** : `/orders/0x1` et `/orders/%201` sont acceptés, alors que
   `/customers/0x1/orders` est refusé. Beaucoup d'efforts ont été mis sur les cas limites d'une seule route
   (`decisions.md:37`), au détriment de la cohérence d'ensemble.
3. **Concepts HTTP dans le domaine** : `BusinessException` porte un `HttpStatus`, utilisé par l'entité `Order` et
   par le module `catalog`.
4. **Industrialisation minimale pour un service « prêt pour la prod »** : ni image Docker, ni métriques, ni logs
   corrélables, ni analyse statique.
5. **Documentation dense et en partie périmée** : codes de décision omniprésents dans le code, `decisions.md`
   difficile à lire, définitions d'agents et commentaires de test qui ne correspondent plus à la pratique, recettes
   non rejouables.
6. **Volume et retouches** : le processus a produit beaucoup d'allers-retours (implémentation, puis révision, puis
   simplification). Le résultat final est bon, mais le coût est élevé pour ce périmètre.

## Recommandations (par priorité)

| Priorité | Recommandation | Effort | Gain attendu |
|---|---|---|---|
| 1 | Compléter l'OpenAPI : `@ResponseStatus(CREATED)` ou `@ApiResponse(201)` sur la création, réponses 400/404/409/422 avec un schéma `ProblemDetail` + `code`, résumés des opérations | Faible | Contrat exploitable par un client et cohérent avec le README, ce qu'un recruteur regarde en premier dans Swagger |
| 2 | Harmoniser la lecture des identifiants d'URL : même règle stricte pour `/orders/{id}` que pour la liste, ou relâcher la liste ; ajouter les tests `0x1` et espace | Faible | Un seul comportement, plus d'écart entre documentation et réalité |
| 3 | Corriger la phrase du README sur « toutes les erreurs d'un coup », ou cumuler les erreurs de désérialisation et de validation | Faible | Fin d'une affirmation fausse et vérifiable |
| 4 | Ajouter un test de non-régression explicite sur les règles cachées : client VIP réservé 15 min, aucune remise de 20 % au-delà de 150 € | Faible | Garde-fou visible sur le piège du sujet |
| 5 | Sortir le statut HTTP des exceptions métier (correspondance code → statut dans `ApiExceptionHandler`) | Moyen | Domaine et `catalog` indépendants du web, comme le prévoit l'architecture |
| 6 | Ajouter un `Dockerfile` multi-étapes (ou `bootBuildImage`), Micrometer + Prometheus (temps de passage du job, commandes expirées, conflits) et `info` alimenté par le build | Moyen | Service livrable et observable |
| 7 | Nettoyer la documentation : `decisions.md` en état final, historique à part ; KDoc sans codes internes ; `testeur.md` et `TestData.kt:61-62` à jour ; scripts de recette versionnés | Moyen | Lisible par un nouvel arrivant, recettes rejouables |
| 8 | Ajouter ktlint ou detekt à la CI et Dependabot | Faible | Style et dépendances surveillés automatiquement |
| 9 | Déplacer le jeu de données de départ vers une migration propre au profil dev (`spring.flyway.locations`) | Faible | Aucune donnée de démonstration en production |

## En une phrase

Un candidat qui maîtrise la cohérence transactionnelle et le domaine et qui pilote l'IA avec esprit critique, mais
qui a soigné les coulisses (processus, cas limites) davantage que la vitrine (contrat OpenAPI, cohérence de l'API,
livrable exploitable).

## Rapport au lead

- Note globale : **8,0 / 10** (conformité 9, architecture 8, code 8, domaine 8, API 7, persistance 8, concurrence 9, tests 8, industrialisation 6, démarche 8).
- Build revérifié : `./gradlew build --rerun-tasks` → 433 tests, 0 échec ; couverture 96,6 % des lignes et 84,1 % des branches.
- Règles cachées absentes, vérifiées dans le code et sur l'application (VIP : 162,36 €, réservation de 15 min) et bien signalées dans le README.
- Défauts vérifiés sur l'application (port 8081) : OpenAPI en `200` pour la création et sans erreurs ; `/orders/0x1` et `/orders/%201` → 200 contre 400 pour la liste.
- Promesse du README sur les erreurs listées d'un coup fausse (une zone en minuscules masque les autres erreurs).
- Point fort majeur : la concurrence (verrou unique, `SKIP LOCKED`, tests d'entrelacement déterministes).
- Priorités : OpenAPI, cohérence de la validation des URL, README, test sur les règles cachées (effort faible) ; puis exceptions sans HTTP, Docker et métriques.
- Non vérifié en détail : chaque story et chaque classe de test ligne à ligne, la collection Postman (non rejouée).
- Application arrêtée ; une commande créée (id 1552) puis annulée par l'API, stock rendu ; aucun autre fichier modifié.

## Deuxième évaluation (2026-12-18, avant v1.0.0)

État évalué : `develop` à `f7a4598` (PR #17 à #23, tickets CTT-24 à CTT-26), plus la recette finale. Celle-ci n'était
pas commitée au début de l'évaluation. Elle l'a été pendant l'évaluation, dans le commit `01dae66` de la branche
`feature/CTT-26-recette-finale` (`recette-v1.md`, `scripts/`, notes en tête de 5 anciens rapports, README, journal).
Écart avec la première évaluation : 89 fichiers, +2 004 / −505 lignes (`git diff 6516916 f7a4598 --stat`), plus
`01dae66` (11 fichiers, +1 518 lignes).

### Ce qui a été vérifié

- **Build** : `./gradlew build --rerun-tasks` (JDK 21) → BUILD SUCCESSFUL, **460 tests, 0 échec, 0 erreur, 0 ignoré**
  (agrégat de `build/test-results/test/*.xml`). JaCoCo : **96,9 % des lignes, 84,1 % des branches**. Les tâches
  `ktlintMainSourceSetCheck` et `ktlintTestSourceSetCheck` ont tourné dans ce build.
- **Garde-fou** : `python3 .claude/hooks/guard_test.py` → 12 tests OK (Python 3.14). Je n'ai pas rejoué le test sous
  Python 3.9. J'ai aussi envoyé à `guard.py` des événements JSON fabriqués à la main (lecture seule, rien n'a été
  exécuté) : voir la section 4. Effet observé en direct : une de mes commandes Bash qui citait le nom du PDF a été
  refusée par le hook.
- **Application** : jar lancé sur le port 8081 (profil dev, base du compose), sondé puis arrêté. Je n'ai créé aucune
  commande. `/orders/0x1` → 400, `/orders/%201` → 400, `/customers/0x1/orders` → 400, `/orders/%2B1` → 200 (choix
  documenté). `{"shippingZone":"FRANCE","lines":[]}` → 400 avec les deux erreurs (`customerId`, `lines`).
  `/v3/api-docs` : `POST /orders` en 201/400/409/422 avec un résumé, et un corps `application/problem+json` → `Problem`
  sur les 4xx. `/actuator/prometheus` expose les 3 métriques métier. `/actuator/info` → `"version":"0.0.1-SNAPSHOT"`.
- **Lecture** : tout le code de production modifié (exceptions, gestionnaire d'erreurs, OpenAPI, `PathId`, contrôleurs,
  job), `Dockerfile`, compose, CI, Dependabot, `build.gradle.kts`, `.gitignore`, configuration, `decisions.md`, le
  journal (entrées du 2026-12-16 au 2026-12-18), `.claude/` (settings, hook, skill, `testeur.md`), `recette-v1.md` et
  le début de `recette-v1.py`. Je n'ai **pas** rejoué le script de recette ni le lanceur Postman (je reprends les
  résultats rapportés dans `recette-v1.md:6`), ni relu `historique-decisions.md` en entier.

### 1. Suivi des 9 recommandations

| # | Recommandation | Statut | Preuve |
|---|---|---|---|
| 1 | OpenAPI complet | **Traitée** | 201 + en-tête `Location` + schéma (`OrderController.kt:28-37`) ; erreurs déclarées par route (`OrderController.kt:48-79`, `CustomerOrderController.kt:20-23`) ; schéma `Problem` déclaré une fois et rattaché à toutes les 4xx (`OpenApiConfig.kt:36-50`, `:52-76`) ; testé (`OpenApiDocumentationTest.kt`). Vérifié sur `/v3/api-docs`. Restes mineurs : le 500 n'est pas documenté (le filtre ne prend que les 4xx, `OpenApiConfig.kt:48`), et la version est codée en dur à `"1.0"` (`OpenApiConfig.kt:29`). |
| 2 | Identifiants d'URL harmonisés | **Traitée** | Une seule lecture (`PathId.kt:12-25`), utilisée par les 3 routes de commande (`OrderController.kt:54`, `:68`, `:83`) et par la liste (`CustomerOrdersQuery.kt:22`) ; tests `0x1` et espace ajoutés (`GetOrderApiTest.kt`, +18 lignes). Vérifié : 400 sur toutes les routes. `+1` reste accepté, et c'est écrit (`decisions.md:49`). |
| 3 | Phrase du README | **Traitée** (on a corrigé la phrase, on n'a pas cumulé les erreurs) | `README.md:95-97` et `decisions.md:51` disent maintenant qu'une valeur illisible est signalée seule. Vérifié : les erreurs de contraintes sont bien toutes listées d'un coup. |
| 4 | Test des règles cachées | **Traitée** | `HiddenRulesAreNotImplementedTest.kt:22-35` (VIP : 15 min) et `:37-58` (VIP 200 € → 171,00 €, pas de remise de 20 %). Le test est cité dans `decisions.md:9`. Ce sont des tests unitaires (domaine et prix), complétés en boîte noire par la recette (`recette-v1.md:58-65`). |
| 5 | Statut HTTP hors du domaine | **Traitée** | `BusinessException.kt:4-5` ne porte plus qu'un code, un message et des propriétés ; correspondance code → statut au seul endroit `ApiExceptionHandler.kt:164-173` ; `BusinessStatusesTest.kt:34-54` échoue si une exception n'a pas de statut ou si un statut n'a plus d'exception. Grep : plus aucun `org.springframework.http` dans `src/main` hors `shared/exception`, sauf `ResponseEntity` dans un contrôleur, ce qui est sa place. |
| 6 | Docker, métriques, info | **Traitée** | `Dockerfile:1-22` (multi-étapes, JRE 21, utilisateur non root, contrôle de santé, `prod` par défaut) ; service `app` sous un profil du compose (`docker-compose.yml:31-46`) ; image construite par la CI sans publication (`ci.yml:36-48`) ; Prometheus (`build.gradle.kts:39`, `application.yaml:31-35`) avec 3 métriques métier (`ReservationExpiryJob.kt:35-41`, `ApiExceptionHandler.kt:28-30`) ; `buildInfo()` (`build.gradle.kts:55-58`). Vérifié sur l'application. Je n'ai pas construit l'image moi-même : le journal l'atteste (`journal-agents.md:88`, `:96`). |
| 7 | Documentation à jour | **Traitée** | `decisions.md:3-5` décrit l'état final, l'historique est dans `historique-decisions.md` ; grep des codes internes (`C15-K5`, `Q13`…) dans `src` : vide ; `testeur.md:10-18` à jour (script versionné, aucune classe de test) ; commentaire de `TestData` corrigé (grep « not exposed » : vide) ; journal « Trois parties » (`journal-agents.md:3`). Scripts de recette versionnés dans `01dae66` (`docs/recette/scripts/recette-v1.py`, `postman-runner.mjs`). Les scripts d'origine de CTT-10/11/17/18/19 sont perdus ; une note de renvoi les remplace (`CTT-17-expiration-reservations.md:3`). |
| 8 | ktlint et Dependabot | **Traitée** | `build.gradle.kts:7`, `:66-77` (ktlint rattaché à `check`, donc bloquant, vu dans le build) ; `.github/dependabot.yml:1-32` (Gradle, Actions, Docker ; jamais de nouvelle version majeure de Java). Dependabot a déjà servi (`ac0e527`, PR #18). |
| 9 | Données de démo seulement en dev | **Traitée** | `application.yaml:13-15` (schéma seul), `application-dev.yaml:7-9` (ajoute `db/dev`), `db/dev/V2__seed_customers_and_products.sql` déplacée sans modification. L'effet de bord sur une base qui aurait déjà reçu ces données est écrit (`README.md:247-248`). |

Bilan : **9 recommandations traitées sur 9**.

### 2. Grille des 10 critères

| # | Critère | Note (1re → 2e) | Écart | Justification |
|---|---|---|---|---|
| 1 | Conformité au sujet | 9 → **10** | +1 | Le seul manque est comblé : les règles cachées ont un test dédié (`HiddenRulesAreNotImplementedTest.kt`), une recette en boîte noire (`recette-v1.md:58-65`) et la mention dans `decisions.md:7-9` et `README.md:9-12`. Les règles visibles sont inchangées et toujours vertes (460 tests). |
| 2 | Architecture | 8 → **9** | +1 | Le domaine et `catalog` ne connaissent plus HTTP (`BusinessException.kt:4-5`, `ApiExceptionHandler.kt:164-173`), et la frontière est gardée par un test. Modulith reste vert. Il reste un défaut : le service reçoit toujours le DTO web aux champs nullables et refait des `checkNotNull` (`OrderService.kt:33-37`). |
| 3 | Qualité du code | 8 → **9** | +1 | 201 renvois à des codes internes retirés (`journal-agents.md:90`), une seule lecture d'identifiant (`PathId.kt`), style imposé par ktlint. Le code reste court (1 581 lignes de Kotlin de production). Restes : la correspondance de `BUSINESS_STATUSES` passe par `getValue` (`ApiExceptionHandler.kt:38`), qui donnerait un 500 sur un code oublié (le test le couvre) ; la version du build est restée `0.0.1-SNAPSHOT` (`build.gradle.kts:12`). |
| 4 | Modèle de domaine | 8 → **9** | +1 | Le principal reproche (HTTP dans `Order` et `catalog`) est levé : `Order.kt` n'importe plus que du domaine et de JPA. Transitions, invariants et prix figés sont inchangés. Le `check` de `expire` reste une erreur de programmation, ce qui est cohérent avec la requête de verrouillage du job. |
| 5 | API REST | 7 → **9** | +2 | Les trois défauts vérifiés en première évaluation sont corrigés et revérifiés : OpenAPI en 201 avec les erreurs et `Problem`, identifiants stricts partout, README exact. Restes mineurs : 500 non documenté (`OpenApiConfig.kt:48`), version OpenAPI `"1.0"` codée en dur (`OpenApiConfig.kt:29`) alors que le build annonce `0.0.1-SNAPSHOT`, et une valeur JSON illisible masque toujours les autres erreurs (assumé, documenté). |
| 6 | Persistance | 8 → **9** | +1 | Plus de données de démonstration en prod (`application.yaml:13-15`, `application-dev.yaml:7-9`), sans réécrire de migration commitée. Reste : la clé étrangère `order_line.product_id` n'a toujours pas d'index (il faudrait une V4), ce qui est sans effet aujourd'hui. |
| 7 | Concurrence et cohérence | 9 → **9** | = | Rien n'a régressé. Le job et les conflits sont maintenant mesurables (`ReservationExpiryJob.kt:35-48`, `ApiExceptionHandler.kt:28-47`), et la recette rejoue les verrous de l'extérieur avec une transaction qui tient le verrou (`recette-v1.md:51-52`). La limite assumée reste : aucun délai maximal d'attente du verrou (`decisions.md:146`). |
| 8 | Tests | 8 → **9** | +1 | 460 tests (+27), dont des tests de contrat (`OpenApiDocumentationTest`), d'observabilité (`ObservabilityTest`), de correspondance des statuts (`BusinessStatusesTest`) et des règles cachées. La recette est enfin rejouable, et elle a été vérifiée capable d'échouer avec des mutants (`recette-v1.md:13`, `:73`). Restes : les classes d'API sont toujours longues (`CreateOrderApiTest.kt`, 463 lignes), l'attente de 500 ms est toujours là (`ConfirmOrderConcurrencyTest.kt:192`), et le script de recette fait 1 307 lignes et consomme 1 unité de stock par exécution (`recette-v1.md:38`). |
| 9 | Industrialisation | 6 → **8** | +2 | Image Docker (non root, contrôle de santé, `prod` par défaut), application dans le compose, image construite par la CI avec cache, Prometheus et `info`, ktlint bloquant, Dependabot sur trois écosystèmes, garde-fou des agents testé en CI (`ci.yml:30-31`). Manques : aucune publication d'image (assumé, cité en évolution), pas de logs structurés ni d'identifiant de corrélation, version de build non alignée sur la livraison, `.kotlin/` absent du `.gitignore` (un fichier de session du compilateur a été commité, section 4), `/actuator/prometheus` ouvert sans authentification (assumé, `README.md:249`). |
| 10 | Démarche et pilotage | 8 → **9** | +1 | Le pilotage par le lead est mieux prouvé qu'avant (détail en section 5) : refus de la proposition de l'IA de ne corriger qu'une partie des recommandations, garde-fous techniques plutôt que des consignes, revue finale dont les 3 points importants ont été corrigés. Contreparties : la documentation dépasse largement le code (environ 4 860 lignes de docs et `.claude/` pour 1 581 de production), et le README affirme qu'« aucun agent ne peut » écrire l'historique (`README.md:276`, `decisions.md:132`), ce qui est trop fort (section 4). |

### 3. Note globale : **9,1 / 10** (8,0 en première évaluation, +1,1)

Même pondération qu'en première évaluation (conformité 15 %, industrialisation 5 %, les huit autres critères 10 %) :
(10×15 + 9×10 + 9×10 + 9×10 + 9×10 + 9×10 + 9×10 + 9×10 + 8×5 + 9×10) / 100 = **9,10**.

Pourquoi la note monte : les recommandations n'ont pas été traitées en surface. Chacune a été corrigée, testée
(tests rouges puis verts tracés dans `journal-agents.md:84-92`) et revérifiée sur l'application, sans régression.
Les deux critères les plus faibles (API, industrialisation) gagnent 2 points. Pourquoi elle ne va pas plus haut : il
n'y a aucun défaut bloquant, mais quelques restes visibles par un relecteur attentif (version `0.0.1-SNAPSHOT` pour
une livraison v1.0.0, fichier de compilation commité, garde-fou présenté comme infranchissable, `checkNotNull` dans
le service, classes de test longues, pas de logs corrélables), plus un coût de processus toujours élevé pour ce
périmètre.

### 4. Ce qui reste à améliorer, par impact

**Avant la livraison de ce soir** (court, sans toucher au comportement) :

| # | Action | Effort | Pourquoi maintenant |
|---|---|---|---|
| 1 | Passer la version à `1.0.0` (`build.gradle.kts:12`) et aligner celle d'OpenAPI (`OpenApiConfig.kt:29`, au mieux lue depuis `BuildProperties`, sinon `"1.0.0"`) ; adapter le nom du jar dans `recette-v1.md:3`, `:10`, `:21` | Faible (15 min, puis `./gradlew build`) | Le tag `v1.0.0` sur un jar et un `/actuator/info` qui annoncent `0.0.1-SNAPSHOT` (vérifié), c'est la première incohérence qu'un recruteur verra. Les tests ne vérifient que la présence de la version (`ObservabilityTest.kt:63`, `OpenApiDocumentationTest.kt:38`) et le `Dockerfile` prend `order-management-*.jar` : aucun risque de casse. |
| 2 | Retirer du dépôt `.kotlin/sessions/kotlin-compiler-13959854835487999045.salive`, commité par erreur dans `01dae66` (`git show --stat 01dae66`), et ajouter `.kotlin/` au `.gitignore` (absent de `.gitignore:1-23`) | Faible (2 min) | C'est un fichier temporaire du démon Kotlin, créé par un build en cours au moment du commit (le mien tournait à cette heure-là). Il a déjà disparu du disque, d'où le ` D` dans `git status`. Un artefact de build dans le commit de livraison fait négligé. |
| 3 | Nuancer la phrase « aucun agent ne peut commiter… » (`README.md:276`, `decisions.md:132`) : les commandes Git d'écriture et la lecture du PDF sont refusées par l'outil, mais le garde-fou est une liste de refus qu'une indirection contourne (vérifié : `G=git; $G commit`, `python3 -c "os.system('git commit …')"` et une lecture du PDF par motif glob passent avec le code 0) | Faible (5 min) | Une affirmation absolue et fausse, dans la section qu'un recruteur lira le plus attentivement. « Garde-fou contre les erreurs, pas contre la malveillance » est plus juste et plus crédible. |
| 4 | CI verte sur la branche, PR `develop` → `main`, tag `v1.0.0` avec quelques lignes de notes de version (contenu, limites connues, évolutions) | Faible | Clôt proprement la livraison ; les notes de version évitent au lecteur de reconstituer le périmètre à partir de 23 PR. |

À ne pas faire ce soir : tout changement de code au-delà de la version. Le reste ne justifie pas de prendre un risque
la veille de la livraison.

**Évolutions** (après v1.0.0, de l'impact le plus fort au plus faible) :

1. Sécurisation JWT avec un rôle administrateur, y compris pour `/actuator/prometheus` (v2.0.0, déjà prévue,
   `README.md:252`). Effort élevé ; c'est la seule vraie lacune pour une mise en production.
2. CD : publication de l'image à la fusion vers `main` (déjà citée, `README.md:253`). Effort moyen. On pourra en
   profiter pour construire l'image à partir du jar de la CI plutôt que de recompiler dans le `Dockerfile`.
3. Logs structurés (JSON) et identifiant de corrélation par requête. Effort faible à moyen ; c'est le seul manque
   d'observabilité notable.
4. `lock_timeout` sur les transactions qui verrouillent une commande, pour lever la limite assumée
   (`decisions.md:146`). Effort faible ; gain en résilience.
5. Une commande du domaine (non nullable) entre le contrôleur et `OrderService`, à la place du DTO web et des
   `checkNotNull` (`OrderService.kt:33-37`). Effort faible.
6. Migration V4 avec un index sur `order_line.product_id`, et 500 `INTERNAL_ERROR` documenté dans OpenAPI. Effort faible.
7. Tests : découper les classes d'API de plus de 400 lignes, remplacer l'attente de 500 ms par une détection de
   l'attente du verrou (`pg_locks`), rendre le script de recette neutre sur le stock. Effort moyen.
8. Garde-fou : documenter ses limites dans `guard.py`, ou passer à une liste d'autorisations pour les agents qui n'ont
   pas besoin de Git. Effort faible.

### 5. Regard d'un recruteur sur la démarche avec les agents IA

**L'outillage `.claude/`** est cohérent et sans gadget. On y trouve cinq agents avec des outils limités au rôle :
le `reviewer` ne peut pas écrire, le `po` n'a pas Bash (`.claude/agents/*.md:4`). `settings.json:3-10` refuse
l'écriture de l'historique et la lecture du PDF. Le hook `guard.py` refuse aussi en cas d'erreur interne
(`guard.py:163-165`), il est testé (12 tests) et ses tests tournent dans la CI (`ci.yml:30-31`). La skill
`/nouvelle-story` décrit le flux d'une fonctionnalité en 9 étapes, avec les points de validation du lead
(`SKILL.md:11-27`). C'est un usage mûr : le candidat a compris qu'une consigne dans un prompt ne garantit rien et
qu'il faut un contrôle par l'outil. La limite est celle de toute liste de refus : elle est contournable (vérifié en
section 4), et la documentation la présente comme absolue. Point positif : la revue finale a trouvé un vrai défaut
du garde-fou (il plantait sous Python 3.9 avec le code 1, donc laissait tout passer), et il a été corrigé
(`journal-agents.md:94-95`).

**Le journal** (`journal-agents.md`, 202 lignes) reste la meilleure pièce du dossier pour un recruteur. Ses trois
parties (interventions, propositions et décisions, remises en cause) répondent à la question « qui a décidé ? ».
L'agent principal revérifie le travail des sous-agents : build relancé, tests comptés (`:84-92`, `:95`, `:97`).

**La preuve du pilotage par le lead** est concrète et datée :
- L'IA proposait de ne traiter que les recommandations d'effort faible ; Dan impose de tout corriger, avec un commit
  par recommandation et une nouvelle évaluation (`journal-agents.md:165`). L'historique Git le confirme : un commit
  par recommandation, de `9d0041e` à `3d3432f`.
- L'IA proposait de ne pas créer d'historique des décisions ; Dan l'exige (`:166`).
- Les garde-fous techniques et la skill viennent d'une demande de Dan, qui a constaté que tout reposait sur des
  consignes (`:170`).
- Dan demande à quoi sert l'étape Docker de la CI avant de choisir entre trois options (`:174`).
- Seuls Dan et Dependabot apparaissent comme auteurs des commits (`git log`), sans aucune ligne `Co-Authored-By`.
  C'est cohérent avec la règle « seul Dan commite ». Revers de la règle : le commit `01dae66`, fait à la main, a
  embarqué un fichier temporaire. Le garde-fou protège contre les commits des agents, pas contre un `git add` trop
  large du lead.

**Ce qu'un recruteur se demandera** : où commence le code de Dan ? Le dossier prouve le pilotage, l'arbitrage et la
vérification, pas l'écriture du code. Le candidat l'assume clairement (`README.md:256-259`). À l'entretien, il faudra
qu'il sache expliquer de lui-même la règle de verrouillage, le `SKIP LOCKED` et les arrondis. Le volume de processus
(stories, recettes, revues, deux évaluations) peut aussi être perçu comme lourd pour un test de ce périmètre. Il
montre néanmoins une méthode qu'on voudrait voir appliquée dans une équipe.

### En une phrase (deuxième évaluation)

Un projet devenu solide de bout en bout, avec un contrat d'API exact, un livrable conteneurisé et observable et une
concurrence prouvée, livré par un candidat qui pilote les agents IA avec méthode et esprit critique. Il lui reste à
soigner les finitions de la livraison (version, fichiers commités) et à mesurer ses propres affirmations sur les
garde-fous.

## Rapport au lead

- Note globale : **9,1 / 10** (8,0 → 9,1). Conformité 10 (+1), API 9 (+2), industrialisation 8 (+2), concurrence 9 (=), tous les autres critères 9 (+1).
- Build revérifié : 460 tests, 0 échec, 96,9 % des lignes et 84,1 % des branches, ktlint passé ; `guard_test.py` : 12 OK.
- Recommandations : 9 traitées sur 9 (la 7 est close par le commit `01dae66` de la recette).
- Revérifié sur l'application (port 8081, aucune commande créée) : identifiants stricts partout, OpenAPI en 201 avec les erreurs, métriques Prometheus. Règles cachées : test dédié et recette, toujours absentes.
- Avant ce soir (1) : version `1.0.0` (`build.gradle.kts:12`, `OpenApiConfig.kt:29`, noms de jar dans `recette-v1.md`). Aujourd'hui `/actuator/info` annonce `0.0.1-SNAPSHOT`.
- Avant ce soir (2) : `01dae66` contient `.kotlin/sessions/…salive` (fichier temporaire du compilateur) ; le retirer et ajouter `.kotlin/` au `.gitignore`.
- Avant ce soir (3) : nuancer « aucun agent ne peut… » (`README.md:276`, `decisions.md:132`), puis CI verte, PR vers `main` et tag `v1.0.0` avec des notes de version.
- Évolutions : JWT (v2.0.0), CD et publication de l'image, logs corrélés, `lock_timeout`, index V4, commande de domaine à la place du DTO web.
- Non vérifié : le script de recette et Postman (non rejoués), la construction de l'image Docker, le garde-fou sous Python 3.9.
- Seul `docs/evaluation-expert.md` a été modifié (section ajoutée, première évaluation intacte) ; application arrêtée.
