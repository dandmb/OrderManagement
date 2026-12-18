# dev : Création de commande CTT-9 en TDD (2026-12-15)


---

**Agent principal** · 2026-12-15 14:48 UTC

Story CTT-9 — création de commande (POST /orders). Branche active : feature/CTT-9-creation-commande (ne change pas de branche, ne commite pas). Répertoire : <projet>.
Story validée : docs/stories/CTT-9-creation-commande.md (critères CA1 à CA23, réponses du lead en section 7). Lis aussi CLAUDE.md et docs/decisions.md (A1, A5, A6, A8, A11, A13, C1 à C11, codes d'erreur, architecture).
JDK 21 : /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home (défaut = 17). Docker démarré.

## Périmètre
POST /orders uniquement. Hors périmètre : GET /orders/{id} (CTT-15), liste client (CTT-16), confirmation (CTT-10), job d'expiration (CTT-17), annulation (CTT-11). Ne prépare rien pour ces stories (YAGNI), sauf ce que le modèle de données impose déjà (statut, cancellation_reason nullable, @Version, reservation_expires_at : décisions A6, A13).

## Architecture (Spring Modulith, option A, voir CLAUDE.md)
- `customer` : entité + repository internes ; API publique à la racine : `CustomerService` (ex. `findCustomer(id)` renvoyant un DTO ou null/exception métier) et **`CustomerStatus` déplacé ici** depuis order.pricing (le calcul l'importe ; vérifie que la contrainte CHECK V1 reste alignée).
- `catalog` : entité Product + repository internes ; API publique à la racine : `StockService` (lecture des produits en `ProductSnapshot` : id, nom, prix, poids ; réservation atomique `UPDATE ... SET stock_quantity = stock_quantity - :q WHERE id = :id AND stock_quantity >= :q`, lignes traitées par productId croissant, échec → exception métier avec productId / demandé / disponible). Pas de `release` maintenant (CTT-11/17).
- `order` : entité Order + OrderLine (sous-paquet entity), repository, service transactionnel, contrôleur, DTO ; réutilise order.pricing tel quel (OrderPricing.price).
- `shared` : gestionnaire d'erreurs `@RestControllerAdvice` → `ProblemDetail` + `code` (+ `errors[{field,message}]` pour VALIDATION_ERROR, propriétés métier selon C11), y compris JSON mal formé / type erroné → 400 ; aucune trace technique.
- Aucun module n'utilise l'entité ou le repository d'un autre ; `ModularityTest` doit rester vert.

## Base de données
Nouvelle migration Flyway V3 : tables `orders` et `order_line` (montants NUMERIC(10,2), poids NUMERIC(10,3), statut CHECK, shipping_zone CHECK, customer_status copié, cancellation_reason nullable, version, created_at / reservation_expires_at en TIMESTAMPTZ) ; index : `orders(customer_id, created_at DESC)`, index partiel `orders(reservation_expires_at) WHERE status = 'PENDING'`, `order_line(order_id)`, clés étrangères. Ne modifie pas V1/V2.

## Points d'attention
- Horloge : `Clock` injecté ; instants tronqués à la microseconde ; reservationExpiresAt = createdAt + 15 min (constante nommée).
- Ordre de validation C11 : 400 (Bean Validation + doublons + zone) → 422 (client, puis produits) → 409 (stock), le tout dans une seule transaction ; un échec n'en laisse aucune trace.
- Concurrence (C8, CA10 à CA12) : tests réellement concurrents (barrière, plusieurs threads), contre PostgreSQL Testcontainers.
- C9 : les tests créent leurs propres clients et produits.
- Montants JSON en nombres à 2 décimales (vérifie le texte brut, CA21) ; lignes par productId croissant.

## Tests (TDD obligatoire, trace rouge → vert par comportement)
Tests unitaires purs là où c'est possible (transitions/construction de Order, ordre de réservation) ; tests d'intégration MockMvc + Testcontainers pour l'API, le stock, la concurrence, les erreurs. Les critères du PO servent de référence, mais la recette formelle sera faite par le testeur : ne recopie pas les 23 CA un à un, couvre les comportements.

## Fin
`./gradlew clean build` vert (tests existants compris). Termine par « ## Rapport au lead » : fichiers créés, traces TDD, choix non couverts par la story, nombre de tests, résultat du build.


**Agent** · 2026-12-15 14:48 UTC

Je commence par lire la story, les décisions et l'état du code.


**Agent** · 2026-12-15 14:48 UTC

> *Outil `Bash`* : Read story and list project files


**Agent** · 2026-12-15 14:48 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-15 14:48 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-9-creation-commande.md


**Agent** · 2026-12-15 14:48 UTC

> *Outil `Bash`* : List tracked files and diff stats


**Agent** · 2026-12-15 14:48 UTC

> *Outil `Bash`* : Show main source files


**Agent** · 2026-12-15 14:48 UTC

> *Outil `Bash`* : Show test files and support classes


**Agent** · 2026-12-15 14:50 UTC

Je vérifie d'abord que la base existante compile et passe, puis j'inspecte quelques API (Jackson 3, Spring 7) dans le cache Gradle.


**Agent** · 2026-12-15 14:50 UTC

> *Outil `Bash`* : Run baseline build and show doc diffs


**Agent** · 2026-12-15 14:51 UTC

Base verte. J'inspecte l'API Jackson 3 (chemin des erreurs de désérialisation).


**Agent** · 2026-12-15 14:51 UTC

> *Outil `Bash`* : Inspect Jackson 3 exception API


**Agent** · 2026-12-15 14:54 UTC

Étape 1 (refactorisation, sans nouveau comportement) : déplacement de `CustomerStatus` vers la racine du module `customer`.


**Agent** · 2026-12-15 14:54 UTC

> *Outil `Bash`* : Move CustomerStatus to customer module and fix imports


**Agent** · 2026-12-15 14:54 UTC

Ces fichiers utilisaient `CustomerStatus` sans import (même paquet). J'ajoute l'import là où il manque.


**Agent** · 2026-12-15 14:54 UTC

> *Outil `Bash`* : Add CustomerStatus import to affected files


**Agent** · 2026-12-15 14:54 UTC

I nettoie les lignes vides parasites entre imports.


**Agent** · 2026-12-15 14:54 UTC

> *Outil `Bash`* : Tidy imports and run pricing and modularity tests


**Agent** · 2026-12-15 14:55 UTC

Refactorisation verte. Comportement 1 : construction d'une commande dans le domaine (`Order.create`), tests unitaires purs d'abord.


**Agent** · 2026-12-15 14:55 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/entity/OrderTest.kt


**Agent** · 2026-12-15 14:55 UTC

> *Outil `Bash`* : Run OrderTest to see it fail


**Agent** · 2026-12-15 14:55 UTC

Rouge (compilation). Pour obtenir un rouge comportemental, j'écris d'abord un squelette naïf (pas de tri, pas de troncature, pas d'invariants).


**Agent** · 2026-12-15 14:55 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/OrderStatus.kt


**Agent** · 2026-12-15 14:56 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/OrderLine.kt


**Agent** · 2026-12-15 14:56 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-15 14:56 UTC

> *Outil `Bash`* : Run OrderTest against naive skeleton


**Agent** · 2026-12-15 14:56 UTC

Rouge comportemental obtenu (6 sur 8). Implémentation minimale : tri, troncature, échéance, invariants.


**Agent** · 2026-12-15 14:56 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-15 14:56 UTC

> *Outil `Bash`* : Add import and rerun OrderTest


**Agent** · 2026-12-15 14:56 UTC

Vert. Avant les tests d'intégration, il me faut pouvoir fixer la `MutableClock` à un instant donné (CA3 : 23:50:37). Test d'abord.


**Agent** · 2026-12-15 14:56 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/MutableClockTest.kt


**Agent** · 2026-12-15 14:56 UTC

> *Outil `Bash`* : Run MutableClockTest expecting failure


**Agent** · 2026-12-15 14:56 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/MutableClock.kt


**Agent** · 2026-12-15 14:56 UTC

> *Outil `Bash`* : Run MutableClockTest after implementation


**Agent** · 2026-12-15 14:57 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/MutableClockConfiguration.kt


**Agent** · 2026-12-15 14:57 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/TestData.kt


**Agent** · 2026-12-15 14:58 UTC

Comportement 2 : création nominale de bout en bout (201, corps C10, `Location`, persistance, décrément du stock). Test d'intégration d'abord.


**Agent** · 2026-12-15 14:58 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderApiTest.kt


**Agent** · 2026-12-15 14:58 UTC

> *Outil `Bash`* : Run CreateOrderApiTest expecting failure


**Agent** · 2026-12-15 14:59 UTC

Rouge : le schéma `orders` n'existe pas. Migration V3.


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/resources/db/migration/V3__create_orders_and_order_lines.sql


**Agent** · 2026-12-15 14:59 UTC

Module `customer` : entité et repository internes, API publique à la racine.


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Bash`* : Create module sub-package directories


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/customer/entity/Customer.kt


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/customer/repository/CustomerRepository.kt


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/customer/CustomerSnapshot.kt


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/customer/CustomerService.kt


**Agent** · 2026-12-15 14:59 UTC

Module `catalog` : entité `Product` et repository internes, `ProductSnapshot` et `StockService` publics (réservation minimale pour l'instant, le cas d'échec viendra avec son test).


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/entity/Product.kt


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/repository/ProductRepository.kt


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/ProductSnapshot.kt


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/StockService.kt


**Agent** · 2026-12-15 14:59 UTC

Module `order` : repository, DTO, service transactionnel, contrôleur.


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/repository/OrderRepository.kt


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/NewOrder.kt


**Agent** · 2026-12-15 14:59 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/CreateOrderRequest.kt


**Agent** · 2026-12-15 15:00 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/OrderResponse.kt


**Agent** · 2026-12-15 15:00 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 15:00 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/OrderController.kt


**Agent** · 2026-12-15 15:00 UTC

> *Outil `Bash`* : Run nominal API test and modularity test


**Agent** · 2026-12-15 15:00 UTC

Presque tout vert ; l'échec restant vient du test (le pilote JDBC renvoie un `java.sql.Timestamp`, pas un `OffsetDateTime`). Je corrige le test.


**Agent** · 2026-12-15 15:00 UTC

> *Outil `Bash`* : Fix timestamp cast and rerun tests


**Agent** · 2026-12-15 15:01 UTC

Création nominale verte. Comportement 3 : stock insuffisant → 409 `INSUFFICIENT_STOCK` en `ProblemDetail`, et annulation complète de la transaction. Tests d'abord.


**Agent** · 2026-12-15 15:01 UTC

> *Outil `Bash`* : Show end of API test file


**Agent** · 2026-12-15 15:01 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderApiTest.kt


**Agent** · 2026-12-15 15:01 UTC

> *Outil `Bash`* : Run API tests expecting stock failures


**Agent** · 2026-12-15 15:01 UTC

> *Outil `Bash`* : Extract failure messages from test report


**Agent** · 2026-12-15 15:01 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/BusinessException.kt


**Agent** · 2026-12-15 15:02 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/InsufficientStockException.kt


**Agent** · 2026-12-15 15:02 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/repository/ProductRepository.kt


**Agent** · 2026-12-15 15:02 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/catalog/StockService.kt


**Agent** · 2026-12-15 15:02 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-15 15:02 UTC

> *Outil `Bash`* : Run API and modularity tests after stock implementation


**Agent** · 2026-12-15 15:02 UTC

Vert. Comportement 4 : références inconnues → 422 (`UNKNOWN_CUSTOMER`, `UNKNOWN_PRODUCT`), prioritaires sur le 409.


**Agent** · 2026-12-15 15:02 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderApiTest.kt


**Agent** · 2026-12-15 15:02 UTC

> *Outil `Bash`* : Run API tests expecting 422 failures


**Agent** · 2026-12-15 15:03 UTC

Rouge (exceptions techniques non gérées). Exceptions métier du module `order` et branchement dans le service.


**Agent** · 2026-12-15 15:03 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/exception/UnknownCustomerException.kt


**Agent** · 2026-12-15 15:03 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/exception/UnknownProductException.kt


**Agent** · 2026-12-15 15:03 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt


**Agent** · 2026-12-15 15:03 UTC

> *Outil `Bash`* : Add imports and rerun API tests


**Agent** · 2026-12-15 15:04 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderApiTest.kt


**Agent** · 2026-12-15 15:04 UTC

> *Outil `Bash`* : Add imports and run validation tests expecting failures


**Agent** · 2026-12-15 15:05 UTC

Rouge attendu (400 génériques sans `code`, doublon → 500 via l'invariant du domaine, `1.5` accepté comme `1`). Je vérifie où vit `ACCEPT_FLOAT_AS_INT` dans Jackson 3.


**Agent** · 2026-12-15 15:05 UTC

> *Outil `Bash`* : Check Jackson 3 DeserializationFeature constants


**Agent** · 2026-12-15 15:06 UTC

Je crée la contrainte de doublons, des messages anglais explicites (indépendants de la locale), le traitement des erreurs de lecture et la désactivation de `ACCEPT_FLOAT_AS_INT`.


**Agent** · 2026-12-15 15:06 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/UniqueProductIds.kt


**Agent** · 2026-12-15 15:06 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/CreateOrderRequest.kt


**Agent** · 2026-12-15 15:06 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt


**Agent** · 2026-12-15 15:06 UTC

> *Outil `Edit`* : <projet>/src/main/resources/application.yaml


**Agent** · 2026-12-15 15:06 UTC

> *Outil `Bash`* : Run API tests after validation implementation


**Agent** · 2026-12-15 15:07 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderConcurrencyTest.kt


**Agent** · 2026-12-15 15:07 UTC

> *Outil `Bash`* : Run concurrency tests


**Agent** · 2026-12-15 15:07 UTC

> *Outil `Bash`* : Fix test names and rerun concurrency tests


**Agent** · 2026-12-15 15:08 UTC

> *Outil `Bash`* : Mutation check: reserve in request order, then restore


**Agent** · 2026-12-15 15:08 UTC

> *Outil `Bash`* : Print sample responses with a throwaway test, then delete it


**Agent** · 2026-12-15 15:09 UTC

> *Outil `Read`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-15 15:09 UTC

> *Outil `Bash`* : Run clean build and count tests


**Agent** · 2026-12-15 15:10 UTC

POST /orders est implémenté et `./gradlew clean build` passe : 390 tests, 0 échec (dont 59 nouveaux). `ModularityTest` est vert. Aucun commit, branche inchangée. Le `git mv` de `CustomerStatus` a toutefois indexé le renommage.

Choix à valider par Dan :
1. **Exception de base dans `shared`** : `BusinessException` (statut, code, propriétés) est à la racine de `shared`. Ainsi `catalog` et `order` déclarent leurs erreurs sans voir le gestionnaire d'erreurs. C'est une petite abstraction non demandée par la story.
2. **Désérialisation** : j'ai ajouté `accept-float-as-int: false` (`"quantity": 1.5` renvoie 400 au lieu d'être tronqué à 1).
3. **Erreurs de lecture JSON** : un JSON mal formé renvoie `errors: []`. Une erreur de type (Jackson) arrête la lecture, donc seule cette erreur est rapportée, sans les autres erreurs du même corps.
4. **Produits inconnus** : si plusieurs sont inconnus, seul le premier par `productId` croissant est rapporté, comme pour le stock (Q5).
5. **Ce qui n'est pas mappé** : `cancellation_reason` existe en base (CHECK) mais pas dans l'entité. `reservation_expires_at` peut être nul en base (pour la confirmation, A5) mais pas en Kotlin.
6. **Montants et contraintes en base** : `NUMERIC(10,2)` sans borne maximale (Q7) donnerait une erreur SQL au-delà de 99 999 999,99 €. Je n'ai pas ajouté de contrainte d'unicité `(order_id, product_id)` : le doublon n'est contrôlé qu'en validation et dans le domaine.
7. **Nettoyage des tests** : les tests suppriment leurs clients et produits après chaque test. Sinon, les tests existants du jeu de départ, qui partagent le conteneur PostgreSQL, casseraient.

## Rapport au lead
- **Créés** : module `customer` (`CustomerService`, `CustomerSnapshot` à la racine, entité et repository internes) ; module `catalog` (`StockService`, `ProductSnapshot`, `InsufficientStockException`, entité, repository avec décrément conditionnel) ; module `order` (`Order`, `OrderLine`, `OrderStatus`, repository, `OrderService`, `OrderController`, DTO, contrainte `@UniqueProductIds`, exceptions 422) ; `shared/BusinessException.kt` et `shared/exception/ApiExceptionHandler.kt` ; migration `V3__create_orders_and_order_lines.sql`.
- **Modifiés** : `CustomerStatus` déplacé dans `customer` (CHECK de V1 aligné), ses imports dans `pricing` et dans les tests, `application.yaml`. Côté tests : `MutableClock.setTo`, plus `MutableClockConfiguration` et `TestData` créés.
- **Tests** : `OrderTest` (8, unitaires purs), `CreateOrderApiTest` (36, MockMvc et Testcontainers), `CreateOrderConcurrencyTest` (3 scénarios répétés 5 fois, latch de départ commun), `MutableClockTest` (+1).
- **TDD domaine** : squelette naïf, « 8 tests completed, 6 failed » (tri, échéance de 15 min, troncature µs, invariants), puis vert.
- **TDD nominal** : « SchemaManagementException » (pas de table), puis V3 et toute la chaîne, vert.
- **TDD stock** : « [HTTP status code] expected: 409 but was: 201 », puis vert.
- **TDD 422** : « NoSuchElementException: Key 1000012 is missing in the map », puis vert.
- **TDD 400** : « 36 tests completed, 23 failed » (« Invalid request content. » sans `code`, `1.5` accepté en 201), puis vert.
- **Concurrence** : vert d'emblée, car l'implémentation précédait ces tests. Une mutation temporaire (réserver dans l'ordre de la requête) les fait échouer : « CannotAcquireLockException … deadlock detected » sur 4 répétitions sur 5. Code restauré.
- **Build** : `./gradlew clean build` réussit, 390 tests, 0 échec. Choix à valider : points 1 à 7 ci-dessus.


**Agent** · 2026-12-15 16:13 UTC

> *Outil `Bash`* : Read decision C12 and prod config


**Agent** · 2026-12-15 16:13 UTC

Points 1 et 9 : tests d'abord (nouveaux cas dans la table paramétrée).


**Agent** · 2026-12-15 16:13 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CreateOrderApiTest.kt


**Agent** · 2026-12-15 16:13 UTC

> *Outil `Bash`* : Run API tests expecting null line and string coercion failures


**Agent** · 2026-12-15 16:14 UTC

Point 9 rouge (« expected: 400 but was: 201 »). En revanche, le cas `"lines": [null]` passe déjà : je vérifie la réponse réelle avant de conclure.


**Agent** · 2026-12-15 16:14 UTC

> *Outil `Bash`* : Inspect response for null line with throwaway test


**Agent** · 2026-12-15 16:14 UTC

> *Outil `Bash`* : Check peek test report output


**Agent** · 2026-12-15 16:14 UTC

> *Outil `Bash`* : Rerun throwaway peek test and show output


**Agent** · 2026-12-15 16:15 UTC

> *Outil `Bash`* : Rerun throwaway peek test with fixed accessor


**Agent** · 2026-12-15 16:15 UTC

> *Outil `Bash`* : Check scalar coercion feature in Jackson 3


**Agent** · 2026-12-15 16:15 UTC

> *Outil `Bash`* : Disable scalar coercion and rerun API tests


**Agent** · 2026-12-15 16:15 UTC

Point 9 vert. Point 2 : test d'abord (appel de `reserve` hors transaction).


**Agent** · 2026-12-15 16:15 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/catalog/StockServiceTest.kt


**Agent** · 2026-12-15 16:15 UTC

> *Outil `Bash`* : Run StockServiceTest expecting failure


**Agent** · 2026-12-15 16:16 UTC

> *Outil `Bash`* : Make reserve MANDATORY and rerun tests


**Agent** · 2026-12-15 16:16 UTC

Point 2 vert. Point 5 : tests d'abord (405, 415, type d'argument, 500 provoqué par un contrôleur de test imbriqué, journalisation vérifiée).


**Agent** · 2026-12-15 16:16 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandlerTest.kt


**Agent** · 2026-12-15 16:16 UTC

> *Outil `Bash`* : Run error handler tests expecting failures


**Agent** · 2026-12-15 16:17 UTC

Rouge (pas de `code`, 500 non géré). Implémentation dans le gestionnaire.


**Agent** · 2026-12-15 16:17 UTC

> *Outil `Bash`* : Implement code for all errors and 500 handler, rerun


**Agent** · 2026-12-15 16:17 UTC

Point 5 vert. Point 3 : la conversion requête → `NewOrder` passe dans le paquet `controller` ; le DTO n'importe plus `service`.


**Agent** · 2026-12-15 16:17 UTC

> *Outil `Bash`* : Move request mapping into controller package


**Agent** · 2026-12-15 16:17 UTC

Points 4, 6, 7 et 10 (migration, configuration de prod, commentaires).


**Agent** · 2026-12-15 16:17 UTC

> *Outil `Bash`* : Apply migration, prod config and comment changes


**Agent** · 2026-12-15 16:17 UTC

Point 8 : découpage du test mixte de `CreateOrderApiTest`.


**Agent** · 2026-12-15 16:17 UTC

> *Outil `Bash`* : Show mixed test to split


**Agent** · 2026-12-15 16:18 UTC

> *Outil `Bash`* : Split mixed test and run full clean build


**Agent** · 2026-12-15 16:18 UTC

Les 10 points de C12 sont appliqués, sauf le point 1 : le défaut n'a pas pu être reproduit (« lines: [null] » renvoie déjà 400). `./gradlew clean build` passe : 400 tests, 0 échec (390 avant, +10). Pas de commit, même branche, rien d'autre de modifié.

## Rapport au lead
1. **`"lines": [null]`** : le test a confirmé l'absence de bug, il passe d'emblée. On obtient déjà 400 `VALIDATION_ERROR`, champ `lines[0]`, car jackson-module-kotlin refuse `null` dans `List<CreateOrderLineRequest>`. Je garde le test comme garde-fou, sans `@NotNull` sur l'élément : Bean Validation ne le verrait jamais (annotation morte). Le message reste générique (« has an invalid value ») ; à revoir si tu le souhaites.
2. **`reserve` en `MANDATORY`** : nouveau `StockServiceTest`. Rouge : « Expecting code to raise a throwable ». Vert : `IllegalTransactionStateException`, stock inchangé.
3. **Cycle cassé** : `controller/CreateOrderRequestMapper.kt` fait la conversion vers `NewOrder`. `dto` n'importe plus `service` ; `service` n'importe que la sortie `OrderResponse`.
4. **V3** : `UNIQUE (order_id, product_id)` remplace l'index `order_line(order_id)`.
5. **Codes d'erreur** : nouveau `ApiExceptionHandlerTest` (405, 415, type d'argument, 500 provoqué avec journal vérifié). Rouge : « 4 tests completed, 4 failed » (pas de `code`, 500 non géré). Vert ensuite.
   - Choix à valider : un 400 du framework reçoit `VALIDATION_ERROR`, les autres statuts le nom HTTP (`METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE`, …). Un 500 renvoie `INTERNAL_ERROR` et est journalisé en `ERROR`.
6. **Prod** : `server.forward-headers-strategy: framework` ajouté.
7. **Test d'interblocage** : commentaire sur sa nature probabiliste et sur la preuve par mutation (4 sur 5).
8. **Découpage** : trois tests distincts (persistance, décrément du stock, identifiants distincts).
9. **Types stricts** : `spring.jackson.mapper.allow-coercion-of-scalars: false`. Rouge : « expected: 400 but was: 201 » pour `"quantity": "2"` et `"customerId": "5"`. Vert ensuite.
10. **`reservationExpiresAt`** : commentaire ajouté (colonne nullable, passage en `Instant?` en CTT-10, A5), type inchangé.

Fichiers ajoutés :
- `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/CreateOrderRequestMapper.kt`
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/catalog/StockServiceTest.kt`
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandlerTest.kt`
