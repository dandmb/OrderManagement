# reviewer : Audit simplicité création (2026-12-16)


---

**Agent principal** · 2026-12-16 03:15 UTC

Audit de SIMPLICITÉ (lecture seule, ne modifie rien) sur la branche develop à jour, périmètre : la création de commande (CTT-9) et les modules qu'elle utilise. Fichiers : `order/controller/OrderController.kt` (POST), `order/dto/*` liés à la création (CreateOrderRequest, CreateOrderRequestMapper, OrderResponse…), `order/entity/Order.kt` (partie création : `Order.create`, validations), `OrderLine.kt`, `OrderService.createOrder`, module `catalog` (StockService.reserve, ProductSnapshot, InsufficientStockException, ProductRepository), module `customer` (CustomerService, CustomerSnapshot), exceptions associées, et leurs tests (CreateOrderApiTest, tests de concurrence de création, StockServiceTest, CustomerService…).

Contexte : le lead Dan a fait simplifier les dernières fonctionnalités (confirmation CTT-10 après révision C15b, annulation CTT-11, verrous CTT-18/19). Modèle de simplicité de référence : `Order.confirm` / `Order.cancel` et `OrderService.confirmOrder` / `cancelOrder` (quelques lignes lisibles, gardes successives, exceptions métier centralisées). Objectif : trouver dans la création les incohérences (avec le reste du code et docs/decisions.md), le code en trop, les abstractions inutiles (mapper, snapshots, couches), les commentaires/KDoc obsolètes ou trop longs, les tests redondants ou sur-ingéniérés, et proposer comment la rendre aussi simple. Sources de règles : docs/decisions.md, docs/sujet-regles-visibles.md, CLAUDE.md (frontières Modulith à respecter ; ne lis pas le PDF). Toute simplification doit garder le comportement et le contrat ; signale toute proposition qui changerait un comportement.

Pour chaque constat : fichier:ligne, catégorie (incohérence / code en trop / complexité inutile / doc obsolète / test redondant), gravité (importante / mineure), proposition concrète (avant → après si court), gain (lignes retirées approx.), risque. Classe par gravité. Évite le style pur. Termine par ## Rapport au lead (10 lignes max) avec le total estimé de lignes retirables.


**Agent** · 2026-12-16 03:15 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:15 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

Les premiers fichiers ont été tronqués ; je les relis séparément.


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:17 UTC

# Audit de simplicité de la création de commande (CTT-9)

Lecture seule, rien n'a été modifié. Je n'ai pas lancé `./gradlew build`. Le modèle de référence est `Order.confirm` / `cancel` et `OrderService.confirmOrder` / `cancelOrder`. Les estimations de lignes retirées sont approximatives.

## Gravité importante

**1. Le mapper et `NewOrder` s'ajoutent à un DTO qui franchit déjà la couche service** (complexité inutile)
- Fichiers : `order/controller/CreateOrderRequestMapper.kt:1-16`, `order/service/NewOrder.kt:1-15`, `OrderController.kt:23`, `OrderService.kt:34-36`.
- Le mapper précise que « le service ne dépend jamais du DTO d'entrée ». Cette règle est déjà fausse : `OrderService` importe et renvoie `OrderResponse`, un DTO du même module, et `confirmOrder` / `cancelOrder` fonctionnent ainsi.
- La création garde donc deux data classes miroirs de `CreateOrderRequest`, un mapper à `checkNotNull` en cascade, et un `checkNotNull` de plus par champ. Le tout fait ~31 lignes pour renommer trois champs.
- Proposition : supprimer les deux fichiers. `createOrder(request: CreateOrderRequest)` appelle `checkNotNull` une seule fois au début. Variante : le contrôleur déstructure `request.customerId!!`, mais `!!` est interdit par la grille.
- Gain : ~28 lignes et 2 fichiers. Aucun changement de contrat.
- Risque : faible. Les champs nullables sont voulus pour le message de validation (C11). Ne pas les rendre non nuls : une erreur Jackson changerait le 400 `VALIDATION_ERROR`, ce qui serait un changement de comportement.

**2. L'ordre de verrouillage des stocks est réparti sur trois endroits, et `release` ne fonctionne pas comme `reserve`** (incohérence)
- Fichiers : `Order.kt:167-168`, `OrderService.kt:51`, `StockService.kt:24-39`.
- `release(quantities: Map)` trie par id lui-même (C6). `reserve(productId, quantity)` s'appuie sur le tri fait dans `Order.create`, que `OrderService` suit en itérant `order.lines`. L'anti-interblocage dépend donc d'un tri implicite côté appelant, sans test unitaire dédié sur `reserve`.
- Proposition : `stockService.reserve(quantities: Map<Long, Int>)`, symétrique de `release`, avec le tri et la boucle dans `StockService`. Avant : `order.lines.forEach { stockService.reserve(it.productId, it.quantity) }`. Après : `stockService.reserve(order.lines.associate { it.productId to it.quantity })`. Cette ligne est la même que celle d'`cancelOrder`, qui pourrait l'extraire dans un helper privé.
- Le tri de `Order.create` peut rester : il sert au contrat C10 (lignes triées dans la réponse).
- Gain : ~3 lignes net, mais l'invariant C6 se retrouve au seul endroit de `StockService`.
- Risque : modifie la signature publique de `StockService` et `StockServiceTest`. Le comportement reste identique.

