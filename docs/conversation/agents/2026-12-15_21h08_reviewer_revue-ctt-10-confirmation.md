# reviewer : Revue CTT-10 confirmation (2026-12-15)


---

**Agent principal** · 2026-12-15 21:08 UTC

Relis CTT-10 (POST /orders/{id}/confirm) sur la branche feature/CTT-10-confirmation-commande, non commitée : `git diff` + fichiers non suivis. Sources : docs/decisions.md (A5, A6, A9, A13, C10, C11, C13, C15), docs/stories/CTT-10-confirmation-commande.md (CA1-CA15, Q10-Q15), CLAUDE.md. Applique ta grille en 12 points. Ne modifie rien.

Build revérifié par le lead : 537 tests, 0 échec ; Postman rejoué 18/18. Ne relance le build que pour démontrer un défaut précis.

Points à examiner en priorité :
- K3 : `confirmOrder` non transactionnel, `TransactionTemplate`, `Order.confirm(now)` retournant un `ConfirmationResult`, exception levée après commit. Vérifie qu'aucun chemin n'annule l'annulation, qu'aucune transaction englobante (appelant transactionnel) ne fausse le schéma, et que les exceptions de domaine ne fuient pas dans la transaction.
- Ordre des verrous : flush de l'UPDATE versionné de la commande puis `release` (produits par id croissant) — risque d'interblocage avec la création (qui verrouille produits puis insère la commande) ou avec le futur job CTT-17 ?
- `StockService.release(Map<Long, Int>)` : API publique, MANDATORY, incrément atomique ; frontière Modulith.
- Affirmation du dev : « la confirmation exécute exactement 2 requêtes SQL, 1 ou 20 lignes » — plausible alors qu'une commande expirée doit rendre le stock ligne par ligne ? Vérifie ce qui est mesuré.
- `ObjectOptimisticLockingFailureException` → 409 CONCURRENT_MODIFICATION : où est-ce traduit ? Pas de 500 possible ?
- Q10 (comparaison sur la valeur enregistrée), Q11 (échéance conservée si annulée), Q12 (`orderId`, `currentStatus`), Q13 (null explicites), contrat C10 étendu sur toutes les routes.
- Fiabilité des tests de concurrence (flaky ? timeouts ? nettoyage des données entre tests, pool de connexions).
- Choix soumis par le dev : (a) `release(Map<Long, Int>)` plutôt qu'un DTO ; (b) requête 405 ajoutée à Postman ; (c) message `INVALID_ORDER_STATUS` propre à la confirmation, à généraliser en CTT-11 ; (d) `protected set` pour JPA au lieu de `private set`. Donne un avis sur chacun.

Classe chaque remarque : bloquante / importante / mineure, avec fichier:ligne et correction proposée. Termine par ## Rapport au lead (10 lignes max).


**Agent** · 2026-12-15 21:08 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:08 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-10-confirmation-commande.md


**Agent** · 2026-12-15 21:08 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:08 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:09 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:09 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:10 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:11 UTC

# Revue CTT-10 : confirmation de commande (`POST /orders/{id}/confirm`)

Je n'ai relancé ni le build ni les tests et je n'ai modifié aucun fichier. La revue repose sur le diff, les fichiers non suivis et la lecture du code, des tests et de `docs/decisions.md`. Je n'ai pas relu les 139 lignes ajoutées à la collection Postman. J'ai seulement vérifié qu'elle contient des appels `confirm`.

**Verdict : aucune remarque bloquante.** Les critères CA1 à CA15 et les questions Q10 à Q15 sont couverts. Aucune règle cachée du PDF n'est implémentée. Les remarques ci-dessous sont à arbitrer.

## Points prioritaires

