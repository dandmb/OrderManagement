# reviewer : Revue CTT-18 verrou confirmation (2026-12-16)


---

**Agent principal** · 2026-12-16 02:36 UTC

Relis CTT-18 (verrouillage pessimiste de la confirmation) sur la branche feature/CTT-18-verrou-confirmation, non commitée (`git diff develop`). Sources : docs/decisions.md (C18, C19, section « Limites connues »), docs/stories/CTT-18-verrou-confirmation.md (CA1-CA6), CLAUDE.md. Code simple exigé par le lead. Ne modifie rien. Build revérifié : 607 tests, 0 échec ; Postman 24/24. Revue **courte**, centrée sur :

1. Conformité C19/CA1-CA6 ; annulation, contrat, messages, `@Version` non touchés.
2. Le verrou : `findForUpdateById` (`for no key update of o1_0`) puis chargement paresseux des lignes : correct avec `open-in-view=false` (lignes chargées dans la transaction) ? Interaction avec le job (`SKIP LOCKED`) et l'annulation encore optimiste (flush puis release) : aucun cycle, aucune régression ?
3. Tests : la première confirmation de CA1 passe par le service dans une transaction englobante avec un `flush` ajouté — légitime ou artifice qui affaiblit le test ? Suppression du test strict K7 (conflit `@Version`) : le filet `@Version` reste-t-il couvert quelque part ? CA5 sans nouveau test (couvert par l'existant) : acceptable ? Attente « bloquée = pas terminée après 500 ms » : fiable ?
4. Reste-t-il du code, des tests ou des commentaires devenus faux (mentions de tolérance Q15, de CONCURRENT_MODIFICATION attendu pour la confirmation, `findWithLinesById` encore utile ?).

Classe : bloquante / importante / mineure, fichier:ligne, correction proposée. ## Rapport au lead (8 lignes max).


**Agent** · 2026-12-16 02:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:36 UTC

## Revue CTT-18 (verrouillage de la confirmation)

Je n'ai pas relancé le build. Je me fonde sur vos chiffres (607 tests, Postman 24/24). Aucune remarque bloquante.

### 1. Conformité
- C19-V1, V3, V4 et V5 sont respectés.
  - Le contrat, les messages et `@Version` ne sont pas touchés. Le gestionnaire `CONCURRENT_MODIFICATION` est conservé.
  - `cancelOrder` est inchangé et utilise toujours `findWithLinesById`, puis `flush` et `release`.
  - Il n'y a aucune migration.
- CA1 à CA4 et CA6 ont chacun leur test. Les tests CA1 à CA3 vérifient la version v+1, le stock et le message exact.
- Le décompte de 3 requêtes et `for no key update` sont assertionnés (CA6), avec le même nombre pour 1 ou 20 lignes.

### 2. Le verrou
- **Chargement des lignes.** `confirmOrder` est `@Transactional` et `OrderResponse.from(order)` s'exécute dans la transaction. Le chargement paresseux des lignes est donc valide avec `open-in-view=false`. Il n'y a pas de N+1, car la collection se charge en une seule requête.
- **Relecture après attente.** Sous READ COMMITTED, le `SELECT … FOR NO KEY UPDATE` renvoie la ligne à jour après l'attente. La confirmation voit donc l'état modifié (CA2 et CA3).
- **Pas de cycle.** La confirmation ne prend que le verrou de la commande, jamais celui des produits. Le job fait `SKIP LOCKED` sur la commande, puis les produits. L'annulation lit sans verrou, puis `flush` de la commande, puis les produits.
  - Confirmation contre annulation : l'`UPDATE` de l'annulation attend la fin de la confirmation, puis échoue sur `@Version` et renvoie un 409 `CONCURRENT_MODIFICATION`. C'est le comportement attendu tant que CTT-19 n'a pas eu lieu, et il est couvert par `CancelOrderConcurrencyTest`.
  - Aucune régression pour le job.

### 3. Tests
- **CA1 avec `flush` et transaction englobante : légitime.**
  - Le `flush` reproduit l'état du Given de la story, avec la commande déjà `CONFIRMED` en base et la transaction non validée.
  - Le verrou vient bien de la lecture. CA4 le prouve sans `flush` (commentaire « nothing flushed »).
  - [Mineure] `ConfirmOrderConcurrencyTest.kt:~160` : le commentaire du `flush` pourrait préciser que le verrou existait déjà avant lui. Ce n'est pas un défaut.
- **Suppression de K7 : le filet `@Version` reste couvert.**
  - `CancelOrderConcurrencyTest` (autour de la ligne 153) force un conflit de version strict.
  - `ReservationExpiryConcurrencyTest` CA9a le fait aussi.
  - `ApiExceptionHandlerTest` couvre le rendu HTTP 409.
- **CA5 sans nouveau test : acceptable.** `ConfirmOrderApiTest` couvre déjà ces cas.
  - 14 min 59,999999 s : test CA2.
  - 15 min pile avec commande inchangée : test CA3.
  - Déjà confirmée : CA7.
  - Commande inconnue : CA9.
- **Attente de 500 ms.**
  - Le test ne peut pas donner un faux échec : une requête réellement bloquée ne se termine pas, et `assertBlocked` attend le timeout.
  - Le risque est un faux succès, si la requête est lente à démarrer (CI chargée, premier appel MockMvc) et n'a pas encore atteint le `SELECT` au bout de 500 ms. Le test passerait alors sans prouver l'attente.
  - [Importante, légère] `ConfirmOrderConcurrencyTest.kt:~145` et `ReservationExpiryConcurrencyTest.kt:~148` : le résultat final (409 avec le bon message) échoue quand même si le verrou manque, donc la conséquence est limitée.
  - Correction proposée si vous voulez de la robustesse : attendre que la session de l'autre thread soit en attente de verrou, via `pg_stat_activity` avec `wait_event_type = 'Lock'`, puis vérifier `isDone` à faux. Sinon, gardez 500 ms.

### 4. Restes devenus faux
- [Mineure] `ApiExceptionHandler.kt:39` : le commentaire cite « C15-K7 », or K7 (le test strict de confirmation) n'existe plus. Le remplacer par « A13, C16-L7 ».
- [Mineure] `docs/stories/CTT-10-confirmation-commande.md` : CA13 et Q15 (lignes 126-129, 156, 179 et 194) décrivent encore la tolérance `CONCURRENT_MODIFICATION`. La story CTT-18 dit qu'elle les remplace (C19-V4). Ajouter une mention « remplacé par CTT-18 CA1 ». Dans `decisions.md`, C15 (K7) devrait pointer vers C19.
- `findWithLinesById` reste utile : il sert à `cancelOrder` et à `OrderService.kt:59`.
- Le test `CA14` (deux confirmations de commandes expirées) reste valide.
- Les imports inutilisés ne sont pas confirmés. Je ne les ai pas vérifiés, `./gradlew build` vert suffit.

## Rapport au lead
- 0 bloquante, 1 importante (légère), 3 mineures.
- Le verrou est correct : lignes chargées dans la transaction, pas de cycle avec le job ni avec l'annulation encore optimiste.
- Les critères CA1 à CA6 sont couverts. Le `flush` de CA1 et l'absence de test pour CA5 sont acceptables.
- Importante : l'attente de 500 ms peut produire un faux succès sur une CI lente, sans faux échec. À durcir via `pg_stat_activity`, ou à accepter.
- Mineure : le commentaire `ApiExceptionHandler.kt:39` cite K7, qui n'existe plus.
- Mineure : CA13 et Q15 de la story CTT-10, et C15 (K7) dans `decisions.md`, décrivent une tolérance remplacée sans renvoi vers C19.
- Le filet `@Version` reste couvert par `CancelOrderConcurrencyTest`, CA9a et `ApiExceptionHandlerTest`.