**3. Les tests de création sont dupliqués entre quatre fichiers** (test redondant)
- `Ctt9CreateOrderAcceptanceTest.kt` (599 lignes) reprend presque un pour un `CreateOrderApiTest.kt` (428 lignes) :
  - CA1, CA2 (Location et persistance) et CA3 (15 min) reprennent les lignes 68-170 de l'API test ;
  - CA4 à CA9 reprennent les lignes 171-285 ;
  - CA13 à CA19 reprennent les lignes 285-400.
- CA10 à CA12 (`Ctt9…:342-421`, ~80 lignes) répètent `CreateOrderConcurrencyTest.kt:79-135`. Les trois cas y sont les mêmes (dernière unité, stock jamais négatif, ordre inversé).
- La précision à 15 min et à la microseconde est testée trois fois : `OrderTest.kt:48-58`, `CreateOrderApiTest.kt:133`, CA3.
- Le tri des lignes est testé deux fois : `OrderTest.kt:60-72` et `CreateOrderApiTest.kt:102-130`.
- Proposition : garder les tests Dev (`CreateOrderApiTest`, `CreateOrderConcurrencyTest`, `OrderTest`) comme référence. Réduire l'acceptation à ce qu'apporte la recette, c'est-à-dire un cas nominal, la priorité 400 → 422 → 409 et l'absence de trace. Supprimer CA2 à CA12 et CA13 à CA19 de l'acceptation.
- Gain : ~350 lignes de test.
- Risque : l'acceptation est un livrable du Testeur, donc arbitrage de Dan. La couverture serait conservée par les tests Dev.

**4. Le validateur `UniqueProductIds` est plus complexe que nécessaire** (complexité inutile)
- Fichier : `order/dto/UniqueProductIds.kt:19-31`.
- Il construit un message personnalisé listant les doublons, avec `disableDefaultConstraintViolation`, un commentaire sur l'injection et une conversion groupée. A11 demande seulement « doublon → 400 ». Le message par défaut de l'annotation (ligne 14) suffit.
- Le doublon est vérifié trois fois : ce validateur, `Order.create` (lignes 164-165 et le test `OrderTest.kt:331`), et `uq_order_line_order_id_product_id` en base.
- Proposition : validateur de 4 lignes, `lines.orEmpty().mapNotNull { it.productId }.let { it.size == it.toSet().size }`, avec le message par défaut. Retirer la garde `duplicates` de `Order.create` et son test, ou la garder seule côté domaine en `require` à une ligne.
- Gain : ~12 lignes, plus ~8 de test.
- Risque : le `detail` du 400 ne nommerait plus les ids en double. `CreateOrderApiTest.kt:360` (« the detail names it ») et CA15 devraient être ajustés. C'est un changement de contrat mineur, à valider par Dan.

## Gravité mineure

**5. `CustomerSnapshot` n'apporte rien** (complexité inutile)
- Fichiers : `customer/CustomerSnapshot.kt`, `CustomerService.kt:14-15`, `OrderService.kt:35-43,71`.
- Son `id` est égal à l'argument passé (`newOrder.customerId`). `listCustomerOrders` n'utilise que `== null`.
- Proposition : `fun findStatus(id: Long): CustomerStatus? = customerRepository.findByIdOrNull(id)?.status`. `OrderService` utilise `customerId` directement.
- Gain : ~7 lignes et 1 fichier.
- Risque : faible, `CustomerStatus` est déjà dans l'API publique du module.

**6. `ProductSnapshot.name` n'est jamais lu** (code en trop)
- Fichiers : `catalog/ProductSnapshot.kt:6-11`, `StockService.kt:14-15`.
- Le champ `name` n'est lu nulle part dans `main`, et A8 ne copie que prix et poids.
- Proposition : retirer `name` et le troisième argument du constructeur.
- Gain : 2 lignes.
- Risque : nul.