### K3 : schéma transactionnel
- **Pas d'annulation de l'annulation.** `confirmOrder` n'est pas `@Transactional` (la classe ne l'est pas non plus, seules `createOrder` et `getOrder` le sont par méthode). Le `TransactionTemplate` valide l'écriture, puis `when(result)` lève `ReservationExpiredException` ou `InvalidOrderStatusException` hors transaction. Aucun chemin ne défait la mise à jour.
- **Exceptions de domaine.** `OrderNotFoundException` est levée dans le lambda. La transaction est annulée alors qu'il n'y a rien à écrire, ce qui est inoffensif. Les refus métier sont des valeurs de retour (`ConfirmationResult`), donc rien ne fuit dans la transaction.
- **Transaction englobante : fragile, voir remarque 1.**

### Ordre des verrous
- **Confirmation contre confirmation.** Elle verrouille la ligne de la commande (UPDATE versionné, flush explicite), puis les produits par id croissant (`toSortedMap`). Deux confirmations de commandes différentes ne se bloquent donc pas.
- **Création contre confirmation.** La création verrouille les produits par id croissant, puis insère une ligne neuve de commande, que personne d'autre ne peut verrouiller. Il n'y a pas de cycle possible.
- **Confirmation contre job CTT-17 : risque, voir remarque 2.**

### `StockService.release`
- `MANDATORY` est correct et testé : un appel hors transaction est refusé, et le rollback de l'appelant annule la libération.
- L'incrément est atomique en SQL (`stock + :quantity`). Il n'y a ni lecture ni écriture sur une entité.
- La frontière Modulith est respectée : l'API est à la racine du module, avec des types primitifs, sans entité ni repository exposé.

### Affirmation « exactement 2 requêtes »
- **Ce qui est mesuré.** `ConfirmOrderApiTest.kt:410-427` mesure uniquement le chemin nominal 200 (1 SELECT et 1 UPDATE), pour 1 ligne puis 20 lignes.
- **Ce qui ne l'est pas.** Le chemin « expirée » n'est pas mesuré. Il coûte 2 requêtes plus N incréments (un par produit), soit un coût linéaire en écritures. Ce n'est pas un N+1 en lecture. Voir remarque 3.

### `ObjectOptimisticLockingFailureException` : où est-elle traduite ?
- Elle l'est uniquement par le `try/catch` de `OrderService.kt:103-107`.
- Le flush explicite et le commit sont tous deux dans `transactionTemplate.execute`, donc dans le `try`. Aucun 500 n'est possible sur ce chemin.
- `ApiExceptionHandler` ne gère pas cette exception : le seul filet est `Exception` → 500 `INTERNAL_ERROR`. Voir remarque 4.

### Q10 à Q13 et contrat C10
- **Q10.** L'entité est relue en base, donc l'échéance est déjà tronquée à la microseconde. La comparaison `now < deadline` utilise cette valeur. `OrderTest` couvre le cas nano (`…123456500`).
- **Q11.** `expire()` conserve `reservationExpiresAt`.
- **Q12.** `orderId` et `currentStatus` sont présents.
- **Q13.** `OrderResponse` n'a aucune annotation d'omission des nulls, et `application.yaml` ne configure rien de tel. Les deux champs sont donc toujours sérialisés. CA12 compare le texte JSON du POST, du GET et de la liste.
- **Contrat étendu.** Il passe par `OrderResponse.from` sur toutes les routes.

## Remarques

1. **[Important] `OrderService.kt:99-107` : la garantie K3 dépend de l'absence de transaction englobante.**
   - Problème : le `TransactionTemplate` est en `REQUIRED` par défaut. Si un appelant futur (CTT-11, un job, un autre module) est `@Transactional`, la confirmation rejoint sa transaction. `ReservationExpiredException` est alors levée dans la transaction de l'appelant, qui est annulée. L'annulation et la libération du stock sont perdues, et la commande reste `PENDING`.
   - Les tests utilisent d'ailleurs ce comportement : `ConfirmOrderConcurrencyTest.kt:~152-160` fait exprès de rejoindre la transaction pour forcer une lecture périmée. Cela prouve K7, mais exerce un chemin qui n'existe pas en production.
   - Correction : ajouter un commentaire explicite sur le prérequis « appelé hors transaction ». Si Dan veut une garantie forte, ajouter un garde-fou (`check(!TransactionSynchronizationManager.isActualTransactionActive())`) ou une propagation `REQUIRES_NEW`. Ces deux options obligent à réécrire le test K7, par exemple avec deux threads et un verrou explicite ou `Thread.sleep` contrôlé. Je recommande le commentaire plus un test de garde-fou. Le coût de la solution forte est disproportionné pour l'instant.

