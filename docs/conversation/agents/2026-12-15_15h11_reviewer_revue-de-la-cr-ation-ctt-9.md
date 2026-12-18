# reviewer : Revue de la création CTT-9 (2026-12-15)


---

**Agent principal** · 2026-12-15 15:11 UTC

Revue de CTT-9 (création de commande, POST /orders), branche feature/CTT-9-creation-commande, répertoire <projet>.
Changements : `git status --short` et `git diff` (fichiers modifiés) ; les nouveaux fichiers sont non suivis, lis-les directement (modules customer, catalog, order hors pricing, shared/BusinessException.kt, shared/exception/, V3__create_orders_and_order_lines.sql, tests order/*, support/TestData.kt, support/MutableClockConfiguration.kt). Ne relis pas order/pricing (déjà revu en CTT-8) sauf l'import de CustomerStatus. Ignore les modifications de CLAUDE.md, docs/decisions.md et docs/journal-agents.md (faites par le lead).
Références : docs/stories/CTT-9-creation-commande.md (CA1–CA23, réponses du lead section 7), docs/decisions.md (A1, A5, A6, A8, A11, A13, C1–C11, codes d'erreur, architecture), CLAUDE.md.
Le lead a vérifié : build vert, 390 tests. Ne relance le build que si nécessaire.

Applique ta grille, en priorité :
- exactitude et atomicité : réservation du stock (décrément conditionnel, ordre par productId, rollback complet si une ligne échoue, transaction unique), priorité 400 → 422 → 409, statut client et montants figés, échéance = createdAt + 15 min ;
- concurrence : vrais risques restants (verrous, isolation, conflits), pertinence des tests concurrents ;
- architecture Modulith : frontières des modules (aucune entité/repository d'un autre module), sens des dépendances, place de BusinessException ;
- JPA / base : mapping, LAZY, cascade, index et contraintes de V3 cohérents avec les requêtes actuelles et prévues (liste client CTT-16, expiration CTT-17), types et CHECK ;
- API / erreurs : ProblemDetail, code, errors[], propriétés métier, aucune fuite technique, Location ;
- tests : comportements couverts, lisibilité, isolation des données (C9), robustesse des tests concurrents, temps d'exécution ;
- KISS / YAGNI : ce qui est en trop ou prématuré.

Le dev soumet 7 points ; donne une recommandation courte pour chacun :
1. BusinessException (statut, code, propriétés) à la racine de shared ;
2. accept-float-as-int: false ;
3. JSON mal formé → errors: [] et erreur de type Jackson rapportée seule ;
4. plusieurs produits inconnus → seul le premier (productId croissant) rapporté ;
5. cancellation_reason en base mais non mappé dans l'entité ; reservation_expires_at nullable en base mais non nullable en Kotlin ;
6. NUMERIC(10,2) sans borne maximale (erreur SQL au-delà) ; pas de contrainte d'unicité (order_id, product_id) ;
7. nettoyage des clients/produits après chaque test à cause des tests du seed qui partagent le conteneur.


**Agent** · 2026-12-15 15:11 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:11 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:11 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:11 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:12 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:12 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:12 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:13 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:13 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:13 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:13 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:13 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:13 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:13 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:13 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:15 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 15:15 UTC

# Revue CTT-9 : création de commande (POST /orders)

Je n'ai pas relancé le build, comme convenu. Je n'ai rien exécuté, donc le risque de la remarque 1 reste à confirmer par un test.

## Constat global
Le cœur est solide.
- **Stock** : le décrément est conditionnel et atomique. La réservation est faite avant l'insertion, dans une seule transaction. Les lignes sont traitées par `productId` croissant. L'échec d'une ligne annule tout, car l'exception traverse les deux proxys transactionnels.
- **Priorité des erreurs** : 400, puis 422 (client avant produit), puis 409.
- **Données figées** : statut client, prix, poids et montants sont copiés. L'échéance vaut `createdAt` (tronqué à la microseconde) + 15 min.
- **Concurrence** : en READ COMMITTED, le `UPDATE` attend le verrou de ligne puis réévalue la condition. `availableQuantity` est donc déterministe dans les tests concurrents. Le `FOR KEY SHARE` des clés étrangères d'`order_line` ne bloque pas un `UPDATE` non-clé.
- **Frontières Modulith** : `order` n'utilise que `StockService`, `CustomerService` et leurs snapshots. `catalog` et `customer` ne dépendent pas de `order`.
- **JPA** : `LAZY` partout, un seul `findAllById`, pas de N+1 (les inserts de lignes sont unitaires à cause d'IDENTITY, sans impact). Les index de V3 correspondent aux requêtes prévues : liste client CTT-16 et job d'expiration CTT-17 (index partiel `WHERE status='PENDING'`). V3 n'est pas commitée, donc modifiable.
- **Kotlin** : pas de `!!`, pas de `data class` d'entité. Les CHECK de V3 sont cohérents.

## Remarques

**[Important]** `order/dto/UniqueProductIds.kt:22` et `CreateOrderRequest.kt:29` : un élément `null` dans `lines` n'est pas rejeté (500 probable).
- Scénario : `{"customerId":1,"shippingZone":"FRANCE","lines":[null]}`. Jackson-Kotlin n'est pas strict sur les éléments de collection. `@Valid` ignore les `null`. Le validateur fait ensuite `it.productId` sur un `null`, ce qui donne une NPE et un 500 au lieu d'un 400 `VALIDATION_ERROR` (A11, C11).
- Suggestion : écrire `List<@NotNull @Valid CreateOrderLineRequest>?`. `-Xemit-jvm-type-annotations` est déjà activé. Ajouter un cas `"lines":[null]` dans `invalidBodies`.
- À confirmer par ce test.

**[Mineur]** `catalog/StockService.kt:22` : `@Transactional` (REQUIRED) sur `reserve`.
- Appelée seule, la méthode ouvrirait sa propre transaction. L'atomicité multi-lignes de C6 n'est alors plus garantie, sans erreur visible.
- Suggestion : `@Transactional(propagation = MANDATORY)` pour échouer vite.

**[Mineur]** `order/service/OrderService.kt:5` et `dto/CreateOrderRequest.kt:4-5` : cycle de paquets `dto` ↔ `service`.
- Le service importe un DTO web (sens web → app inversé). Le DTO d'entrée importe `NewOrder`.
- Retourner un DTO depuis le service reste défendable avec `open-in-view=false` (lecture lazy, CTT-15 et CTT-16). Pour casser le cycle, déplacer `toNewOrder()` dans le contrôleur ou un mapper.

**[Mineur]** `V3...sql:45` : pas d'unicité `(order_id, product_id)`.
- L'invariant « pas de doublon » n'est gardé que par le DTO et `Order.create`. Un futur chemin d'écriture (CTT-11 ou autre) pourrait le casser silencieusement.
- Suggestion : `UNIQUE (order_id, product_id)`. Cet index couvre aussi `ix_order_line_order_id`, donc on peut supprimer le second.
- `decisions.md` cite l'index `order_line(order_id)` : à mettre à jour avec l'accord de Dan.

**[Mineur]** `order/entity/Order.kt:44` : `reservationExpiresAt` est non nul en Kotlin et nullable en base (voir le point 5).

**[Mineur]** `shared/exception/ApiExceptionHandler.kt` : les erreurs gérées par `ResponseEntityExceptionHandler` sont sans `code`.
- C'est le cas des 415, 405 et du 400 de type d'argument. Les 500 non gérés sortent en JSON Boot, pas en `problem+json`.
- Suggestion : poser le `code` dans `handleExceptionInternal`. Ajouter un `@ExceptionHandler(Exception)` qui logge en `error` et renvoie un `INTERNAL_ERROR` sans détail. Ce point couvre aussi le dépassement `NUMERIC(10,2)` du point 6.

**[Mineur]** `order/controller/OrderController.kt:21` : `fromCurrentRequest()` produit un `Location` avec l'hôte interne derrière un répartiteur de charge.
- Multi-instance : sans `server.forward-headers-strategy=framework` dans `application-prod.yaml`, l'URL absolue exigée par Q2 est fausse.

**[Mineur]** `CreateOrderConcurrencyTest.kt:115` : le test d'interblocage n'est que probabiliste.
- Aucune synchronisation ne force l'entrelacement A→B / B→A. Sans le tri, il peut passer 5 fois sur 5.
- Le tri est couvert par `OrderTest`, mais l'ordre réel des appels `reserve` ne l'est pas.
- Suggestion : au minimum, retirer le tri une fois à la main pour vérifier que le test échoue. Documenter la limite.

**[Mineur]** `CreateOrderApiTest.kt:143` : un test mélange trois comportements.
- Persistance identique à la réponse, décrément du stock et identifiants distincts. Découper en deux ou trois tests.

**[Mineur]** Les chaînes numériques sont probablement acceptées : `"quantity":"2"` ou `"customerId":"5"` (coercition scalaire de Jackson).
- Seul `"abc"` est testé. Décider si c'est voulu. Sinon, désactiver la coercition de scalaires.

## Les 7 points du dev

1. **`BusinessException` à la racine de `shared`** : OK. C'est la bonne place pour que chaque module l'étende sans voir le handler. Le couplage à `HttpStatus` dans `catalog` est un compromis acceptable (YAGNI). `Map<String, Any>` est peu typé mais suffisant.
2. **`accept-float-as-int: false`** : à garder. Il est testé (`quantity decimal`) et sûr quelle que soit la valeur par défaut de Jackson 3. Il est global : le noter dans `decisions.md`. Voir aussi la remarque sur la coercition de chaînes.
3. **JSON mal formé → `errors: []`, erreur de type seule** : accepté, conforme à C11 (Jackson s'arrête à la première erreur de type). À documenter. Vérifier le cas d'un corps `[]` ou d'un type racine erroné (chemin vide, donc `errors: []`) : le message reste correct.
4. **Seul le premier produit inconnu est rapporté** : à garder. Le contrat Q4 est `productId` unique et le tri croissant est déterministe, cohérent avec Q5 et C6. Lister tous les ids changerait le contrat.
5. **`cancellation_reason` non mappé, `reservation_expires_at` nullable en base mais non nul en Kotlin** : acceptable à ce stade.
   - Garder `cancellation_reason` (A6, coût nul, CHECK déjà posé).
   - Garder la colonne nullable : A5 efface l'échéance à la confirmation.
   - Ne pas changer l'entité avant CTT-10 (YAGNI). Ajouter un commentaire sur `Order.reservationExpiresAt`. En CTT-10, passer en `Instant?`, `var` et `OrderResponse` nullable, avec peut-être un CHECK `status <> 'PENDING' OR reservation_expires_at IS NOT NULL`.
6. **`NUMERIC(10,2)` sans borne maximale, pas d'unicité `(order_id, product_id)`** :
   - Borne : conforme à Q7. Le risque est faible (le stock plafonne la quantité). Il faut un handler 500 propre et une ligne dans le README.
   - Unicité : à ajouter (voir la remarque Mineur ci-dessus), c'est quasi gratuit.
7. **Nettoyage des clients et produits après chaque test** : justifié. `ApplicationIntegrationTest` vérifie l'égalité exacte des ids du seed (1–3 et 1–5), et le conteneur est partagé. Garder `deleteCreated` en `@AfterEach`. Une dérive de séquence est sans effet. Ne pas affaiblir les tests du seed.

## Rapport au lead
- Remarques : 0 Bloquant, 1 Important, 9 Mineur.
- Les 3 plus importantes :
  1. `"lines":[null]` donne probablement une NPE et un 500, au lieu d'un 400 `VALIDATION_ERROR`. Corriger avec `List<@NotNull @Valid …>` et ajouter un test.
  2. `StockService.reserve` devrait être en `Propagation.MANDATORY` pour protéger l'atomicité de C6. Ajouter `UNIQUE (order_id, product_id)` dans V3 (non commitée).
  3. Les erreurs de framework (415, 405) et les 500 n'ont pas de `code` ni de `problem+json`. Prévoir un handler générique et `forward-headers-strategy` en prod pour le `Location`.
- Les 7 points du dev sont acceptés. Seul le point 6 appelle une modification : l'unicité, qui nécessite une mise à jour de `decisions.md`.
