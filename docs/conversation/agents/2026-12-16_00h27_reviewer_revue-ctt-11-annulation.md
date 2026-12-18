# reviewer : Revue CTT-11 annulation (2026-12-16)


---

**Agent principal** · 2026-12-16 00:27 UTC

Relis CTT-11 (POST /orders/{id}/cancel) sur la branche feature/CTT-11-annulation-commande, non commitée (`git diff develop` + fichiers non suivis). Sources : docs/decisions.md (A5, A10, A13, C10, C13, C15b, C16, C16b), docs/stories/CTT-11-annulation-commande.md (CA1-CA9), CLAUDE.md. Le lead exige du code simple et compréhensible, sans abstraction inutile. Applique ta grille en 12 points, sans modifier quoi que ce soit. Build revérifié : 578 tests, 0 échec ; Postman 24/24 rejoué.

Priorités :
1. Conformité C16/C16b : vérifications avant toute modification ; statut avant fenêtre ; 24 h pile refusé ; PENDING échue acceptée ; échéance à null ; messages `detail` exacts ; `orderId`/`currentStatus`.
2. Transaction et stock : rollback complet si une étape échoue ; stock rendu une seule fois sous concurrence ; `release` MANDATORY, id croissant, incrément atomique ; frontière Modulith.
3. Ordre des verrous : le dev a retiré le flush automatique de `incrementStock` pour verrouiller les produits avant la commande (UPDATE commande au commit). Vérifie l'absence de cycle avec la création (produits croissants puis INSERT), la confirmation (commande seule) et le futur job CTT-17 (une commande par transaction, C15). Vérifie aussi qu'aucune lecture périmée ne peut résulter de l'absence de flush.
4. Modifications du code CTT-10 (message INVALID_ORDER_STATUS générique avec paramètre `allowed`, message RESERVATION_EXPIRED depuis createdAt + 15 min) : simples ? sans régression ?
5. Tests de concurrence : fiables ? Doublon CA8 (CTT-10) / CA7 (CTT-11) signalé par le dev : faut-il en garder un seul ?
6. Simplicité : tout ce qui pourrait être retiré ou écrit plus simplement.

Classe : bloquante / importante / mineure, fichier:ligne, correction proposée. ## Rapport au lead (10 lignes max).


**Agent** · 2026-12-16 00:27 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:27 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:27 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:27 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:29 UTC

## Revue CTT-11 (annulation), branche `feature/CTT-11-annulation-commande`

Je n'ai rien modifié. J'ai relu le diff des sources, les tests de concurrence et d'entité, et la story. Je n'ai pas relancé le build : je m'appuie sur vos chiffres (578 tests verts, Postman 24/24).

### Verdict par priorité

**1. Conformité C16 / C16b : conforme.**
- `Order.cancel` vérifie le statut avant la fenêtre. La fenêtre est `!now.isBefore(createdAt + 24h)`, donc 24 h pile est refusé.
- `createdAt` est la valeur tronquée à la microseconde, utilisée telle quelle. Les refus sont levés avant toute modification.
- Une PENDING échue est acceptée et reçoit `CUSTOMER_REQUEST`. L'échéance passe à `null` à toute annulation.
- Les messages et les propriétés `orderId` / `currentStatus` correspondent à la story. Les cas limites sont couverts dans `OrderTest` (micro/nanosecondes comprises).
- Le contrôleur est mince. Il n'y a pas de migration.

**2. Transaction et stock : conforme.**
- `release` est `MANDATORY`, trie par `toSortedMap()` et fait un incrément SQL atomique.
- Il y a une seule ligne par produit : A11 est garanti par la validation et par `uq_order_line_order_id_product_id`. `associate` ne perd donc pas de quantité.
- Si `release` échoue, la transaction est annulée et l'ordre en mémoire n'est pas persisté.
- Sous concurrence, la transaction perdante échoue sur `@Version` au commit et son incrément est annulé. Le stock n'est rendu qu'une fois. Les deux tests le prouvent.
- La frontière Modulith est respectée : seul `Map<Long, Int>` traverse entre les modules.

**3. Ordre des verrous : il y a un risque d'interblocage avec CTT-17 (remarque 1).**
- Aucun cycle avec la création : elle verrouille les produits par id croissant, puis fait un INSERT sur une nouvelle ligne de commande que personne d'autre ne peut verrouiller.
- Aucun cycle avec la confirmation : elle ne touche que la ligne de commande.
- Aucune lecture périmée due à l'absence de flush. Le service ne charge aucun produit en entité. Hibernate ne flushe sur un UPDATE JPQL que si les tables concernées sont modifiées en attente, donc `orders` n'est pas flushée avant `product`. Le test sur l'ordre des requêtes SQL le vérifie.

