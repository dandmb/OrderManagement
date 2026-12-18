# dev : Confirmation CTT-10 en TDD (2026-12-15)


---

**Agent principal** · 2026-12-15 20:52 UTC

Implémente CTT-10 « Confirmation de commande » en TDD sur la branche feature/CTT-10-confirmation-commande (déjà créée, ne commite rien, ne change pas de branche). Sources : docs/stories/CTT-10-confirmation-commande.md (CA1-CA15, Q10-Q15 validées), docs/decisions.md (A5, A6, A9, A13, C10, C11, C13, **C15**), CLAUDE.md. Ne lis pas le PDF.

Points imposés :
- `POST /orders/{id}/confirm`, sans corps (ignoré) → 200 + contrat C10. Erreurs d'URL comme `GET /orders/{id}` (réutilise la même validation et le même gestionnaire).
- Transitions dans `Order` (`confirm(now)` et l'expiration), statut et `cancellationReason` modifiables uniquement par ces méthodes. Expirée si `now ≥ reservationExpiresAt` tel qu'enregistré (Q10).
- PIÈGE K3 : confirmation après expiration → la commande passe en CANCELLED/RESERVATION_EXPIRED, le stock est rendu, ces écritures sont **validées en base**, puis 409 RESERVATION_EXPIRED. Une exception levée dans la méthode `@Transactional` annulerait tout : structure le service pour que le commit ait lieu (ex. le service transactionnel retourne un résultat et l'exception est levée hors transaction, ou autre moyen explicite — pas de `noRollbackFor` caché sans le justifier). Test : après le 409, GET montre CANCELLED et le stock en base est rendu.
- Relance sur commande expirée → toujours 409 RESERVATION_EXPIRED, stock non rendu deux fois. CONFIRMED ou CANCELLED/CUSTOMER_REQUEST → 409 INVALID_ORDER_STATUS avec `orderId` et `currentStatus` (Q12).
- K5 : `reservationExpiresAt` devient `Instant?` (null une fois confirmée, conservée si annulée, Q11) ; ajouter `cancellationReason` au contrat C10 (null sauf annulée) ; champs nuls toujours présents (Q13) ; met à jour les tests existants (CTT-9/15/16) qui comparent le JSON.
- K6 : `catalog.StockService.release(...)` public, `@Transactional(propagation = MANDATORY)`, lignes par `productId` croissant, incrément atomique ; le module order ne touche ni entité ni repository de catalog.
- K7 : `@Version` existant ; `ObjectOptimisticLockingFailureException` → 409 CONCURRENT_MODIFICATION ; la libération du stock est dans la même transaction que la mise à jour de la commande. Tests : CA13-CA15 au niveau HTTP avec deux threads (codes tolérés selon Q15), plus un test strict à deux transactions entrelacées (ordre forcé, ex. via TransactionTemplate et latch) prouvant CONCURRENT_MODIFICATION et un stock rendu une seule fois. Pas d'interblocage (CA15).
- CA6 et CA8 : commandes préparées en base dans le test (pas d'API d'annulation encore).
- Aucune migration (le schéma V3 a déjà `cancellation_reason` et `reservation_expires_at` nullable). Pas de N+1 sur la confirmation.
- Collection Postman `docs/postman/order-management.postman_collection.json` : dossier « CTT-10 - Confirmation » : 200 nominal (sur la commande créée par la requête 201 de CTT-9, variable `orderId`), 409 INVALID_ORDER_STATUS (reconfirmation), 404, 400 ; 409 RESERVATION_EXPIRED n'est pas rejouable sans attendre 15 min : documente-le dans la description de la requête plutôt que de l'ajouter comme appel. JSON valide, ajouts seuls (sauf assertions du contrat à étendre).
- `./gradlew clean build` vert avec JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home.

Termine par ## Rapport au lead (10 lignes max) : fichiers, traces rouge→vert principales, nombre de tests, choix à valider.


**Agent** · 2026-12-15 20:52 UTC

Je commence par lire la story, les décisions et le code existant.


**Agent** · 2026-12-15 20:52 UTC

> *Outil `Bash`* : Read story and list source files


**Agent** · 2026-12-15 20:52 UTC

> *Outil `Read`* : <transcripts>


**Agent** · 2026-12-15 20:52 UTC

> *Outil `Bash`* : Extract relevant decisions


**Agent** · 2026-12-15 20:52 UTC

Lecture du code principal.


**Agent** · 2026-12-15 20:52 UTC

> *Outil `Bash`* : Dump main source files


**Agent** · 2026-12-15 20:53 UTC

> *Outil `Read`* : <transcripts>


**Agent** · 2026-12-15 20:53 UTC

Now the tests.


**Agent** · 2026-12-15 20:53 UTC

> *Outil `Bash`* : Dump test support and key tests


**Agent** · 2026-12-15 20:53 UTC

> *Outil `Bash`* : Inspect tests, config and build


**Agent** · 2026-12-15 20:55 UTC

> *Outil `Bash`* : Inspect strict JSON tests and Postman collection


**Agent** · 2026-12-15 20:55 UTC

Je commence par le domaine : tests de `Order.confirm(now)` d'abord.


**Agent** · 2026-12-15 20:55 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/entity/OrderTest.kt


**Agent** · 2026-12-15 20:55 UTC

> *Outil `Bash`* : Run OrderTest expecting failure


**Agent** · 2026-12-15 20:55 UTC

Rouge (compilation). J'ajoute les types avec une implémentation vide pour obtenir un rouge sur les assertions.


**Agent** · 2026-12-15 20:56 UTC

> *Outil `Bash`* : Create CancellationReason and ConfirmationResult


**Agent** · 2026-12-15 20:56 UTC

Maintenant l'entité, avec un `confirm` volontairement incomplet (stub).


**Agent** · 2026-12-15 20:56 UTC

> *Outil `Bash`* : Add Order fields with stub confirm and run test


**Agent** · 2026-12-15 20:56 UTC

Le DTO doit accepter `Instant?` pour compiler ; `cancellationReason` y sera ajouté plus tard, avec son test.


**Agent** · 2026-12-15 20:56 UTC

> *Outil `Bash`* : Make DTO deadline nullable and rerun


**Agent** · 2026-12-15 20:56 UTC

Rouge sur les assertions (11 échecs). Implémentation réelle de la transition.


**Agent** · 2026-12-15 20:56 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-15 20:56 UTC

> *Outil `Bash`* : Rerun OrderTest


**Agent** · 2026-12-15 20:57 UTC

Vert. Petit nettoyage du test (import de `ChronoUnit`).


**Agent** · 2026-12-15 20:57 UTC

> *Outil `Bash`* : Use ChronoUnit import in test


**Agent** · 2026-12-15 20:57 UTC

Étape 2 : `StockService.release`. Tests d'abord.


**Agent** · 2026-12-15 20:57 UTC

> *Outil `Bash`* : Write StockService release tests with stub and run


**Agent** · 2026-12-15 20:57 UTC

Rouge (2 échecs). Implémentation : requête d'incrément atomique et `release`.


**Agent** · 2026-12-15 20:57 UTC

> *Outil `Bash`* : Implement release and rerun


**Agent** · 2026-12-15 20:58 UTC

Étape 3 : extension du contrat C10 (K5). Je mets d'abord à jour les tests existants qui figent le JSON.


**Agent** · 2026-12-15 20:58 UTC

> *Outil `Bash`* : Update strict JSON tests for new contract


**Agent** · 2026-12-15 20:58 UTC

> *Outil `Bash`* : Fix string literal and run contract tests


**Agent** · 2026-12-15 20:58 UTC

> *Outil `Bash`* : Add cancellationReason to DTO and rerun


**Agent** · 2026-12-15 20:59 UTC

Étape 4 : l'endpoint. J'écris d'abord les tests HTTP (CA1-CA12) et les helpers de données de test pour CA6/CA8.


**Agent** · 2026-12-15 20:59 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/TestData.kt


**Agent** · 2026-12-15 21:00 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-15 21:00 UTC

> *Outil `Bash`* : Run confirm API tests expecting failures


**Agent** · 2026-12-15 21:01 UTC

> *Outil `Bash`* : Show failure messages


**Agent** · 2026-12-15 21:01 UTC

Rouge : `expected: 409 but was: 404` (route absente). J'implémente les exceptions, le service et le contrôleur.


**Agent** · 2026-12-15 21:01 UTC

> *Outil `Bash`* : Create the three business exceptions


**Agent** · 2026-12-15 21:01 UTC

Le service : transaction programmatique explicite, exceptions levées après le commit.


**Agent** · 2026-12-15 21:01 UTC

> *Outil `Bash`* : Implement service and controller, rerun tests


**Agent** · 2026-12-15 21:01 UTC

Tout est vert. Je vérifie que le piège K3 est bien couvert : mutation temporaire qui lève l'exception dans la transaction.


**Agent** · 2026-12-15 21:02 UTC

> *Outil `Bash`* : Mutation test of K3 trap, then restore


**Agent** · 2026-12-15 21:02 UTC

La mutation fait échouer CA3/CA4/CA12 (`expected: "CANCELLED" but was: "PENDING"`) ; code restauré. Petit renommage, puis tests de concurrence.


**Agent** · 2026-12-15 21:02 UTC

> *Outil `Bash`* : Rename destructured variable


**Agent** · 2026-12-15 21:03 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderConcurrencyTest.kt


**Agent** · 2026-12-15 21:03 UTC

> *Outil `Bash`* : Run concurrency tests


**Agent** · 2026-12-15 21:03 UTC

> *Outil `Bash`* : Fix lateinit and rerun concurrency tests


**Agent** · 2026-12-15 21:03 UTC

Vert du premier coup, car le `catch` et le `flush` existaient déjà. Pour obtenir la trace rouge, je mute le code : suppression du `catch`, puis du `flush`.


**Agent** · 2026-12-15 21:04 UTC

> *Outil `Bash`* : Run two mutations to show red on K7 tests


**Agent** · 2026-12-15 21:05 UTC

Les deux mutations sont détectées (12 puis 1 échec) ; code restauré. Maintenant la collection Postman.


**Agent** · 2026-12-15 21:05 UTC

> *Outil `Bash`* : Inspect Postman item structure


**Agent** · 2026-12-15 21:05 UTC

> *Outil `Bash`* : Check JSON round-trip formatting


**Agent** · 2026-12-15 21:05 UTC

> *Outil `Bash`* : Show formatting differences


**Agent** · 2026-12-15 21:05 UTC

Le fichier est formaté à la main : j'insère le texte directement pour garder un diff purement additif.


**Agent** · 2026-12-15 21:05 UTC

> *Outil `Bash`* : Show file tail and contract assertions


**Agent** · 2026-12-15 21:05 UTC

> *Outil `Bash`* : Append CTT-10 folder to Postman collection


**Agent** · 2026-12-15 21:06 UTC

> *Outil `Bash`* : Check deleted lines in Postman diff


**Agent** · 2026-12-15 21:06 UTC

Collection valide, ajouts seuls. Build complet.


**Agent** · 2026-12-15 21:06 UTC

> *Outil `Bash`* : Run clean build and count tests


**Agent** · 2026-12-15 21:06 UTC

> *Outil `Bash`* : Final git status


**Agent** · 2026-12-15 21:07 UTC

## Rapport au lead

1. **Fichiers** (dans `<projet>/`) :
   - code créé : `order/entity/{CancellationReason,ConfirmationResult}.kt` et `order/exception/{ReservationExpired,InvalidOrderStatus,ConcurrentOrderModification}Exception.kt` ;
   - code modifié : `Order.kt`, `OrderService.kt`, `OrderController.kt`, `OrderResponse.kt`, `catalog/StockService.kt`, `ProductRepository.kt` ;
   - tests : `ConfirmOrderApiTest.kt` et `ConfirmOrderConcurrencyTest.kt` créés ; `OrderTest`, `StockServiceTest`, `CreateOrderApiTest`, `GetOrderApiTest` et `support/TestData.kt` modifiés ;
   - Postman : dossier « CTT-10 - Confirmation » ajouté (diff 139+/0-).
2. **K3** : `confirmOrder` n'est pas `@Transactional`. Il exécute la transaction avec `TransactionTemplate`, et `Order.confirm(now)` renvoie un résultat au lieu de lever une exception. Les exceptions ne sont levées qu'après le commit. L'ordre dans la transaction est : flush de l'UPDATE versionné de la commande, puis `release` (verrou commande, puis produits par id croissant). Aucun `noRollbackFor`.
3. **Rouge → vert du domaine** : 11 échecs sur `OrderTest`, puis vert. Pour `release` : 2 échecs, puis vert. Pour le contrat K5 : 2 échecs (`CreateOrder`/`GetOrder`), puis vert. Pour les tests HTTP : 21/21 en échec (`expected: 409 but was: 404`), puis vert.
4. **Preuve par mutation de K3** : lever l'exception dans la transaction fait échouer CA3, CA4 et CA12 (`expected: "CANCELLED" but was: "PENDING"`).
5. **K7 : écart TDD à signaler**. Le `catch` et le `flush` existaient avant les tests de concurrence, qui sont donc passés au vert du premier coup. Pour obtenir le rouge, j'ai muté le code : sans `catch`, 12/17 échouent (500 et `ObjectOptimisticLockingFailureException`) ; sans `flush`, le test strict K7 échoue.
6. **Test strict K7** : une transaction de test lit la commande PENDING. Pendant ce temps, une première confirmation est validée sur un autre thread, puis le service, qui rejoint la transaction de test, perd sur `@Version`. Cas confirmé et cas expiré ; dans le cas expiré, le stock n'est rendu qu'une fois.
7. **Tests** : 537 au total, 0 échec. Une cinquantaine sont nouveaux : 21 HTTP, 17 de concurrence (dont des répétitions), 12 domaine, 4 stock.
8. **`./gradlew clean build`** : BUILD SUCCESSFUL (JDK 21), `ModularityTest` compris. Aucune migration ; la confirmation exécute exactement 2 requêtes SQL, que la commande ait 1 ou 20 lignes.
9. **À valider** :
   - `release(Map<Long, Int>)`, plutôt qu'un nouveau DTO ;
   - une requête 405 ajoutée à Postman au-delà de ta liste (la story §6 la prévoit) ;
   - le message de `INVALID_ORDER_STATUS` est propre à la confirmation (« cannot be confirmed ») : à généraliser pour CTT-11 ;
   - setters `protected set` (JPA) plutôt que `private`.
10. **Non fait** : la collection Postman n'a pas été rejouée contre l'application locale (Docker et appli non lancés par moi), c'est à faire en recette. Rien n'est commité.