**7. `OrderService.createOrder` mélange vérification, construction d'entités et conversion** (complexité inutile)
- Fichier : `OrderService.kt:34-54`.
- Il construit `OrderLine` à partir de `products.getValue`, ce qui oblige à connaître le détail de la copie prix/poids (« demande, ne dis pas »). La vérification « produit inconnu » passe par `sorted().firstOrNull { it !in products }`.
- Proposition : `val unknown = productIds.minus(products.keys)`, puis `unknown.minOrNull()?.let { throw UnknownProductException(it) }`.
- Gain : ~2 lignes, et la lecture se rapproche de `confirmOrder`.
- Risque : nul pour la priorité (le plus petit id inconnu est toujours renvoyé).

**8. `OrderLine` a un cycle de construction peu direct** (complexité inutile)
- Fichier : `OrderLine.kt:35-47`, `Order.kt:181-182`.
- `order` est un `var` à `protected set`, rempli par `attachTo` (`internal`), puis `Order.create` appelle `sortedLines.forEach { it.attachTo(order) }` et `order.orderLines.addAll(...)`. `toPricingLine()` est `internal` alors que `Order` l'utilise comme API.
- Proposition : garder ce mécanisme, la contrainte JPA l'impose. Mais le compléter d'un commentaire « pourquoi » sur `attachTo` plutôt que de l'enrichir, et retirer `internal` de ce qui n'est plus utilisé hors du paquet.
- Gain : ~0 à 3 lignes. Constat d'information, pas d'action prioritaire.

**9. `flushAutomatically = true` sur `decrementStock` est sans effet visible** (code en trop)
- Fichier : `ProductRepository.kt:16`.
- À ce stade de `createOrder`, rien n'est encore à vider : l'ordre est sauvé après `reserve`, et `findProducts` n'a rien modifié. La différence avec `incrementStock`, qui précise « pas de flush nécessaire », n'est expliquée nulle part.
- Proposition : retirer l'attribut, ou le justifier en une ligne.
- Gain : 1 ligne.
- Risque : à vérifier par `CreateOrderConcurrencyTest` avant de retirer.

**10. Les KDoc ont des références aux décisions trop nombreuses** (doc obsolète / trop longue)
- Fichier : `Order.kt:58,94,97-116,129-133,143`.
- Les KDoc de `confirm`, `cancel` et `expire` mélangent résumé et justifications numérotées (K2, Q10, C15b, L3, L4, L5, C16b, C17-J4). `Order.create` n'a aucune KDoc alors que c'est le point d'entrée de CTT-9.
- Proposition : une phrase par méthode, les numéros restant dans `decisions.md`. Ajouter à `create` : « PENDING order, lines sorted by product id (C6), amounts computed and stored (C3) ».
- Gain : ~8 lignes.
- Risque : nul.

**11. Les constantes `RESERVATION_DURATION` et `CANCELLATION_WINDOW` sont publiques sans usage hors de `Order`** (code en trop)
- Fichier : `Order.kt:150-154`.
- Je n'ai relevé que des usages dans `Order` côté `main`. Si les tests ne les lisent pas non plus, elles peuvent devenir `private`.
- Gain : 0 ligne, périmètre réduit.

## Test redondant mineur

- `OrderTest.kt:34-41` (« copies the customer and the zone ») recoupe le test API de création, et `OrderTest.kt:100` (« no cancellation reason ») recoupe la persistance déjà vérifiée à la ligne 156 de l'API test.
- `StockServiceTest.kt:34-43` et `56-63` testent deux fois le même `MANDATORY`. Une seule exécution paramétrée (reserve / release) suffit.
- Gain : ~25 lignes.

## Points conformes

- Le contrôleur est mince, avec `Location` absolue.
- `OrderResponse.from` et le reste du contrat C10 sont cohérents.
- Les frontières Modulith sont respectées : `order` n'utilise que `StockService` et `CustomerService`.
- Le temps passe par `Clock` et les erreurs sont centralisées dans `BusinessException`.

## Rapport au lead

- Constats : 4 importants (mapper plus `NewOrder`, tri du verrouillage éclaté, tests quadruplés, validateur trop riche) et 7 mineurs.
- Les 3 plus rentables :
  1. Supprimer `NewOrder` et le mapper : le service reçoit directement `CreateOrderRequest` comme il renvoie `OrderResponse` (~28 lignes, 2 fichiers, sans changement de contrat).
  2. Réduire les tests redondants entre acceptation, API et concurrence (~350 lignes). Cela relève de ton arbitrage, car l'acceptation est un livrable du Testeur.
  3. Faire de `reserve` un jumeau de `release` (`Map`, tri interne) pour que l'invariant C6 soit à un seul endroit.
- Retirer `CustomerSnapshot` et `ProductSnapshot.name` donne ~9 lignes sans risque.
- Un seul constat change un comportement : alléger le validateur de doublons, qui ne nommerait plus les ids dans le `detail` du 400. Il demande ta validation et l'ajustement de CA15.
- Total estimé de lignes retirables : ~450 (environ 90 en code `main` et ~360 en tests).
