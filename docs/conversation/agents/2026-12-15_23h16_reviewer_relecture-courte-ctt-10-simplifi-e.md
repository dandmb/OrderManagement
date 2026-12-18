# reviewer : Relecture courte CTT-10 simplifiée (2026-12-15)


---

**Agent principal** · 2026-12-15 23:16 UTC

Relecture COURTE de CTT-10 simplifié (POST /orders/{id}/confirm), branche feature/CTT-10-confirmation-commande, non commitée (`git diff develop` + fichiers non suivis). Le lead a décidé de simplifier : lis docs/decisions.md C15 puis **C15b** (qui remplace K3, K6), et la story docs/stories/CTT-10-confirmation-commande.md (révision 2 : CA3-CA5, CA14 révisés, CA15 supprimé). Objectif du lead : simple, compréhensible, sans code inutile. Build revérifié : 527 tests, 0 échec ; Postman 18/18. Ne modifie rien.

Vérifie seulement :
1. Conformité à C15b et aux critères révisés (refus sans aucune écriture ; exceptions levées avant toute modification ; messages `detail` exacts de la section Révision 2 ; `orderId`/`currentStatus`).
2. Qu'il ne reste aucun résidu de l'ancienne mécanique (TransactionTemplate, ConfirmationResult, release, flush, logs, tests ou docs/commentaires obsolètes, imports morts), y compris dans la collection Postman et les KDoc.
3. Lisibilité de `Order.confirm` (le `when` à conditions est-il clair ? proposer plus simple si oui) et de `confirmOrder`.
4. Traduction globale de `ObjectOptimisticLockingFailureException` en 409 : correcte, sans effet de bord sur CTT-9/15/16 ; test strict K7 encore pertinent et fiable.
5. Le `savedId()` et l'id posé par réflexion dans OrderTest : acceptable ou plus simple possible ?

Classe : bloquante / importante / mineure, avec fichier:ligne. Pas de remarques de style hors de ces 5 points. ## Rapport au lead (8 lignes max).


**Agent** · 2026-12-15 23:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:16 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-10-confirmation-commande.md


**Agent** · 2026-12-15 23:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:17 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:18 UTC

## Relecture CTT-10 simplifié

Je n'ai lancé ni le build ni les tests. Je n'ai relu que le diff et les fichiers non suivis.

**1. Conformité à C15b et à la révision 2**
- Conforme sur le code.
  - `Order.confirm` lève avant toute modification, donc aucune écriture n'a lieu.
  - Le contrôleur ne gère aucune erreur.
  - Les trois `detail` sont identiques mot pour mot à la section Révision 2.
  - `orderId` et `currentStatus` sont présents.
  - `StockService.release` est bien absent.
- Les tests vérifient bien le refus sans écriture : CA3 contrôle le corps, la base, la `version` et le stock, et CA4/CA5 couvrent la relance.
- [Mineure] `docs/decisions.md:38` — C15 contient encore K3 et K6 et la note « hors transaction ». C15b dit qu'il les remplace, donc c'est acceptable, mais K7 y parle encore de « libération du stock dans la même transaction ». Ajoute « (K7 : sans libération) » ou barre ces mentions.

**2. Résidus de l'ancienne mécanique**
- Dans `src/main`, il ne reste aucun `TransactionTemplate`, `ConfirmationResult`, `release` ni `flush`, et aucun import mort. Le `flushAutomatically` de `ProductRepository` était déjà là avant cette story.
- [Important] `docs/recette/CTT-10-confirmation-commande.md:10,22,23,36,40` — le compte rendu de recette décrit l'ancien comportement : `CANCELLED` / `RESERVATION_EXPIRED`, « stock rendu », CA14 avec « stock rendu une fois ». Le lead le lira comme valide alors qu'il ne l'est plus. Il faut le rejouer ou le marquer obsolète avant de commiter.
- [Important] `docs/stories/CTT-10-confirmation-commande.md` — seule la section « Révision 2 » (l. 188-197) est à jour. Les passages d'origine contredisent la révision :
  - l'user story (l. 10) et le périmètre (l. 12) parlent de `StockService.release` ;
  - les lignes K3, K6 et K7 de la table §2 (l. 23, 26, 27) sont inchangées ;
  - dans les cas limites §5, les lignes l. 143, 145, 155 et 156 sont obsolètes (« annulée, stock rendu », CA15) ;
  - le Rapport au lead (l. 182) est inchangé.
  Une note en tête (« les CA3-CA5, CA14 et K3/K6 sont remplacés par la révision 2 ») suffit, ou bien réécris ces lignes.