2. **[Important, à reporter dans la story CTT-17] ordre des verrous du futur job.**
   - Scénario : si un job traite plusieurs commandes dans une seule transaction (`FOR UPDATE SKIP LOCKED`) et libère les produits commande par commande, l'ordre n'est plus croissant globalement.
   - Exemple : le job libère {P2} puis {P1}, pendant qu'une confirmation de {P1,P2} verrouille P1 puis attend P2. C'est un interblocage.
   - Correction : une transaction par commande, ou fusionner les quantités de tout le lot dans une seule `Map` envoyée à `release`. Ce second point justifie le choix de `Map<Long, Int>`. À écrire dans la story CTT-17 et dans `decisions.md`.

3. **[Important, documentation] « exactement 2 requêtes, 1 ou 20 lignes ».**
   - Problème : l'affirmation n'est vraie que pour le chemin nominal. Pour une commande expirée, il y a 2 requêtes plus N `UPDATE product`. La borne de la story (C13/C14) vise les lectures.
   - Correction : reformuler (README, journal, rapport du dev) en « 2 requêtes en confirmation nominale ; N+2 en expiration, une écriture par produit, volontairement ordonnée ». Option : ajouter un test de comptage sur le chemin expiré (par exemple `2 + nombre de produits`), pour figer le comportement.
   - Je ne propose pas de requête unique : un `UPDATE … FROM (VALUES …)` ne garantit pas l'ordre de verrouillage.

4. **[Mineur] `ApiExceptionHandler.kt` : aucune gestion globale de `ObjectOptimisticLockingFailureException`.**
   - Scénario : CTT-11 (annulation) et CTT-17 retomberont sur le même conflit de version. Chaque service devra refaire son `try/catch`, et un oubli donnerait un 500.
   - Correction : à ce stade, c'est du YAGNI acceptable. À traiter dès CTT-11, avec soit un handler global générique (409 `CONCURRENT_MODIFICATION`, sans `orderId`), soit un helper commun.

5. **[Mineur] `OrderService.kt:117-125` : la réponse est construite avant le test du résultat.**
   - Scénario : `OrderResponse.from(order)` est calculé sur les chemins de refus, puis jeté.
   - Correction : retourner `result` seul et construire la réponse après le `when` (l'entité lue dans la transaction n'est plus utilisable hors session, sauf en conservant les lignes déjà chargées). Gain très faible, à ignorer si cela complique le code.

6. **[Mineur] `Order.kt:~99` : `checkNotNull(reservationExpiresAt)` dans le domaine.**
   - Raison : une échéance `Instant?` mutable oblige à cette vérification. L'invariant « PENDING implique échéance non nulle » est sain, et le fail fast est correct. Je note seulement que la contrainte n'est pas portée par le type.

7. **[Mineur] observabilité.**
   - Problème : il n'y a aucun log quand une annulation pour expiration a lieu, ni quand un conflit de version est détecté.
   - Correction : un log `info` « order {id} cancelled: reservation expired, stock released » (identifiants uniquement, sans donnée sensible) et un log `warn` sur le conflit de version.

8. **[Mineur] `ConfirmOrderConcurrencyTest.kt:~96`.**
   - Problème : ligne de plus de 120 caractères, et `storedOrder` renvoie un `Triple` peu lisible.
   - Correction : introduire une petite `data class StoredOrder(status, reason, expiresAt)`.

9. **[Mineur] `OrderService.kt:105` : le commentaire est trompeur.**
   - Problème : « the losing transaction is rolled back as a whole » est vrai pour un échec au flush. Pour un échec au commit, c'est vrai aussi, mais le commentaire laisse croire qu'il y a une seule cause.
   - Correction : préciser « au flush ou au commit ».

