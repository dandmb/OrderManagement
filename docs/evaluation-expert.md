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