- [Mineure] `ConfirmOrderApiTest.kt:222` — le nom du test CA6 dit « stock is not released again ». Le mot « released » est un reste du vocabulaire d'avant ; écris plutôt « stock is untouched ». Le KDoc (l. 30) dit « CA1 to CA12 » alors que le fichier couvre aussi Q14 et le test de requêtes SQL.
- [Mineure] `TestData.kt:64` — `cancelOrderAndReleaseStock` est une donnée de test pour CA6 et CA8, ce qui est légitime. Le KDoc cite CTT-17 et CTT-11, ce qui est correct.
- Postman : pas de résidu. La description (l. 399) décrit le nouveau comportement, et le 409 `RESERVATION_EXPIRED` n'est pas ajouté comme appel, avec la raison indiquée.

**3. Lisibilité**
- [Mineure] `Order.kt:100-109` — le `when` à conditions oblige à lire trois branches pour comprendre. La deuxième branche (`PENDING || RESERVATION_EXPIRED`) mélange deux cas. Elle dépend aussi de Q11 : si une future annulation efface l'échéance, `checkNotNull(deadline)` lève une `IllegalStateException`, donc une 500. Une version avec gardes est plus claire :
  ```kotlin
  fun confirm(now: Instant) {
      if (status != OrderStatus.PENDING) {
          throw if (cancellationReason == CancellationReason.RESERVATION_EXPIRED) expired()
                else InvalidOrderStatusException(savedId(), status)
      }
      if (!now.isBefore(checkNotNull(reservationExpiresAt))) throw expired()
      status = OrderStatus.CONFIRMED
      reservationExpiresAt = null
  }
  private fun expired() = ReservationExpiredException(savedId(), checkNotNull(reservationExpiresAt))
  ```
  Chaque refus est écrit une seule fois et l'ordre des vérifications se lit de haut en bas.
- `confirmOrder` (`OrderService.kt`) est minimal et clair : lire, `confirm`, répondre. Rien à changer.

**4. Traduction globale de `ObjectOptimisticLockingFailureException` en 409**
- Elle est correcte. Avec `open-in-view=false`, le commit se fait dans le proxy du service, donc l'exception remonte bien jusqu'au handler.
- Sans effet de bord sur CTT-9, 15 et 16 : seul `Order` porte `@Version`, la création n'y fait que des INSERT, et la lecture n'y fait aucune écriture.
- [Mineure] `ApiExceptionHandler.kt:46` — le message dit « The order » pour toute entité, alors que le handler est global. Aujourd'hui `Order` est la seule entité versionnée, donc c'est exact. Ajoute un commentaire, ou reprends le message si `Product` ou `Customer` reçoivent un `@Version`.
- Le test K7 est strict et fiable. L'entité lue reste en cache de session, le second `confirmOrder` rejoint la transaction englobante, et l'UPDATE versionné ne touche aucune ligne au commit. Il vérifie aussi la base : `CONFIRMED` et stock inchangé. Le handler est testé séparément dans `ApiExceptionHandlerTest`.
- Le test HTTP CA13 tolère `CONCURRENT_MODIFICATION` ou `INVALID_ORDER_STATUS`, ce qui est cohérent avec Q15.

**5. `savedId()` et l'id posé par réflexion**
- Acceptable. `checkNotNull(id)` échoue vite, l'entité reste sans setter public, et la réflexion reste dans les tests (`OrderTest.kt:93`).
- La seule alternative plus simple est de passer l'id aux exceptions au niveau du service, mais cela ferait rattraper et relancer les exceptions et serait moins lisible. Je garderais l'existant.
- [Mineure] `OrderTest.kt:93` — la réflexion vit dans `OrderTest`. Si CTT-11 en a besoin aussi, déplace-la dans un `TestData` ou un helper partagé.

## Rapport au lead
- Code conforme à C15b et à la révision 2 : refus sans écriture, messages exacts, `orderId` et `currentStatus` présents, aucun résidu technique (`TransactionTemplate`, `release`, `flush`) dans `src/main`, les tests ni Postman.
- Remarques : 0 bloquante, 2 importantes, 5 mineures.
- Important 1 : `docs/recette/CTT-10-confirmation-commande.md` décrit l'ancien comportement (annulation, stock rendu). À rejouer ou à marquer obsolète.
- Important 2 : la story (user story, tables §2 et §5, Rapport) contredit encore la révision 2 hors de la section dédiée. Ajoute une note de remplacement ou réécris ces lignes.
- Mineure principale : `Order.confirm` est plus lisible avec des gardes (proposition ci-dessus) et évite la dépendance cachée à Q11.
- Le 409 global sur `ObjectOptimisticLockingFailureException` est sans effet de bord sur CTT-9, 15 et 16. Le test K7 est strict et déterministe.
- `savedId()` et la réflexion en test sont acceptables.
