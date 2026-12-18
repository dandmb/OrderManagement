# reviewer : Revue CTT-19 verrou annulation (2026-12-16)


---

**Agent principal** · 2026-12-16 02:58 UTC

Relis CTT-19 (verrouillage pessimiste de l'annulation) sur la branche feature/CTT-19-verrou-annulation, non commitée (`git diff develop` + fichiers non suivis). Sources : docs/decisions.md (C18, C19, C20, « Limites connues »), docs/stories/CTT-19-verrou-annulation.md (CA1-CA6), CLAUDE.md. Code simple exigé. Ne modifie rien. Build revérifié : 595 tests, 0 échec ; Postman 24/24. Revue **courte** :

1. Conformité C20/CA1-CA6 ; contrat, messages, 24 h, `@Version` non touchés ; `flush` bien retiré.
2. Verrous : annulation (commande verrouillée à la lecture, puis stocks par id croissant, UPDATE de la commande au commit) contre création, confirmation, job, autre annulation : aucun cycle ? Lignes chargées dans la transaction ?
3. Tests : réécritures déterministes correctes ? CA6 (filet `@Version`) réellement probant ? Tests supprimés : couverture perdue ? CA3/CA4b verts d'emblée : est-ce une faiblesse (le verrou de l'ancien flush) ou acceptable ?
4. Restes devenus faux : commentaires, KDoc, story CTT-11 (CA8/CA9) et C16-L7 (mention du `flush`) sans renvoi vers C20 ; tout ce qui pourrait être simplifié maintenant que toutes les écritures verrouillent la commande à la lecture.

Classe : bloquante / importante / mineure, fichier:ligne, correction proposée. ## Rapport au lead (8 lignes max).


**Agent** · 2026-12-16 02:58 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:58 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:58 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:58 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:58 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:59 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:59 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:59 UTC

Conforme sur l'essentiel : aucun point bloquant. Il reste 1 point important et 5 mineurs. Je n'ai rien exécuté moi-même : je m'appuie sur ton build (595 tests, Postman 24/24) et sur la lecture du diff.

## 1. Conformité (C20, CA1 à CA6)
- `OrderService.kt:104-108` : `findForUpdateById` remplace `findWithLinesById`, et `flush()` est bien retiré. Le contrat, les messages, la fenêtre de 24 h, l'échéance `null` et `@Version` ne sont pas touchés.
- Le KDoc d'`ApiExceptionHandler` est mis à jour (C20-W5).
- CA5 est couvert : 5 requêtes pour 2 produits, 4 pour un produit. La lecture est sans jointure, avec `for no key update`. L'UPDATE de la commande vient en dernier, aucune requête ne touche le client, et les stocks finaux sont vérifiés.
- Aucun conflit avec `decisions.md`, et aucune règle cachée du PDF.

## 2. Verrous : aucun cycle
- **Annulation** : verrou commande à la lecture, puis stocks par id croissant (`release` trie). L'UPDATE de la commande au commit porte sur une ligne déjà verrouillée par la même transaction, donc il ne peut pas attendre.
- **Pourquoi l'UPDATE reste en dernier** : `incrementStock` n'a pas `flushAutomatically`, et la requête porte sur `Product`, sans chevauchement avec `Order`. CA5 le prouve.
- **Confirmation** : elle ne prend que la commande.
- **Job** : il prend la commande en `SKIP LOCKED`, puis les stocks. Il ne patiente donc jamais.
- **Création** : elle décrémente les stocks par id croissant, puis insère une commande nouvelle que personne ne peut verrouiller. L'insertion des lignes ne gêne pas `FOR NO KEY UPDATE`.
- **Lignes** : `order.lines` est lu dans la transaction (lazy), après le verrou. C'est correct et chiffré en 3 + n.
- Le seul ordre possible reste commande puis produits, sans cycle.

## 3. Tests
Les réécritures sont déterministes. Le verrou est tenu par une transaction englobante, l'autre côté tourne sur un autre thread, et toutes les attentes sont bornées (`assertBlocked` à 500 ms, `get(10 s)`).

**CA6 est probant.** T1 lit sans verrou, T2 confirme et valide, puis T1 écrit sur la version périmée. On obtient `ObjectOptimisticLockingFailureException`, la commande reste `CONFIRMED` en v+1, et le stock reste à 8.

