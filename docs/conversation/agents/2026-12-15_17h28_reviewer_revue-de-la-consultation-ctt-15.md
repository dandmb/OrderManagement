# reviewer : Revue de la consultation CTT-15 (2026-12-15)


---

**Agent principal** · 2026-12-15 17:28 UTC

Revue de CTT-15 (GET /orders/{id}), branche feature/CTT-15-consultation-commande, répertoire <projet>.
Changements : `git diff` pour les fichiers modifiés (OrderController, OrderRepository, OrderService, ApiExceptionHandler, collection Postman) et lecture directe des nouveaux fichiers (order/exception/OrderNotFoundException.kt, src/test/.../order/GetOrderApiTest.kt). Ignore docs/decisions.md et docs/journal-agents.md (lead).
Références : docs/stories/CTT-15-consultation-commande.md (CA1–CA10, réponses du lead section 7), docs/decisions.md (C10–C13, codes d'erreur), CLAUDE.md.
Le lead a vérifié : build vert (442 tests) et collection Postman rejouée (9/9). Ne relance le build que si nécessaire.
Story petite : revue proportionnée, concentre-toi sur ce qui compte : fetch join et N+1 (pagination/ordre/duplication de lignes), transaction readOnly, réutilisation du mapping, gestion des erreurs d'URL (effets de bord des redéfinitions dans ApiExceptionHandler sur les autres endpoints), qualité du test de comptage SQL, KISS/YAGNI.
Le dev soumet 4 points ; recommandation courte pour chacun :
1. messages « must be an integer » (aussi pour hors BIGINT) et « must be greater than 0 » ;
2. redéfinitions handleTypeMismatch / handleHandlerMethodValidationException globales à l'API ;
3. statistiques Hibernate activées seulement dans GetOrderApiTest (un démarrage de contexte supplémentaire) ;
4. CA4 couvert indirectement (corps du GET comparé au texte exact de la création).


**Agent** · 2026-12-15 17:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:28 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-15-consultation-commande.md


**Agent** · 2026-12-15 17:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:28 UTC

## Revue CTT-15 (GET /orders/{id})

Je n'ai pas relancé le build. J'ai lu le diff, la story et les fichiers nouveaux.

**Conformité.** CA1 à CA10 sont couverts. Les réponses du lead sont respectées : 0 et négatifs en 400, hors BIGINT en 400, propriété `orderId` pour le 404 et champ `id` dans `errors[]`. Je ne vois aucune règle cachée du PDF. Le service lit la commande telle qu'enregistrée, sans recalcul ni accès à `Clock`.

**Points vérifiés, conformes**
- **Fetch join.** `findWithLinesById` est un `LEFT JOIN FETCH` sur une seule collection, avec un filtre sur l'id. Il n'y a ni pagination ni risque de doublons au niveau SQL. Hibernate 6 déduplique de toute façon l'entité racine. Une commande sans ligne reste lisible grâce au `LEFT`.
- **Ordre des lignes.** Le `@OrderBy("productId ASC")` de l'entité est appliqué aussi dans la requête avec fetch join. Le contrat C10 est donc tenu.
- **Transaction.** `@Transactional(readOnly = true)` est bien sur le service. Le mapping `OrderResponse.from` s'exécute dans la transaction, donc `open-in-view=false` ne pose pas de problème.
- **Réutilisation.** `OrderResponse.from` sert à la création et à la lecture, sans duplication.
- **Pas d'effet de bord sur les autres endpoints.** `TypeMismatchException` ne concerne que les paramètres d'URL ou de requête. Les erreurs de corps JSON passent par `HttpMessageNotReadable`, qui reste inchangé. `HandlerMethodValidationException` n'est levée que si une méthode a des contraintes directes sur ses paramètres. Pour `POST /orders`, `@Valid @RequestBody` lève toujours `MethodArgumentNotValidException`. La redéfinition ne change donc rien aujourd'hui pour les autres endpoints.

**Remarques**

- [Mineur] `GetOrderApiTest.kt` (test `an existing order is returned…`, CA1) — le test ne distingue pas `@OrderBy` d'un simple ordre d'insertion. `Order.create` persiste déjà les lignes triées (`sortedLines`), donc les ids de lignes suivent l'ordre des produits. Si quelqu'un retire `@OrderBy`, le test reste vert alors que PostgreSQL ne garantit aucun ordre sans `ORDER BY`. Suggestion : insérer en base une ligne d'id plus petit pour un produit plus grand, ou ajouter un commentaire qui assume cette limite. Ce n'est pas bloquant.
- [Mineur] `GetOrderApiTest.kt` (test de comptage SQL) — `statistics.clear()` puis `getOrder` est correct. Le test est déterministe, car l'égalité entre 1 et 20 lignes plus la borne `≤ 2` détectent bien un N+1. Mais `isPositive()` seul ne prouve pas que le compteur est branché. C'est acceptable, puisque `isPositive` échouerait si les statistiques étaient désactivées.
- [Mineur] `OrderController.kt` — le KDoc « Explicit message: it stays in English… » est collé à `getOrder` mais explique l'annotation `@Positive`. Il serait plus clair en commentaire sur le paramètre, ou à reformuler en « pourquoi ». Aucun impact fonctionnel.
- [Mineur] `ApiExceptionHandler.kt` (`handleHandlerMethodValidationException`) — `result.methodParameter.parameterName` dépend de l'option `-parameters` ou de `-java-parameters` de Kotlin. Le test passe, donc c'est bon avec la configuration actuelle. Le repli `"value"` masquerait toutefois une perte de cette option. Ce risque est faible, et je ne demande pas de changement.

Aucun bloquant, aucun important.

## Recommandations sur les 4 points du dev

1. **Messages « must be an integer » (y compris hors BIGINT) et « must be greater than 0 ».** À accepter. Ils sont cohérents avec le message déjà utilisé pour les entiers (`invalidValueMessage`) et avec le choix du lead (Q2). Le test fige les messages en anglais malgré `Accept-Language: fr-FR`, ce qui est un bon contrôle de C11.
2. **Redéfinitions globales de `handleTypeMismatch` et `handleHandlerMethodValidationException`.** À accepter. C'est le bon endroit, car un traitement par contrôleur dupliquerait le format d'erreur. Le seul effet visible est que tout futur paramètre d'URL ou de requête invalide donnera le même `VALIDATION_ERROR`, ce qui est cohérent avec C11 et C12. Sans cela, le framework aurait renvoyé un `ProblemDetail` sans `errors[]`. Je recommande d'ajouter un test unitaire quand un deuxième endpoint avec `@RequestParam` apparaîtra (YAGNI pour l'instant).
3. **Statistiques Hibernate activées seulement dans `GetOrderApiTest`.** À accepter. Les statistiques coûtent un peu de performance et ne doivent pas être actives en production ni dans toute la suite. Le surcoût est un démarrage de contexte Spring de plus, car les propriétés de `@SpringBootTest` créent un contexte distinct. Il est acceptable pour une seule classe. À reconsidérer seulement si d'autres tests de comptage SQL arrivent, par exemple CTT-16, et qu'il faut alors partager une configuration.
4. **CA4 couvert indirectement.** À accepter avec une réserve. Comparer le corps du GET au texte exact du POST, dont le format est déjà verrouillé par CTT-9 (CA23), couvre bien la lecture. Les valeurs à 2 décimales sont vérifiées par `isStrictlyEqualTo` et par `contains` sur le texte brut dans CA1 et CA3. En revanche, les seuils 100,00 et 100,01 (CA4 littéral) ne sont pas rejoués sur le GET. Une lecture ne recalcule rien et le format vient de `OrderResponse` partagé, donc le risque est quasi nul. Le lead peut valider l'indirect. Il peut aussi demander un petit test paramétré, mais je le juge superflu.

## Rapport au lead

- **Remarques :** 0 bloquant, 0 important, 4 mineures.
- **Point 1, `@OrderBy` non discriminé par le test.** CA1 passe aussi sans `@OrderBy`, car les lignes sont insérées triées.
- **Point 2, test du compteur SQL.** Il est solide : égalité entre 1 et 20 lignes, borne `≤ 2`, et le compteur est prouvé actif par `isPositive`.
- **Point 3, handlers d'erreur globaux.** Ils n'ont aucun effet de bord sur `POST /orders`, car les erreurs de corps JSON et `@Valid @RequestBody` passent par d'autres handlers.
- **Les 4 points du dev.** Je recommande de les accepter. Pour le point 4, la couverture est indirecte mais suffisante.