**4. Modifications CTT-10 : simples, sans régression.**
- `expired()` utilise `createdAt + RESERVATION_DURATION` (identique à l'ancienne échéance) et supprime un `checkNotNull`.
- Le paramètre `allowed` de `InvalidOrderStatusException` est une chaîne libre, mais reste simple. Les messages exacts sont testés.

### Remarques

1. **[Important] `ProductRepository.kt:27-31`, `OrderService.kt:cancelOrder`, décision C16-L7 : l'ordre « produits puis commande » créera un interblocage avec le job CTT-17.**
   - Le job prend `FOR UPDATE SKIP LOCKED` sur la commande, puis rend le stock des produits : commande puis produits.
   - Une annulation en cours a déjà incrémenté le produit P. Elle attend la ligne de la commande O au commit, que le job détient. Le job attend P, que l'annulation détient. PostgreSQL abandonne une des deux transactions avec l'erreur 40P01. Il n'y a pas d'handler dédié : probablement un 500 ou un échec du job.
   - Le commentaire de C15 (« pas d'interblocage avec une confirmation ») ne couvre pas ce cas.
   - Correction : inverser l'ordre. Dans `cancelOrder`, faire `orderRepository.flush()` après `order.cancel(...)` et avant `release`, pour prendre le verrou de la commande d'abord, puis ceux des produits par id croissant. Cet ordre est cohérent avec le job (CTT-17), la confirmation (commande seule) et la création (la nouvelle commande est invisible aux autres).
   - Avantages : le conflit de version échoue avant de toucher au stock, et l'annulation perdante n'attend plus les verrous des produits.
   - Il faudra aussi :
     - corriger le commentaire de `incrementStock` ;
     - corriger C16-L7 dans `decisions.md` ;
     - adapter le test SQL de `CancelOrderApiTest.kt` (~l.338-358), qui attend l'UPDATE de la commande en dernier, pour qu'il l'attende en premier.
   - Le coût en requêtes reste le même (2 + nombre de produits).

2. **[Mineur] `CancelOrderApiTest.kt:312-330` doublon avec `ConfirmOrderApiTest.kt:264-283` (CA7 / CA8).**
   - Les deux tests annulent par l'API puis confirment, avec les mêmes instants et les mêmes assertions de fond.
   - Gardez celui de `CancelOrderApiTest`, plus complet (compare le corps annulé et vérifie `orderId`). Supprimez le CA8 de `ConfirmOrderApiTest` ou réduisez-le à une référence.
   - Contre-argument : le CA8 de CTT-10 est le critère de cette story et doit rester lisible. Dans ce cas, gardez les deux mais commentez le doublon (ce qui est déjà fait).
   - Suggestion : garder un seul des deux, en acceptant que la couverture de CTT-10 pointe vers CTT-11.

3. **[Mineur] `OrderTest.kt:162-168` : la méthode `cancelledAsExpired` modifie des champs par réflexion.**
   - Ce n'est pas simple et c'est fragile au renommage.
   - Alternative : un petit helper de test qui passe par une sous-classe ou par `ReflectionTestUtils`. À défaut, gardez-la : elle n'est utilisée que pour simuler CTT-17.

4. **[Mineur] `StockServiceTest.kt` (test d'ordre par `cmin::text::int`) : le test est astucieux mais dépend de détails internes de PostgreSQL.**
   - Il est déterministe mais obscur. Le commentaire l'explique : à conserver, sans plus.

5. **[Mineur] `CancelOrderConcurrencyTest.kt` : les tests HTTP CA8 / CA9 sont fiables.**
   - Ils tolèrent l'entrelacement, utilisent un `CountDownLatch` et sont répétés 5 fois. Le cas strict est prouvé de façon déterministe.
   - Un détail : `Response.code` lit le JSON seulement pour les 409. `JsonPath.read` lèverait une exception sur un 500, ce qui fait aussi échouer le test, donc c'est acceptable.

### Simplicité

Rien d'important à retirer. `CancellationWindowExpiredException` et `release` sont les minimums nécessaires. Les constantes `CANCELLATION_WINDOW` et `RESERVATION_DURATION` évitent les nombres magiques. Pas de `!!`, pas de `data class` d'entité.

## Rapport au lead

- Conformité C16 / C16b : complète (statut avant fenêtre, 24 h pile refusé, PENDING échue acceptée, échéance `null`, messages exacts, propriétés). Aucune règle cachée du PDF.
- Transaction, stock et frontière Modulith : corrects (`MANDATORY`, id croissant, incrément atomique, rollback complet, stock rendu une seule fois).
- Modifications CTT-10 (`allowed`, `expired()` depuis `createdAt`) : simples, sans régression.
- 0 bloquante, 1 importante, 4 mineures.
- Importante : l'ordre produits puis commande provoquera un interblocage (40P01) avec le job CTT-17, qui verrouille la commande puis les produits. Faire un `flush()` de la commande avant `release`, corriger le commentaire de `incrementStock`, C16-L7 et le test SQL de `CancelOrderApiTest.kt`.
- Doublon CA8 (CTT-10) / CA7 (CTT-11) : n'en garder qu'un, de préférence celui de `CancelOrderApiTest`. Il peut aussi être conservé avec un commentaire.
- Tests de concurrence : fiables, avec une preuve déterministe du cas `CONCURRENT_MODIFICATION`.
- Fichiers principaux : `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt`, `.../catalog/repository/ProductRepository.kt`, `.../order/entity/Order.kt`.