**[Important] `CancelOrderConcurrencyTest.kt` (CA3, CA1, CA2) et `ReservationExpiryConcurrencyTest.kt` (CA4b) : le `orderRepository.flush()` manuel masque le verrou à la lecture.**
- Scénario : on retire `@Lock` de `findForUpdateById`, ou on rétablit l'ancienne lecture sans verrou. CA3 et CA4b restent verts, parce que le `flush` du test envoie l'UPDATE et que ce verrou d'écriture suffit à bloquer la confirmation ou le job.
- C'est exactement la faiblesse de l'ancien flush que tu soupçonnes. CA3 et CA4b sont verts d'emblée, et ce n'est pas acceptable en l'état : ils ne prouvent pas la règle C18, « le premier qui lit verrouille ».
- CA1 échouerait sans le verrou (409 `CONCURRENT_MODIFICATION`), donc il discrimine. Le `flush` y reste inutile.
- Correction : supprimer les `flush()` dans CA1, CA2, CA3 et CA4b. Sans eux, la commande n'est verrouillée que par la lecture, et CA3 comme CA4b échouent si le verrou saute.
- Le commentaire « only waiting for its commit » deviendrait « the order is locked by its read ».

**[Important] `ReservationExpiryConcurrencyTest.kt` : le test de charge CA9 est supprimé, et c'était le seul à valider C20-W4 en situation réelle.**
- Il lançait 20 commandes, un passage du job et des annulations simultanées. C'est aussi le seul test qui aurait détecté un interblocage entre commande et stocks. Le `RepeatedTest(5)` de CA8 (deux annulations) disparaît aussi.
- La couverture déterministe remplace bien la logique, mais plus rien ne vérifie qu'aucun chemin ne produit de conflit de version.
- Correction : garder un seul test de rafale, avec des assertions strictes. Chaque réponse doit être 200 ou `INVALID_ORDER_STATUS`, jamais `CONCURRENT_MODIFICATION`. Les logs ne doivent pas contenir « could not be expired », et le stock final doit être exact.
- Si tu veux rester strictement sur la story, note cette perte dans la section « Limites connues ».

## 4. Restes devenus faux ou simplifiables
- **[Mineur] `ProductRepository.kt:26-28`** : le KDoc de `incrementStock` dit « the caller flushes its own changes first (e.g. the cancelled order), so that the order is always locked before the products (C16-L7) ». C'est faux. Le verrou vient de la lecture, plus d'un flush. Proposition : « No automatic flush needed: the order is already locked by its read (C18, C20). »
- **[Mineur] `docs/stories/CTT-11-annulation-commande.md:30`** (C16-L7) et **`docs/decisions.md:40`** (C16-L7 : « UPDATE envoyé par `flush` avant `release` ») : aucun renvoi vers C20. Ajouter « remplacé par C20-W1 (verrou à la lecture, `flush` retiré) ». La seconde mention n'est pas dans le diff, c'est un reste à corriger.
- **[Mineur] `CTT-11` CA8 et CA9 (lignes 105-117) et tableau des cas limites (lignes 133-134)** : ils décrivent toujours « 409 `CONCURRENT_MODIFICATION` ou `INVALID_ORDER_STATUS` » et « 2 états cohérents ». Ajouter un renvoi « remplacés par CTT-19 CA1 à CA4 (C20-W3) ». Même chose pour CTT-17 CA9 si ce n'est pas déjà fait.
- **[Mineur] `docs/decisions.md` C18** : « d'ici là, elles restent en optimiste » reste une phrase d'historique. Ajouter « fait : CTT-18, CTT-19 ».
- **[Mineur] `OrderRepository.kt:15-18`** : `findWithLinesById` n'est plus utilisé que par la consultation (`OrderService.kt:59`). Il est donc légitime, sans suppression à faire.
- **Simplification** : toutes les écritures verrouillent la commande à la lecture, donc le gestionnaire du 409 et `@Version` restent comme filet seulement. C'est voulu (W4), il n'y a rien à retirer. Ne rien ajouter non plus : pas de timeout de verrou (C19-V2).

## Rapport au lead
- Aucune remarque bloquante, 2 importantes, 5 mineures.
- Le code de `cancelOrder` est conforme à C20 et sans cycle de verrous (commande à la lecture, puis stocks par id croissant, UPDATE de la commande en dernier). Le contrat est inchangé.
- Important 1 : les `flush()` manuels des tests CA1, CA2, CA3 et CA4b masquent le verrou à la lecture. CA3 et CA4b passeraient avec l'ancien code, donc il faut retirer ces `flush`.
- Important 2 : le test de rafale job/annulation est supprimé. À garder en un seul exemplaire avec des assertions strictes (jamais `CONCURRENT_MODIFICATION`), ou à signaler dans les limites.
- Mineur : KDoc de `ProductRepository.incrementStock` faux (`ProductRepository.kt:26-28`).
- Mineur : C16-L7 (stories et decisions) et CA8/CA9 de CTT-11 sans renvoi vers C20 ; la phrase « d'ici là, optimiste » de C18 à clore.
- CA6 est probant ; le comptage 3 + n et l'UPDATE en dernier sont prouvés par CA5.
