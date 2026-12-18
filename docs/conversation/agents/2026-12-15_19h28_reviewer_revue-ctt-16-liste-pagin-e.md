# reviewer : Revue CTT-16 liste paginée (2026-12-15)


---

**Agent principal** · 2026-12-15 19:28 UTC

Relis CTT-16 (GET /customers/{id}/orders, liste paginée) sur la branche feature/CTT-16-liste-commandes-client, non commitée : le diff est `git diff` + fichiers non suivis (`git status`). Sources : docs/decisions.md (A12, C10, C11, C13, C14, tableau des codes d'erreur), docs/stories/CTT-16-liste-commandes-client.md (11 critères), CLAUDE.md. Applique ta grille en 12 points. Ne modifie rien.

Build déjà revérifié par le lead : 480 tests, 0 échec ; collection Postman rejouée 13/13. Inutile de relancer le build complet sauf pour démontrer un défaut précis.

Le dev soumet ces choix, donne un avis argumenté sur chacun :
(a) `id` du chemin, `page` et `size` liés dans un seul objet `CustomerOrdersQuery` (pour lister toutes les erreurs, Q7) ; effet : `abc` dans l'URL + `size=0` renvoie les erreurs id ET size.
(b) `@InitBinder` local dans `CustomerOrderController` avec le validateur standard de Boot, car le validateur MVC de Boot 4.2 n'implémente pas `validateValue` (size=101 ignoré si page=abc). Alternative : configuration MVC globale.
(c) `CustomerOrdersQuery` en classe simple (pas data class) pour que `?size=` retombe sur le défaut ; `totalPages` en Long.
(d) Pagination en deux étapes conservée alors qu'Hibernate 7.4 paginerait en SQL une requête unique JOIN FETCH + Pageable (3 requêtes au lieu de 4) ; le test anti-régression ne peut donc pas devenir rouge par cette mutation.
(e) Paramètres inconnus ignorés : non testés.

Vérifie aussi : cohérence avec le contrat C10 (réutilisation d'OrderResponse.from), absence de N+1, ordre stable de la page, garde offset ≥ total, gestion des débordements int, frontières Modulith (order → customer uniquement via CustomerService), que la modification de ApiExceptionHandler (« must be an integer ») ne change pas les réponses existantes de CTT-9/CTT-15, et la qualité du SqlStatementRecorder de test.

Classe chaque remarque : bloquante / importante / mineure, avec fichier:ligne et correction proposée. Termine par ## Rapport au lead (10 lignes max).


**Agent** · 2026-12-15 19:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 19:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 19:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 19:29 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 19:29 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 19:29 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 19:29 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 19:30 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 19:30 UTC

## Revue CTT-16 (GET /customers/{id}/orders)

Je n'ai rien modifié. J'ai relu le diff, les fichiers non suivis, la story, C14 et le tableau des codes d'erreur. Pour vérifier le point 1 ci-dessous, j'ai inspecté le bytecode de `spring-web` et `spring-webmvc` 7.1.0 avec `javap`. Je n'ai pas lancé le build.

### Remarques

**[Bloquant] `CustomerOrdersQuery.kt:15-19` et `CustomerOrderController.kt:33` — le paramètre de requête `?id=` écrase l'identifiant du chemin.**
- Le binder Spring résout d'abord les paramètres de requête, puis les variables d'URI en repli. Je l'ai vu dans `ExtendedServletRequestValueResolver.getRequestParameter`, qui appelle `super` avant `getUriVars`. `addBindValues` fait de même avec `addValueIfNotPresent`.
- Scénario : `GET /customers/1/orders?id=2` renvoie la liste du client 2, sans 400 ni 404.
- Cela contredit l'isolation entre clients (CA1) et l'URL, et contournerait tout contrôle de propriétaire en v2.
- Le même mécanisme lit un en-tête HTTP nommé `Page` ou `Size` en dernier recours. C'est moins grave.
- Aucun test ne couvre ce cas.
- Correction possible : lier l'`id` hors de l'objet de binding, avec `@PathVariable @Positive id` plus un objet `page`/`size`. Le cumul Q7 « id + size invalides » exigé par CA9 serait alors perdu, car une erreur de binding court-circuite la validation de méthode. Il faut donc arbitrer.
  - Option A : garder l'objet, mais rejeter ou ignorer tout paramètre de requête `id`. Par exemple, `@InitBinder` plus un contrôle explicite du paramètre `id` qui renvoie 400 `VALIDATION_ERROR` sur le champ `id`.
  - Option B : relâcher Q7 pour le cumul id + paramètre.
- Dans les deux cas, ajouter un test : `GET /customers/{K}/orders?id={L}` ne doit jamais lister les commandes de L.

**[Mineur] `OrderService.kt:73` — `ids.mapNotNull { orders[it] }` masque une incohérence silencieuse.**
- Si un id de la page n'est pas rechargé, la page est plus courte que `size` sans erreur.
- Aujourd'hui, aucune commande n'est supprimée, donc le risque est nul. Il le restera tant qu'aucune suppression n'existe.
- `orders.getValue(it)` serait plus strict (fail fast). C'est un goût, à décider.

**[Mineur] `OrderService.kt:68-74` — `count` et page lus sans cohérence stricte.**
- Une commande créée entre le `count` et la requête des ids donne un `totalElements` décalé de 1. C'est acceptable en READ COMMITTED.
- Une phrase dans la Javadoc ou dans C14 suffit.

**[Mineur] `SqlStatementRecorder.kt:18` — état statique global partagé et jamais purgé.**
- La liste enregistre toutes les requêtes de tous les threads, y compris celles d'un futur job d'expiration A9, ce qui rendrait CA11 flaky. Elle croît aussi pendant toute la classe de test.
- Les tests étant séquentiels et un seul contexte activant l'inspecteur, c'est correct aujourd'hui.
- Améliorations possibles : filtrer par thread, ou passer par un bean enregistré plutôt que par un singleton statique. Ou documenter l'hypothèse « un seul thread, pas de job actif ».
- Les `clear()` et `recorded()` en `companion` sont lisibles et suffisants. Ne pas sur-ingénier.

**[Mineur] `CustomerOrdersApiTest.kt:~330` — assertion de requêtes peu discriminante.**
- `hasSizeLessThanOrEqualTo(4)` plus l'égalité K/L protège bien contre un N+1.
- Le test vérifie aussi `fetch first` dans le SQL et l'absence de HHH90003004. La pagination en mémoire est donc couverte.
- Voir (d) pour la limite de la mutation.

**[Mineur] `ApiExceptionHandler.kt:48-54` — pas de test de non-régression ciblé.**
- La modification ne change pas les réponses de CTT-9 ni de CTT-15 (voir ci-dessous). `GetOrderApiTest` garde ses « must be an integer ».
- Les erreurs de type du corps JSON passent par `handleHttpMessageNotReadable`, pas par ce chemin. Je n'ai pas vérifié que le build couvre aussi `PostOrderApiTest`.

### Avis sur les choix du dev

**(a) Un seul objet `CustomerOrdersQuery`.** Justifié, car Q7 et CA9 exigent le cumul id + paramètres. Mais ce choix cause le défaut bloquant ci-dessus (`?id=` écrase l'id du chemin). Je valide le principe, sous réserve de corriger ce défaut. Le recours à `@field:Parameter(in = PATH)` pour springdoc est un peu acrobatique. Le rendu de `/v3/api-docs` n'est pas testé.

**(b) `@InitBinder` local avec le validateur Boot.** Bon choix. Une configuration MVC globale changerait aussi la validation des `@RequestBody` de CTT-9 et déborderait de la story. La régression est gardée par le test `page=abc&size=101`.
- Point mineur : injecter `LocalValidatorFactoryBean` par son type concret est fragile. `SpringValidatorAdapter(jakarta.validation.Validator)` serait plus léger et indépendant du bean exact. Optionnel.
- Si un second endpoint paginé apparaît, déplacer l'`@InitBinder` vers un `@ControllerAdvice` ciblé. Pas avant (YAGNI).

**(c) Classe simple et `totalPages` en `Long`.**
- Classe simple : justifié. Une `data class` exposerait `Int?`, ou bien la valeur par défaut ne se déclencherait pas pour `?size=`. `CLAUDE.md` interdit seulement la `data class` pour les entités. Le choix est défendable.
- `totalPages` en `Long` : cohérent avec `totalElements`. Le calcul `(totalElements + size - 1) / size` est sans débordement. Le JSON est identique à un `Int`.

**(d) Pagination en deux étapes conservée.** Je valide. Le test `fail_on_pagination_over_collection_fetch` exclut déjà la pagination en mémoire. Le code est explicite, indépendant du comportement d'Hibernate selon sa version, et respecte la borne P7 de ≤ 4 requêtes. Le passage à une requête unique `JOIN FETCH + Pageable` gagnerait une requête (KISS), mais je n'ai pas vérifié le comportement d'Hibernate 7.4, donc je ne le recommande pas en l'état. La mutation vers 3 requêtes ne rend pas le test rouge, mais c'est une amélioration, pas une régression. Il suffit de le noter dans la Javadoc.

**(e) Paramètres inconnus ignorés, non testés.** Conforme à Q8 : le lead a tranché « documentés, non testés ». C'est le comportement par défaut de Spring. Un test d'une ligne (`?sort=foo` → 200) coûterait peu. Le cas `?page=&size=` vide est lui déjà testé.

### Points demandés

- **Contrat C10.** `OrderResponse.from` est réutilisé et le test compare le JSON mot à mot avec `GET /orders/{id}`. Les lignes sont triées par `@OrderBy("productId ASC")`. Conforme.
- **N+1.** Quatre requêtes fixes : client, comptage, ids, commandes avec lignes par `JOIN FETCH`. `open-in-view=false`. Conforme.
- **Ordre stable.** Le tri `createdAt DESC, id DESC` est appliqué en SQL, puis l'ordre des ids est reconstitué après la requête `IN`. L'index `(customer_id, created_at DESC)` sert le tri, et Postgres ajoute un tri incrémental sur `id`, ce qui convient à Q3 (pas de nouvel index). Conforme.
- **Garde offset ≥ total.** Elle évite le dépassement de `(int) offset` côté Hibernate. Le test `page=Int.MAX_VALUE&size=100` la couvre. Conforme.
- **Débordements int.** `page` ou `size` hors `int` donnent un 400 « must be an integer ». Conforme.
- **Modulith.** `order` n'utilise que `customer.CustomerService` (racine) et `shared`. Aucune dépendance de `customer` vers `order`. `ApplicationModules.verify()` est vert d'après le build du lead.
- **`ApiExceptionHandler`.** Le nouveau `fieldErrorMessage` ne s'applique qu'aux erreurs de conversion d'un binding de type `ModelAttribute`.
  - CTT-9 : les erreurs de type du corps JSON passent par `handleHttpMessageNotReadable`.
  - CTT-15 : les erreurs de variable de chemin passent par `handleTypeMismatch`.
  - Les réponses existantes sont donc inchangées.
- **`SqlStatementRecorder`.** Voir la remarque mineure ci-dessus.

## Rapport au lead

- Bilan : 1 bloquant, 0 important, 5 mineurs.
- **Bloquant** : `GET /customers/1/orders?id=2` renvoie les commandes du client 2. Le paramètre de requête `id` a priorité sur la variable de chemin (confirmé dans le bytecode de Spring 7.1.0). À corriger avec un test ; cela demande un arbitrage entre le cumul Q7 et un `@PathVariable` séparé.
- Choix (a) validé sous réserve de ce bloquant. Choix (b) validé : un `@InitBinder` local évite l'impact global sur CTT-9. Choix (c) validé. Choix (d) validé : deux étapes sûres, test de non-pagination en mémoire en place. Choix (e) conforme à Q8.
- Contrat C10, absence de N+1 (4 requêtes fixes), tri stable, garde d'offset, `int` hors bornes, frontières Modulith et `ApiExceptionHandler` (CTT-9/CTT-15 inchangés) : conformes.
- Mineurs : `mapNotNull` qui masque une incohérence, `count` et page non atomiques, recorder statique partagé, pas de test `?sort=foo`.
- Fichiers revus : `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/CustomerOrdersQuery.kt`, `.../order/controller/CustomerOrderController.kt`, `.../order/service/OrderService.kt`, `.../shared/exception/ApiExceptionHandler.kt`, `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CustomerOrdersApiTest.kt`.
