# reviewer : Revue CTT-17 job d'expiration (2026-12-16)


---

**Agent principal** · 2026-12-16 01:44 UTC

Relis CTT-17 (job d'expiration des réservations) sur la branche feature/CTT-17-expiration-reservations, non commitée (`git diff develop` + fichiers non suivis). Sources : docs/decisions.md (A9, A13, C15, C16-L7, C16b, C17, **C18**), docs/stories/CTT-17-expiration-reservations.md (CA1-CA10 + note en tête), CLAUDE.md. Le lead exige du code simple et compréhensible. Périmètre : le job seul ; la confirmation et l'annulation ne doivent PAS avoir changé (elles passeront en pessimiste plus tard). Applique ta grille en 12 points, sans rien modifier. Build revérifié : 609 tests, 0 échec ; `EXPLAIN` montre que l'index partiel V3 sert la requête des candidats.

Priorités :
1. Conformité C17/C18 et CA1-CA10 (une transaction par commande, revérification sous verrou, échéance null, lot de 100, log ERROR/INFO, job désactivé en test).
2. Verrouillage : Hibernate génère `FOR NO KEY UPDATE OF o1_0 SKIP LOCKED` au lieu de `FOR UPDATE` : suffisant face aux UPDATE de la confirmation, de l'annulation et d'un autre passage ? Effet sur les clés étrangères (order_line) ? Ordre commande puis produits respecté ? Aucun cycle avec création/confirmation/annulation.
3. Robustesse du passage : exception dans une transaction (rollback complet), `transactionTemplate.execute` qui renvoie null, une seule heure `now` pour tout le passage, premier passage au démarrage, comportement si la base est indisponible (le scheduler continue-t-il ?).
4. Désactivation en test via `src/test/resources/config/application.yaml` : fiable, lisible, sans effet sur la prod ? Test « bean activé » qui démarre son propre contexte : fiable, coût ?
5. Tests de concurrence : déterministes ? timeouts ? nettoyage ?
6. Simplicité : tout ce qui pourrait être retiré ou écrit plus simplement (ex. `check` dans `Order.expire`, compteur, helper de test par réflexion remplacé par `expire`).

Classe : bloquante / importante / mineure, fichier:ligne, correction proposée. ## Rapport au lead (10 lignes max).


**Agent** · 2026-12-16 01:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 01:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 01:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 01:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 01:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 01:45 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 01:45 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 01:46 UTC

Je n'ai trouvé aucune remarque bloquante. Je n'ai rien modifié. Je n'ai pas relancé le build : je m'appuie sur vos 609 tests au vert et sur votre `EXPLAIN`. Un seul point demande une action avant la fusion : aligner la documentation sur le `FOR NO KEY UPDATE` réel (remarque 1).

## 1. Conformité (C17, C18, CA1-CA10)
- **Une transaction par commande, revérification sous verrou, une seule `now`, lot de 100 (plus anciennes d'abord), échéance à null, log INFO seulement si au moins une commande traitée, log ERROR avec id et cause** : tout est conforme. Chaque point est couvert par un test (CA1 à CA6 dans `ReservationExpiryJobTest`).
- **Confirmation et annulation** : `OrderService` et `ApiExceptionHandler` ne sont pas dans le diff. Seul `Order.expire` est ajouté dans l'entité. Périmètre respecté.
- **Aucune règle cachée du PDF**.
- [Important] `OrderRepository.kt` (KDoc de `lockExpiredPending`), `docs/decisions.md` (C17 et C18) et la story (CA7 à CA9) parlent de `FOR UPDATE SKIP LOCKED`. Le SQL réel est `FOR NO KEY UPDATE OF o1_0 SKIP LOCKED`, comme le vérifie le test de SQL.
  - Scénario : un relecteur compare la décision au SQL et croit à un écart.
  - Suggestion : ajouter une ligne à C18 et au KDoc : « PESSIMISTIC_WRITE est traduit par `FOR NO KEY UPDATE` sous PostgreSQL ; même conflit avec les UPDATE non-clé et avec lui-même ».
  - Cette modification de `decisions.md` est à faire valider par Dan.

## 2. Verrouillage
- **Suffisance face aux autres écritures** : oui.
  - Un `UPDATE` de la confirmation ou de l'annulation ne touche aucune colonne d'un index unique. Il prend donc un verrou `FOR NO KEY UPDATE`, qui entre en conflit avec le verrou du job.
  - Deux passages du job entrent aussi en conflit, ce qui permet de sauter la commande.
  - Si l'`UPDATE` modifiait une colonne d'index unique, le verrou serait `FOR UPDATE`, qui est aussi en conflit.
- **Revérification** : le `WHERE` (statut et échéance) est réévalué par PostgreSQL après un verrou (mode READ COMMITTED). Une commande validée entre-temps par un autre, ou verrouillée par lui, est donc sautée proprement.
- **Clés étrangères** : `FOR NO KEY UPDATE` ne bloque pas le `FOR KEY SHARE` posé par un `INSERT` dans `order_line`. Aucun effet sur `order_line` : le job ne l'écrit pas, et ses lignes ne sont insérées qu'à la création.
- **Ordre des verrous** : commande, puis produits par id croissant (`release` trie). La création verrouille les produits par id croissant, puis insère une commande que personne d'autre ne peut encore voir. L'annulation fait `flush` de la commande avant `release`. La confirmation ne touche qu'à la commande. Je ne vois aucun cycle possible.
- [Mineur] `ReservationExpiryJob.kt:~50` — le `orderRepository.flush()` et son commentaire (« UPDATE sent before the stock is touched ») sont devenus inutiles.
  - Depuis C18, la commande est verrouillée dès sa lecture. L'ordre « commande puis produits » est donc acquis sans le `flush`.
  - Suggestion : supprimer le `flush` et le commentaire.
  - Contrepartie : l'`UPDATE` versionné part alors au commit. Cela reste sûr, car la commande est déjà verrouillée.
  - Les tests CA5, CA7 et CA9 devraient rester verts. Le test du SQL est à ajuster : 6 requêtes, dont l'`UPDATE` de la commande après les produits.

## 3. Robustesse
- **Exception dans une transaction** : `TransactionTemplate` fait le rollback complet, et l'exception est attrapée et journalisée. Le commit est bien dans le `try`. Conforme à CA5.
- **`execute` qui renvoie null** : géré par `== true`. Ce cas n'arrive jamais, car la lambda renvoie toujours un `Boolean`. Le code reste lisible.
- **Une seule `now`** : OK.
- **Premier passage au démarrage** : il y a un premier passage immédiat (pas de délai initial). C'est utile pour rattraper les commandes échues pendant un arrêt, et sans danger en multi-instance grâce à `SKIP LOCKED`.
- **Base indisponible** : une exception dans `@Scheduled` est journalisée par Spring, et la tâche répétée continue, donc le scheduler survit.
- [Mineur] `ReservationExpiryJob.kt:~35` — si la base tombe au milieu d'un lot, on obtient jusqu'à 100 traces ERROR en un passage. Acceptable pour la V1. Pas d'action, ou à mentionner dans le README avec Q19.
- [Mineur] `application.yaml` — pas de `spring.task.scheduling.shutdown.await-termination`. À l'arrêt, un passage en cours est interrompu. C'est sans risque : une transaction par commande, donc rollback. Optionnel.
- [Mineur] `ReservationExpiryJob.kt:~29` — le défaut `:PT60S` figure dans l'annotation et dans le yaml. Gardez une seule source. Si vous le retirez de l'annotation, une propriété absente fait échouer le démarrage, ce qui est cohérent avec le fail fast.

## 4. Désactivation en test
- **`src/test/resources/config/application.yaml`** : fiable et sans effet en production, car ce fichier n'existe que sur le classpath de test. `classpath:/config/` est prioritaire sur `classpath:/application.yaml`, et les deux sont chargés. Un `src/test/resources/application.yaml` aurait masqué celui de main : le choix est donc le bon. Le commentaire du fichier est clair, et le test `the job bean is absent…` garde ce comportement.
- **Test « bean activé »** : fonctionne, mais il démarre un contexte complet (quelques secondes) avec un vrai scheduler.
  - [Mineur] `ReservationExpiryEnabledTest` — ce contexte exécute un vrai passage immédiat sur la base partagée, avec l'horloge `MutableClock` à `DEFAULT_INSTANT`, puis se ferme aussitôt. Risque faible, car les tests sont séquentiels et nettoient leurs données. Mais un passage interrompu peut laisser du bruit dans les logs.
  - Suggestion : accepter le risque, ou ajouter plus tard `initial-delay` en propriété si le besoin se confirme (pas aujourd'hui, YAGNI).
  - Le filtre `toString().contains("expireReservations")` est un peu fragile, mais suffisant.
- [Mineur] `Application.kt` — `@EnableScheduling` sur la classe principale est aussi lu par les tests en tranche. Sans effet tant qu'aucun `@Scheduled` n'y est actif. Une classe `SchedulingConfig` n'est pas nécessaire (YAGNI).

## 5. Tests de concurrence
- **Déterminisme** : CA8a, CA8b, CA9a et CA9b forcent l'entrelacement par une transaction englobante dans le thread de test. Le job tourne sur un autre thread.
- **Timeouts** : chaque attente est bornée (10 s pour un passage, 30 s pour CA7 et CA9). Un interblocage ou une attente du job fait échouer le test sans le bloquer. En CA8b et CA9b, si le job attendait au lieu de sauter, le `get(10s)` échouerait : la preuve du `SKIP LOCKED` est bonne.
- **Nettoyage** : `executor.shutdownNow()` et `data.deleteCreated()` dans `tearDown`. Rien à corriger.
- **CA7 et CA9 répétés** : ils ne vérifient que des invariants (états finaux, stock rendu une seule fois, pas de log d'erreur). Ils ne sont donc pas instables.
- [Mineur] `ReservationExpiryJobTest` — le test du SQL (`hasSize(6)` et le texte exact `for no key update … skip locked`) est volontairement strict. Il protège N+1 et verrou, mais cassera à une montée de version de Hibernate. Accepté.
- **Doublure** `StockServiceFailingFor` : simple, avec `check` avant `super`. OK.
- **Réflexion remplacée par `expire`** dans `OrderTest` : fait, c'est mieux.

## 6. Simplicité
- [Mineur] `Order.kt` (`expire`) — trois gardes : statut, échéance non nulle, échéance atteinte. Elles reprennent la requête, mais J4 les demande (« autre cas = erreur de programmation »), et `OrderTest` les teste. À garder.
  - On peut condenser : `val deadline = reservationExpiresAt; check(status == PENDING && deadline != null && !now.isBefore(deadline))`. Gain faible, avec des messages d'erreur moins précis : pas indispensable.
- [Mineur] `Order.kt` — `expired()` (qui fabrique l'exception) et `expire(now)` ont des noms trop proches. Renommer l'ancien en `reservationExpiredException()` si vous touchez le fichier.
- **Compteur `expiredCount`** : nécessaire pour le log INFO conditionnel et CA2/CA4. À garder.
- [Mineur] `ReservationExpiryJob` — `TransactionTemplate` plutôt qu'un service `@Transactional` : le choix est valable et plus court qu'un second composant. Le compromis (`== true` pour le null possible) est lisible.
- **Hint `-2`** : la valeur est commentée et protégée par le test du SQL. C'est acceptable.

## Rapport au lead
- Revue CTT-17 : 0 bloquante, 1 importante, 10 mineures.
- Conformité C17, C18 et CA1-CA10 : OK. Confirmation et annulation inchangées.
- Verrouillage : `FOR NO KEY UPDATE SKIP LOCKED` suffit. Il est en conflit avec les `UPDATE` de la confirmation, de l'annulation et d'un autre passage, et ne gêne pas les clés étrangères de `order_line`. L'ordre commande puis produits est respecté, sans cycle possible.
- Robustesse : une `now` pour tout le passage, un rollback complet par commande, et le scheduler survit à une base indisponible.
- Désactivation en test : fiable et sans effet en production. Le test « bean activé » lance un vrai passage au démarrage (risque faible).
- Tests de concurrence : déterministes, attentes bornées, nettoyage correct.
- Important 1 : aligner `decisions.md` (C17, C18), le KDoc et la story sur `FOR NO KEY UPDATE` (validation de Dan).
- Mineur 1 : supprimer le `flush()` devenu inutile, avec son commentaire, et ajuster le test de SQL.
- Mineur 2 : une seule source pour le délai `PT60S`.
- Mineur 3 : renommer `expired()` en `reservationExpiredException()`.

Fichiers concernés :
- `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/ReservationExpiryJob.kt`
- `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/repository/OrderRepository.kt`
- `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/entity/Order.kt`
- `<projet>/src/test/resources/config/application.yaml`
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ReservationExpiryConcurrencyTest.kt`
