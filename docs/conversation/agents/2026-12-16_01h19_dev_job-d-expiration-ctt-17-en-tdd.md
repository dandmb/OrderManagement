# dev : Job d'expiration CTT-17 en TDD (2026-12-16)


---

**Agent principal** · 2026-12-16 01:19 UTC

Implémente CTT-17 « Expiration automatique des réservations » en TDD (test rouge d'abord, trace l'échec) sur la branche feature/CTT-17-expiration-reservations (déjà créée ; ne commite rien, ne change pas de branche). Sources : docs/stories/CTT-17-expiration-reservations.md (CA1-CA10, validée, lis la note en tête), docs/decisions.md (A6, A9, A13, C15, C16-L7, C16b, **C17**, **C18**), CLAUDE.md. Ne lis pas le PDF.

Le lead exige du code SIMPLE et COMPRÉHENSIBLE, sans abstraction inutile, sur le modèle de `Order.confirm`/`Order.cancel` et `OrderService`.

Périmètre : le job uniquement. NE modifie PAS la confirmation ni l'annulation (elles passeront en verrouillage pessimiste dans des tickets ultérieurs, C18).

Points imposés :
- `Order.expire(now)` : PENDING et `!now.isBefore(reservationExpiresAt)` → CANCELLED / RESERVATION_EXPIRED, `reservationExpiresAt` = null (C16b) ; tout autre cas → `IllegalStateException` (erreur de programmation).
- Job (module order, sous-paquet `service/` sauf raison argumentée) : `@Scheduled(fixedDelayString = "\${orders.expiration.fixed-delay:PT60S}")`, `@EnableScheduling` là où c'est le plus simple ; bean activé par `orders.expiration.enabled` (true par défaut, **false dans les tests**, ex. `src/test/resources/application.yaml` ou propriété de test existante — choisis le plus simple et explique).
- Passage : lire au plus 100 identifiants de commandes PENDING avec `reservationExpiresAt ≤ now`, plus anciennes échéances d'abord, sans verrou (l'index partiel V3 sert cette requête). Puis, pour chaque id, **dans sa propre transaction** (TransactionTemplate ou méthode @Transactional d'un autre bean, le plus lisible) : relire avec `FOR UPDATE SKIP LOCKED` en revérifiant PENDING et expirée ; si rien n'est renvoyé, passer ; sinon `order.expire(now)`, flush (commande verrouillée avant les produits, C16-L7), `stockService.release(lignes)`. PostgreSQL refuse FOR UPDATE sur un LEFT JOIN : verrouille la commande seule (ex. `@Lock(PESSIMISTIC_WRITE)` + hint `jakarta.persistence.lock.timeout = -2` pour SKIP LOCKED, ou requête native), puis charge les lignes ; vérifie le SQL réellement généré dans un test.
- Une exception sur une commande : log `ERROR` (id + cause), on continue avec les suivantes (Q18). Pas de mise à l'écart des commandes en échec (Q19).
- Log `info` en fin de passage seulement si au moins une commande a été expirée (nombre).
- Tests : CA1-CA10 en appelant directement la méthode du job avec `MutableClock` ; CA7 deux passages simultanés (deux threads) ; CA8/CA9 transactions entrelacées déterministes comme décrit dans la story (+ variante threads de CA9) ; vérification « stock rendu une seule fois » et absence d'interblocage ; test que le bean est absent quand `orders.expiration.enabled=false`. Ne casse pas les tests existants (le job ne doit jamais tourner en arrière-plan pendant les tests).
- Aucune migration. Pas de Postman (aucune API).
- `./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home).

Termine par ## Rapport au lead (10 lignes max) : fichiers, code du job et de `Order.expire` cités en entier, SQL de verrouillage réellement généré, traces rouge→vert principales, nombre de tests, choix à valider.


**Agent** · 2026-12-16 01:19 UTC

Je commence par lire la story, les décisions et le code existant.


**Agent** · 2026-12-16 01:19 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-17-expiration-reservations.md


**Agent** · 2026-12-16 01:19 UTC

> *Outil `Bash`* : List source files and build config


**Agent** · 2026-12-16 01:19 UTC

> *Outil `Bash`* : Locate relevant decision sections


**Agent** · 2026-12-16 01:19 UTC

> *Outil `Bash`* : Read A6/A9/A13/C15 and technical choices


**Agent** · 2026-12-16 01:19 UTC

> *Outil `Bash`* : Read order domain, service, repository, config


**Agent** · 2026-12-16 01:19 UTC

Now the existing tests (concurrency and support) to reuse their patterns.


**Agent** · 2026-12-16 01:19 UTC

> *Outil `Bash`* : Read test support and concurrency test


**Agent** · 2026-12-16 01:19 UTC

> *Outil `Bash`* : Read OrderTest and property usage


**Agent** · 2026-12-16 01:19 UTC

> *Outil `Bash`* : Read rest of OrderTest and confirm concurrency test


**Agent** · 2026-12-16 01:21 UTC

> *Outil `Bash`* : Inspect K7 test, null-check patterns, deps


**Agent** · 2026-12-16 01:21 UTC

> *Outil `Bash`* : Read CancelOrderApiTest header and helpers


**Agent** · 2026-12-16 01:21 UTC

Je commence le TDD par le domaine : tests de `Order.expire` (rouge attendu : méthode inexistante).


**Agent** · 2026-12-16 01:21 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/entity/OrderTest.kt


**Agent** · 2026-12-16 01:21 UTC

> *Outil `Bash`* : Run OrderTest expecting red


**Agent** · 2026-12-16 01:22 UTC

Rouge (compilation). J'ajoute un squelette vide pour obtenir aussi un rouge comportemental.


**Agent** · 2026-12-16 01:22 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 01:22 UTC

> *Outil `Bash`* : Run OrderTest with stub expecting red


**Agent** · 2026-12-16 01:22 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt


**Agent** · 2026-12-16 01:22 UTC

> *Outil `Bash`* : Run OrderTest expecting green


**Agent** · 2026-12-16 01:22 UTC

Vert. Refactorisation : le helper par réflexion `cancelledAsExpired` de `OrderTest` peut désormais passer par le domaine.


**Agent** · 2026-12-16 01:22 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/entity/OrderTest.kt


**Agent** · 2026-12-16 01:22 UTC

> *Outil `Bash`* : Rerun OrderTest after refactor


**Agent** · 2026-12-16 01:23 UTC

Domaine vert. Je passe au job : d'abord les tests CA1-CA6 + SQL généré (classe construite à la main, le bean étant désactivé en test).


**Agent** · 2026-12-16 01:23 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpiryJobTest.kt


**Agent** · 2026-12-16 01:23 UTC

Petite correction : `expired(orderId)` n'utilise pas l'id, je simplifie.


**Agent** · 2026-12-16 01:24 UTC

> *Outil `Bash`* : Simplify expired() helper calls


**Agent** · 2026-12-16 01:24 UTC

Squelette du job (compile, ne fait rien) pour obtenir le rouge comportemental.


**Agent** · 2026-12-16 01:24 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/ReservationExpiryJob.kt


**Agent** · 2026-12-16 01:24 UTC

> *Outil `Bash`* : Run job tests expecting red


**Agent** · 2026-12-16 01:24 UTC

> *Outil `Bash`* : Extract failure messages for red trace


**Agent** · 2026-12-16 01:24 UTC

Rouge comportemental pour les 7 tests. J'implémente les requêtes du repository puis le job.


**Agent** · 2026-12-16 01:24 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/repository/OrderRepository.kt


**Agent** · 2026-12-16 01:24 UTC

Simplification : la constante dans un companion d'interface est superflue, je mets la valeur en ligne avec un commentaire.


**Agent** · 2026-12-16 01:24 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/repository/OrderRepository.kt


**Agent** · 2026-12-16 01:24 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/repository/OrderRepository.kt


**Agent** · 2026-12-16 01:24 UTC

Le job (sans encore `@Scheduled`/condition, qui seront pilotés par leurs propres tests).


**Agent** · 2026-12-16 01:24 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/ReservationExpiryJob.kt


**Agent** · 2026-12-16 01:24 UTC

> *Outil `Bash`* : Run job tests and show failures and SQL


**Agent** · 2026-12-16 01:25 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpiryJobTest.kt


**Agent** · 2026-12-16 01:25 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpiryJobTest.kt


**Agent** · 2026-12-16 01:25 UTC

> *Outil `Bash`* : Rerun job tests


**Agent** · 2026-12-16 01:25 UTC

CA1-CA6 et SQL verts. Tests de concurrence maintenant (CA7, CA8, CA9 + variante threads).


**Agent** · 2026-12-16 01:26 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpiryConcurrencyTest.kt


**Agent** · 2026-12-16 01:26 UTC

> *Outil `Bash`* : Run concurrency tests


**Agent** · 2026-12-16 01:26 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpiryConcurrencyTest.kt


**Agent** · 2026-12-16 01:26 UTC

> *Outil `Bash`* : Rerun concurrency tests


**Agent** · 2026-12-16 01:27 UTC

> *Outil `Bash`* : Mutation: lock waits instead of SKIP LOCKED


**Agent** · 2026-12-16 01:27 UTC

Mutation 1 rouge (le passage attend le verrou → `TimeoutException` après 10 s). Mutation 2 : relecture verrouillée sans revérification du statut.


**Agent** · 2026-12-16 01:27 UTC

> *Outil `Bash`* : Mutation: no recheck in locked re-read


**Agent** · 2026-12-16 01:28 UTC

> *Outil `Bash`* : Mutation: no status recheck, valid query


**Agent** · 2026-12-16 01:29 UTC

Revert effectué, mutation 2 rouge comme attendu (`IllegalStateException` journalisée en CA7). Planification maintenant : tests d'abord.


**Agent** · 2026-12-16 01:29 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpirySchedulingTest.kt


**Agent** · 2026-12-16 01:29 UTC

> *Outil `Bash`* : Run scheduling tests expecting red


**Agent** · 2026-12-16 01:29 UTC

Rouge. J'annote le job (composant conditionnel + `@Scheduled`) et active la planification sur `Application`.


**Agent** · 2026-12-16 01:29 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/ReservationExpiryJob.kt


**Agent** · 2026-12-16 01:29 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/ReservationExpiryJob.kt


**Agent** · 2026-12-16 01:29 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/ReservationExpiryJob.kt


**Agent** · 2026-12-16 01:29 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/Application.kt


**Agent** · 2026-12-16 01:29 UTC

> *Outil `Bash`* : Run scheduling tests, expect disabled test red


**Agent** · 2026-12-16 01:30 UTC

> *Outil `Write`* : <projet>/src/test/resources/config/application.yaml


**Agent** · 2026-12-16 01:30 UTC

> *Outil `Bash`* : Run all job-related tests and modularity


**Agent** · 2026-12-16 01:30 UTC

Vert. Je documente les deux propriétés dans `application.yaml` (réglage sans toucher au code) et mets à jour le commentaire de `SqlStatementRecorder`, qui renvoyait explicitement à CTT-17.


**Agent** · 2026-12-16 01:30 UTC

> *Outil `Edit`* : <projet>/src/main/resources/application.yaml


**Agent** · 2026-12-16 01:30 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/support/SqlStatementRecorder.kt


**Agent** · 2026-12-16 01:31 UTC

> *Outil `Bash`* : Run full clean build and count tests


**Agent** · 2026-12-16 01:34 UTC

J'attends la fin du build.


**Agent** · 2026-12-16 01:34 UTC

> *Outil `Bash`* : Wait for build output


**Agent** · 2026-12-16 01:37 UTC

> *Outil `Bash`* : Inspect full-build failures


**Agent** · 2026-12-16 01:37 UTC

> *Outil `Bash`* : Find root cause of connection failure


**Agent** · 2026-12-16 01:37 UTC

> *Outil `Bash`* : Read prod profile test


**Agent** · 2026-12-16 01:37 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpirySchedulingTest.kt


**Agent** · 2026-12-16 01:37 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpirySchedulingTest.kt


**Agent** · 2026-12-16 01:37 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpirySchedulingTest.kt


**Agent** · 2026-12-16 01:37 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpirySchedulingTest.kt


**Agent** · 2026-12-16 01:37 UTC

> *Outil `Bash`* : Run all job tests in sequence


**Agent** · 2026-12-16 01:38 UTC

Vert. Build complet en arrière-plan.


**Agent** · 2026-12-16 01:38 UTC

> *Outil `Bash`* : Full clean build with test count


**Agent** · 2026-12-16 01:38 UTC

> *Outil `Bash`* : Wait for full build result


**Agent** · 2026-12-16 01:41 UTC

> *Outil `Read`* : <dossier temporaire>


**Agent** · 2026-12-16 01:41 UTC

> *Outil `Bash`* : Show working tree status


**Agent** · 2026-12-16 01:41 UTC

## Rapport au lead

CTT-17 est implémentée et `./gradlew clean build` passe : **609 tests, 0 échec**, dont 33 nouveaux. La confirmation et l'annulation ne sont pas modifiées. Aucune migration, pas de Postman.

**Code de `Order.expire`** (dans `Order.kt`) :
```kotlin
fun expire(now: Instant) {
    check(status == OrderStatus.PENDING) { "order $id is $status: only a PENDING order can expire" }
    val deadline = checkNotNull(reservationExpiresAt)
    check(!now.isBefore(deadline)) { "order $id cannot expire before its deadline $deadline" }
    status = OrderStatus.CANCELLED
    cancellationReason = CancellationReason.RESERVATION_EXPIRED
    reservationExpiresAt = null
}
```

**Code du job** (`order/service/ReservationExpiryJob.kt`, sans les imports et la KDoc) :
```kotlin
@Component
@ConditionalOnBooleanProperty(name = ["orders.expiration.enabled"], matchIfMissing = true)
class ReservationExpiryJob(
    private val orderRepository: OrderRepository,
    private val stockService: StockService,
    private val transactionTemplate: TransactionTemplate,
    private val clock: Clock,
) {
    @Scheduled(fixedDelayString = "\${orders.expiration.fixed-delay:PT60S}")
    fun expireReservations() {
        val now = Instant.now(clock)
        val orderIds = orderRepository.findExpiredPendingIds(now, Limit.of(BATCH_SIZE))
        var expiredCount = 0
        for (orderId in orderIds) {
            try {
                if (transactionTemplate.execute { expire(orderId, now) } == true) expiredCount++
            } catch (exception: RuntimeException) {
                logger.error("Reservation expiry: order {} could not be expired", orderId, exception)
            }
        }
        if (expiredCount > 0) logger.info("Reservation expiry: {} order(s) cancelled and their stock released", expiredCount)
    }

    private fun expire(orderId: Long, now: Instant): Boolean {
        val order = orderRepository.lockExpiredPending(orderId, now) ?: return false
        order.expire(now)
        // The order before the products (C16-L7): its versioned UPDATE is sent before the stock is touched.
        orderRepository.flush()
        stockService.release(order.lines.associate { it.productId to it.quantity })
        return true
    }

    private companion object {
        const val BATCH_SIZE = 100
        val logger = LoggerFactory.getLogger(ReservationExpiryJob::class.java)
    }
}
```

**SQL réellement généré**, vérifié mot pour mot par un test :
- Lecture des candidats, sans verrou : `select o1_0.id from orders o1_0 where o1_0.status='pending' and o1_0.reservation_expires_at<=? order by o1_0.reservation_expires_at,o1_0.id fetch first ? rows only`
- Relecture verrouillée, commande seule, sans jointure : `select o1_0.id,… from orders o1_0 where o1_0.id=? and o1_0.status='pending' and o1_0.reservation_expires_at<=? for no key update of o1_0 skip locked`
- Ensuite, dans cet ordre : `update orders … where id=? and version=?`, lecture de `order_line`, puis un `update product` par produit (id croissant).

1. **Fichiers créés** : `ReservationExpiryJob.kt`, `src/test/resources/config/application.yaml`, et trois classes de test dans `src/test/kotlin/com/carbookr/ordermanagement/order/` : `ReservationExpiryJobTest.kt`, `ReservationExpiryConcurrencyTest.kt`, `ReservationExpirySchedulingTest.kt`.
2. **Fichiers modifiés** : `Application.kt` (`@EnableScheduling`), `Order.kt`, `OrderRepository.kt` (2 requêtes), `application.yaml` (`orders.expiration.enabled` / `fixed-delay`), `OrderTest.kt` (son helper par réflexion passe maintenant par `expire`), commentaire de `SqlStatementRecorder.kt`.
3. **Rouge → vert, domaine** : `Unresolved reference 'expire'`, puis avec une méthode vide `46 tests completed, 9 failed`, puis vert.
4. **Rouge → vert, job** : avec un job vide, `7 tests completed, 7 failed` (`expected: "CANCELLED" but was: "PENDING"`, `expected: 10 but was: 8`), puis vert. Côté planification : `Expecting actual not to be null` (bean absent), puis `expected: null but was: ReservationExpiryJob@…` (bean présent malgré les tests), puis vert.
5. **Concurrence** : ces tests sont passés au vert d'emblée, le code existant déjà. J'ai donc obtenu le rouge par deux mutations temporaires, annulées ensuite :
   - sans `SKIP LOCKED`, CA8b et CA9b échouent (le passage attend le verrou, délai de 10 s dépassé) ;
   - sans revérification du statut, CA7 échoue 4 fois sur 5 (`IllegalStateException … is CANCELLED` journalisée).
6. **Désactivation en test** : `src/test/resources/config/application.yaml` s'ajoute à la configuration principale au lieu de la remplacer, ce que ferait un `application.yaml` de test. Les tests construisent le job eux-mêmes ; pour CA5, la panne vient d'une sous-classe de `StockService` qui échoue sur le produit B.
7. **Test « activé »** : j'avais d'abord mis `@DirtiesContext`, ce qui a fait échouer 7 tests du build complet, car fermer ce contexte arrête aussi le conteneur PostgreSQL partagé. Le test démarre désormais son propre contexte et le ferme, sans toucher au conteneur.
8. **À valider** : PostgreSQL reçoit `FOR NO KEY UPDATE` (choix d'Hibernate) et non `FOR UPDATE` comme écrit dans C17/C18. C'est suffisant : ce verrou bloque les UPDATE de la confirmation, de l'annulation et des autres passages. Sinon, il faut une requête native.
9. **À valider** : une seule heure de référence par passage ; premier passage dès le démarrage de l'application ; 409 de CA8a/CA9a vérifié au niveau du service, le rendu HTTP restant couvert par `ApiExceptionHandlerTest` (comme CTT-10/11).
10. **À valider** : je n'ai pas vérifié par `EXPLAIN` que l'index partiel V3 sert la requête. Le littéral `'pending'` dans le SQL devrait le permettre.


**Agent** · 2026-12-16 01:42 UTC

Cette notification concerne seulement la fin d'une attente (`sleep`) lancée pendant que le build tournait. Elle ne change rien au résultat déjà donné : `./gradlew clean build` passe, 609 tests, 0 échec.

Le rapport ci-dessus reste valable, avec les trois points à valider : le verrou `FOR NO KEY UPDATE` généré par Hibernate au lieu du `FOR UPDATE` écrit dans C17/C18, une seule heure de référence par passage avec un premier passage dès le démarrage, et l'index partiel V3 que je n'ai pas vérifié par `EXPLAIN`.