## Fiabilité des tests de concurrence
- **Déterminisme.** CA13 et CA14 tolèrent les entrelacements autorisés par Q15. Le cas strict K7 est déterministe (deux transactions entrelacées).
- **Timeouts.** `future.get(30s)` est présent. Le pool de threads est fermé dans un `finally`. Hikari (10 connexions par défaut) suffit largement : 2 threads, plus 1 transaction englobante et 1 thread dans K7.
- **Nettoyage.** `@AfterEach` appelle `data.deleteCreated()` et remet l'horloge à sa valeur par défaut. Je n'ai pas trouvé d'état partagé entre tests.
- **Limite.** CA15 est probabiliste, comme son équivalent de CTT-9. Il peut passer sans détecter une régression d'ordre. C'est documenté dans le test, donc acceptable.
- **Risque de flaky.** Je n'en vois pas. `SqlStatementRecorder` n'est pas utilisé ici, c'est `Statistics` de Hibernate.

## Avis sur les choix soumis par le dev
- **(a) `release(Map<Long, Int>)` plutôt qu'un DTO : approuvé.**
  - Cohérent avec `reserve(productId, quantity)`, sans type superflu (YAGNI).
  - Le tri est encapsulé dans le module `catalog`, ce qui donne une garantie unique.
  - Un DTO ne se justifierait que si la signature grossit.
- **(b) Requête 405 ajoutée à Postman : approuvé.** C'est exigé par le livrable de la story (confirmation nominale, 409 `RESERVATION_EXPIRED`, 409 `INVALID_ORDER_STATUS`, 400, 404, 405).
- **(c) Message `INVALID_ORDER_STATUS` propre à la confirmation : acceptable pour l'instant** (YAGNI). Le message « cannot be confirmed » devra être paramétré ou neutralisé en CTT-11. Proposition : un message neutre (« Order X is CONFIRMED: this operation is not allowed »), ou bien un paramètre `operation`. À trancher au début de CTT-11. Les tests de CTT-10 qui figent le texte devront alors être adaptés.
- **(d) `protected set` plutôt que `private set` : approuvé.** Le plugin `allOpen` rend les propriétés d'entité ouvertes. Kotlin refuse un setter privé sur une propriété ouverte. `protected set` est le compromis habituel avec JPA. Je n'ai pas compilé la variante `private set`, c'est donc une déduction.

## Rapport au lead
- **Bloquantes : 0. Importantes : 3. Mineures : 6.** Les 15 critères d'acceptation et les questions Q10 à Q15 sont conformes. K3 est correct : l'exception est levée après commit et aucun chemin n'annule l'annulation.
- **Les 3 plus importantes :**
  1. Le schéma K3 suppose un appel hors transaction (`TransactionTemplate` en `REQUIRED`). Une transaction englobante annulerait l'annulation et la libération. À documenter ou garder par un test (remarque 1).
  2. Le futur job CTT-17 risque un interblocage s'il libère plusieurs commandes dans une transaction avec un ordre de produits non global. À écrire dans cette story : une transaction par commande, ou une seule `Map` fusionnée pour le lot (remarque 2).
  3. L'affirmation « exactement 2 requêtes » n'est vraie que pour le chemin nominal. L'expiration coûte N+2 écritures, non mesurées. Reformuler et éventuellement ajouter un test (remarque 3).
- Le conflit de version est traduit en 409 uniquement dans `confirmOrder`. Un handler global sera utile dès CTT-11 (remarque 4).
- Choix du dev : (a), (b), (d) approuvés ; (c) acceptable, à généraliser en CTT-11.
- Tests de concurrence : déterministes pour K7, tolérants pour CA13 et CA14, bien bornés en timeout. CA15 est probabiliste mais documenté.

Fichiers principaux examinés, tous sous `<projet>/src/` :
- `main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt`
- `main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt`
- `main/kotlin/com/carbookr/ordermanagement/order/entity/ConfirmationResult.kt`
- `main/kotlin/com/carbookr/ordermanagement/catalog/StockService.kt`
- `main/kotlin/com/carbookr/ordermanagement/catalog/repository/ProductRepository.kt`
- `test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderConcurrencyTest.kt`
- `test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt`
