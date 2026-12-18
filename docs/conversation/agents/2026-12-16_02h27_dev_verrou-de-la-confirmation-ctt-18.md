# dev : Verrou de la confirmation CTT-18 (2026-12-16)


---

**Agent principal** · 2026-12-16 02:27 UTC

Implémente CTT-18 « Verrouillage pessimiste de la confirmation » en TDD (test rouge d'abord, trace l'échec) sur la branche feature/CTT-18-verrou-confirmation (déjà créée ; ne commite rien, ne change pas de branche). Sources : docs/stories/CTT-18-verrou-confirmation.md (CA1-CA6, validée), docs/decisions.md (C18, **C19**), CLAUDE.md. Ne lis pas le PDF. Code simple et lisible exigé par le lead.

- Dans `OrderRepository`, une méthode qui lit **la commande seule** avec `@Lock(PESSIMISTIC_WRITE)` (sans jointure, sans SKIP LOCKED : on attend), par exemple `findForUpdateById(id): Order?`. `OrderService.confirmOrder` l'utilise à la place de `findWithLinesById` ; les lignes sont chargées ensuite (paresseusement par `OrderResponse.from`, ou explicitement si c'est plus clair) : 3 requêtes pour une confirmation réussie (CA6), SQL vérifié dans un test (`for no key update` présent).
- Ne touche pas à l'annulation (CTT-19), ni au contrat, ni aux messages, ni à `@Version` et son gestionnaire.
- Tests : réécris CA13 et le test strict de `ConfirmOrderConcurrencyTest` (CTT-10) et CA8 de `ReservationExpiryConcurrencyTest` (CTT-17) selon CA1-CA4 de la nouvelle story : ordre forcé, un seul résultat attendu, plus de codes tolérés. Mets à jour le comptage SQL nominal de CTT-10 (2 → 3). Prouve le rouge : avec l'ancienne lecture non verrouillée, CA1/CA2 doivent échouer (CONCURRENT_MODIFICATION au lieu de INVALID_ORDER_STATUS).
- Attentes bornées dans les tests (timeouts), pas d'interblocage, nettoyage.
- Aucune migration ; Postman inchangé (vérifie seulement qu'il reste valide).
- `./gradlew clean build` vert (JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home).

## Rapport au lead (8 lignes max) : fichiers, nouvelle méthode du dépôt et `confirmOrder` cités, SQL de verrouillage généré, traces rouge→vert, nombre de tests.


**Agent** · 2026-12-16 02:27 UTC

> *Outil `Bash`* : Read story, decisions diff, list sources


**Agent** · 2026-12-16 02:27 UTC

> *Outil `Bash`* : Read repository, service, job, DTO


**Agent** · 2026-12-16 02:27 UTC

> *Outil `Bash`* : Read concurrency tests and SQL recorder


**Agent** · 2026-12-16 02:27 UTC

> *Outil `Bash`* : Inspect ConfirmOrderApiTest and TestData


**Agent** · 2026-12-16 02:27 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-16 02:27 UTC

> *Outil `Read`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt


**Agent** · 2026-12-16 02:28 UTC

> *Outil `Bash`* : Check README and Order entity


**Agent** · 2026-12-16 02:28 UTC

Je commence par les tests (rouge). Réécriture de `ConfirmOrderConcurrencyTest` : CA13 et K7 remplacés par CA1 et CA2 de CTT-18.


**Agent** · 2026-12-16 02:28 UTC

> *Outil `Bash`* : Rewrite CA13/K7 as CTT-18 CA1/CA2


**Agent** · 2026-12-16 02:29 UTC

Exécution contre le code actuel (non verrouillé) pour obtenir le rouge.


**Agent** · 2026-12-16 02:29 UTC

> *Outil `Bash`* : Run new CA1/CA2 tests (expect red)


**Agent** · 2026-12-16 02:30 UTC

> *Outil `Bash`* : Extract failure messages


**Agent** · 2026-12-16 02:30 UTC

Rouge attendu exactement. Ensuite CA3 et CA4 dans `ReservationExpiryConcurrencyTest`, qui remplacent CA8a et CA8b.


**Agent** · 2026-12-16 02:30 UTC

> *Outil `Bash`* : Rewrite CA8 as CTT-18 CA3/CA4, run (expect red)


**Agent** · 2026-12-16 02:31 UTC

Rouges conformes. Maintenant CA6 (texte SQL) et le comptage nominal (2 → 3) dans `ConfirmOrderApiTest`.


**Agent** · 2026-12-16 02:31 UTC

> *Outil `Bash`* : Add CA6 test and update count, run (expect red)


**Agent** · 2026-12-16 02:31 UTC

> *Outil `Bash`* : Implement locked read, run target tests


**Agent** · 2026-12-16 02:32 UTC

Tous verts. Je récupère le SQL de verrouillage réellement généré (println temporaire, retiré ensuite).


**Agent** · 2026-12-16 02:32 UTC

> *Outil `Bash`* : Capture generated locking SQL, restore test


**Agent** · 2026-12-16 02:32 UTC

Test restauré. Build complet, puis vérification de la collection Postman.


**Agent** · 2026-12-16 02:32 UTC

> *Outil `Bash`* : Clean build, count tests, validate Postman


**Agent** · 2026-12-16 02:33 UTC

Je supprime les appels sûrs (`?.`) inutiles signalés par le compilateur, puis je relance le build.


**Agent** · 2026-12-16 02:33 UTC

> *Outil `Bash`* : Remove unnecessary safe calls, rebuild


**Agent** · 2026-12-16 02:34 UTC

## Rapport au lead

1. **Fichiers modifiés** : `OrderRepository.kt` et `OrderService.kt` dans `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/` ; `ConfirmOrderApiTest.kt`, `ConfirmOrderConcurrencyTest.kt` et `ReservationExpiryConcurrencyTest.kt` dans `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/`. Pas de migration, Postman inchangé (le JSON reste valide). Annulation, `@Version` et messages non touchés.
2. **Code** : nouvelle méthode `@Lock(PESSIMISTIC_WRITE) @Query("SELECT o FROM Order o WHERE o.id = :id") fun findForUpdateById(id: Long): Order?`, sans jointure ni SKIP LOCKED. `confirmOrder` l'utilise à la place de `findWithLinesById`, et `OrderResponse.from` charge ensuite les lignes.
3. **SQL généré** : `select … from orders o1_0 where o1_0.id=? for no key update of o1_0`, puis `select … from order_line … where ol1_0.order_id=?`, puis `update orders … where id=? and version=?`. Cela fait 3 requêtes (CA6), et le comptage CTT-10 passe de 2 à 3.
4. **Rouge avec l'ancienne lecture** : CA1 et CA2 échouent avec `expected: "INVALID_ORDER_STATUS" but was: "CONCURRENT_MODIFICATION"`. CA3 échoue sur `Expecting code to raise a throwable` (la confirmation n'a pas attendu) et CA4 sur `ObjectOptimisticLockingFailureException … expected row count 1 but was 0`. CA6 échoue sur `Expected size: 3 but was: 2`. Tout est vert après le changement.
5. **Tests** : CA13 et K7 (CTT-10) sont remplacés par CA1 et CA2, CA8a et CA8b (CTT-17) par CA3 et CA4. L'ordre est imposé par une transaction englobante qui tient le verrou. « Bloquée » signifie que la confirmation n'est pas terminée après 500 ms d'attente ; toutes les autres attentes sont limitées à 10 s, et les exécuteurs et les données sont nettoyés. `./gradlew clean build` passe sans avertissement : 607 tests, 0 échec.
6. **À valider (1/2)** : dans CA1, la première confirmation passe par le service dans une transaction englobante, pas par HTTP, car on ne peut pas suspendre une requête HTTP avant sa validation sans point d'arrêt dans le code de l'application. Pour CA1 seul, j'ai aussi ajouté un `flush` : sans lui, l'ancien code ne donne pas exactement le rouge `CONCURRENT_MODIFICATION` demandé. CA4 n'en a pas, ce qui montre que le verrou vient bien de la lecture.
7. **À valider (2/2)** : le test K7, qui forçait le conflit de `@Version`, est supprimé (la story dit « non retesté ») ; le rendu HTTP du conflit reste couvert par `ApiExceptionHandlerTest`. Je n'ai pas écrit de nouveau test pour CA5 : ses cas sont déjà couverts par CA2, CA3, CA7 et CA9 de `ConfirmOrderApiTest`.
8. **Point ouvert** : il n'y a pas de `README.md` dans le dépôt, donc la limite V2 (pas de délai maximal d'attente du verrou) n'est notée nulle part pour l'instant.
