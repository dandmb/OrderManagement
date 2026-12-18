# Recette CTT-17 — expiration automatique des réservations (job planifié)

> Script d'origine non conservé ; la non-régression est couverte par `docs/recette/scripts/recette-v1.py` (recette v1, 2026-12-18).

Branche `feature/CTT-17-expiration-reservations`. Sources des attendus : story CTT-17 (CA1 à CA10, validée le 2026-12-16) et `docs/decisions.md` (C16b, C17, C18). Code source et PDF non lus.

## Méthode et limites

- Recette en boîte noire sur le jar déjà construit (`build/libs/order-management-0.0.1-SNAPSHOT.jar`, construit le 2026-12-16 à 03:04, contient `ReservationExpiryJob`), lancé sur le port 8081 (le port 8080 n'a pas été touché, aucun build relancé), base PostgreSQL locale existante. Le job n'a aucune API : observation par `GET /orders/{id}`, lecture SQL (statut, raison, échéance, `version`, stock) et journal de l'application.
- Deux lancements : `--orders.expiration.fixed-delay=PT5S` (tous les scénarios sauf CA10 par défaut), puis le jar sans option (délai par défaut). Jar arrêté à la fin (`pkill`, port 8081 libéré).
- **Horloge réelle** (pas de `MutableClock` sur le jar). Seule préparation de données : `UPDATE orders SET created_at = …, reservation_expires_at = …` sur des commandes créées par la recette via `POST /orders` (ids 203 à 693, 491 commandes). Deux formes : recul de `created_at` et de l'échéance d'une même durée ; et, pour la course job / confirmation (cas « Course »), recalage de l'échéance à `now() + 3 s + 0,1 s × k` avec `created_at` = échéance − 15 min (même couple de colonnes, pour obtenir des échéances étalées après la création). Aucune écriture de statut ni de stock en base.
- Un `GET` après vieillissement renvoie le `createdAt` vieilli : le `detail` de `RESERVATION_EXPIRED` est donc comparé à ce `createdAt` + 15 min.
- Scripts rejouables (répertoire de travail de session) : `/private/tmp/claude-501/s/214999009065/scratchpad/` : `common17.py`, `r17a.py` (CA1, CA2, CA3, CA6, logs), `r17b.py`, `r17c.py` et `r17d.py` (CA4), `r17e.py` et `r17f.py` (rafale), `r17g.py` (CA10). Journaux : `app17-5s.log`, `app17def.log`.
- Aucun code corrigé, aucun commit, aucun test écrit dans `src/test` (recette sur le jar), `./gradlew test` non lancé.

## Résultats par critère

| Critère | Requête / scénario | Attendu | Obtenu | Résultat |
|---|---|---|---|---|
| CA1 état | Client 2 PREMIUM `[p3 x2, p1 x1]` (ordre inversé), `created_at` reculé de 20 min, attente du passage, `GET /orders/203` | `CANCELLED` / `RESERVATION_EXPIRED`, `reservationExpiresAt` présent à `null`, `amount` et lignes inchangés | Annulée 0,5 s après le vieillissement ; `reservationExpiresAt` null (clé présente) ; `amount` 104.79 / 5.24 / 0.00 / 4.00 / 103.55 et lignes identiques à la création ; `version` 1 | OK |
| CA1 stock | Stock p1, p3 avant création / après création / après job | [418, 88] → [417, 86] → [418, 88] | Conforme (rendu exact, 2 produits) | OK |
| CA2 non touchée avant 15 min | Trois commandes : vieillie de 14 min, de 10 s, de 14 min 40 s ; observation 9 s (au moins un passage) | Inchangées (statut, échéance, `version` 0), stock inchangé | Identiques ; stock p1 = 412 attendu = 412 | OK |
| CA2 frontière 15 min (temps réel) | Commande vieillie de 14 min 40 s (échéance dans ~10 s), attente | Reste `PENDING` avant l'échéance, annulée après | Annulée 10,6 s après la mesure, échéance restante 9,98 s à ce moment : jamais avant l'échéance | OK (partiel : 14 min 59,999999 s / 15 min 0 s à la µs non vérifiables) |
| CA2 log | Journal pendant les périodes sans expiration (7 s au repos, 9 s avec commandes non expirées) puis pendant une expiration | Aucune ligne du job sans expiration ; ligne `INFO` avec une expiration | 0 ligne sans expiration ; 1 ligne `INFO` `Reservation expiry: 1 order(s) cancelled and their stock released` par passage utile | OK |
| CA3 | Client 1 : O1 confirmée, O2 annulée par l'API, O3 `PENDING`, toutes vieillies de 30 min, 2 passages ou plus | O1 `CONFIRMED` et O2 `CANCELLED` / `CUSTOMER_REQUEST` intactes (même `version`) ; O3 annulée `RESERVATION_EXPIRED` ; stock = base − 1 | O1 `CONFIRMED\|-\|-\|1`, O2 `CANCELLED\|CUSTOMER_REQUEST\|-\|1` avant et après ; O3 annulée ; stock 418 → 417 | OK |
| CA4 lot | 101 commandes `[p1 x1]` vieillies de 20 min en un seul `UPDATE`, suivi toutes les 50 à 100 ms | Premier passage 100 commandes (plus anciennes), deuxième passage 1, rien ensuite | Chronologie : 0 → 11 → 58 → 100 annulées (0,75 s), puis 101 à 5,9 s ; la commande restée `PENDING` à 100 est la plus récente (id 411 pour le lot 311 à 411) ; stock restitué exactement (417 → 417) ; 101 lignes `CANCELLED` / `RESERVATION_EXPIRED`, échéance null, `version` 1 | OK |
| CA4 log | Journal du lot | Une ligne par passage utile, rien au troisième passage | `100 order(s) …` (03:09:08.647) puis `1 order(s) …` (03:09:13.659) ; aucune autre ligne du job | OK |
| CA6 (a) confirmer | `POST /orders/203/confirm` après expiration par le job | 409 `RESERVATION_EXPIRED`, `orderId`, `detail` exact (`createdAt` + 15 min), `application/problem+json` | 409 ; `detail` = `Order 203 can no longer be confirmed: its stock reservation expired at 2026-12-16T02:02:47.173638Z.` (`createdAt` 01:47:47.173638Z + 15 min) | OK |
| CA6 (b) annuler | `POST /orders/203/cancel` | 409 `INVALID_ORDER_STATUS`, `currentStatus` `CANCELLED`, `detail` exact | `Order 203 is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.` | OK |
| CA6 inchangée | Base et stock après (a), (b) et deux passages supplémentaires | `CANCELLED\|RESERVATION_EXPIRED\|-\|1`, stock [418, 88] jamais plus | Identique | OK |
| CA10 délai réglable | `--orders.expiration.fixed-delay=PT5S` | Passages toutes les ~5 s | Lignes du job à 03:09:08.647 et 03:09:13.659 (5,01 s) ; état à 100 puis 101 espacés de ~5 s | OK |
| CA10 délai par défaut | Jar sans option : commande A vieillie, observation ; commande B vieillie juste après l'annulation de A | Passage toutes les ~60 s, chaque commande annulée en ≤ 70 s | A annulée après 39,5 s, B après 59,8 s ; lignes du job à 03:13:23.089 et 03:14:23.125 (écart 60,04 s) | OK |
| Rafale : commandes expirées | 20 commandes déjà vieillies de 20 min, confirmées en rafale (4,9 à 5,2 s, pendant l'activité du job), avec 120 autres confirmations en cours | 409 `RESERVATION_EXPIRED` (ou `CONCURRENT_MODIFICATION`), jamais 500 | 20 x 409 `RESERVATION_EXPIRED` ; les 20 restent `CANCELLED` / `RESERVATION_EXPIRED` | OK |
| Rafale : commandes non expirées | 20 commandes vieillies de 1 min (échéance dans 14 min) confirmées pendant les passages du job | 20 x 200, `CONFIRMED`, non touchées par le job | 20 x 200, 20 `CONFIRMED` | OK |
| Course job / confirmation | 120 commandes à échéances étalées sur 12 s, 2 `POST /confirm` par commande à ±0,5 s de l'échéance (240 appels), passages toutes les 5 s | Aucune 500 ; état final `CONFIRMED` ou `CANCELLED` / `RESERVATION_EXPIRED`, jamais `PENDING` ; un seul gagnant ; stock cohérent | 96 x 200, 96 x 409 `INVALID_ORDER_STATUS` (doublon sur commande déjà confirmée), 48 x 409 `RESERVATION_EXPIRED`, 0 x 500 ; 96 `CONFIRMED` (exactement un 200 chacune) et 24 `CANCELLED` / `RESERVATION_EXPIRED` ; stock 397 − 96 = 301 attendu = 301 ; 0 incohérence | OK |
| Journal d'erreurs | Journaux des deux lancements | Aucune ligne `ERROR` | 0 ligne `ERROR` (une `WARN` Hibernate Validator de démarrage sans rapport) | OK |
| CA5 erreur isolée | Nécessite une doublure de test qui fait échouer `StockService.release` | Non produisible sur le jar | Non exécuté : couvert par les tests automatisés (`ReservationExpiryJobTest`) | Non exécuté |
| CA7 deux passages simultanés | Nécessite deux appels directs de la méthode du job | Non produisible sur le jar (une seule instance, `fixedDelay`) | Non exécuté : couvert par `ReservationExpiryConcurrencyTest` | Non exécuté |
| CA8, CA9 entrelacés | Transactions entrelacées de façon déterministe, horloge pilotée | Non produisible en HTTP sur le jar | Non exécuté : couvert par les tests automatisés | Non exécuté |

## Bilan

Critères observables en boîte noire : CA1, CA2 (hors microseconde), CA3, CA4, CA6, CA10 et la course job / confirmation : **0 KO**. Un faux KO a eu lieu à la première exécution de `r17a.py` : le script comparait le `detail` à `createdAt` + 15 min lu **avant** vieillissement alors que l'application, correctement, utilise le `createdAt` vieilli ; rejoué avec le `createdAt` de `GET` (`r17b.py`) : OK. Un second faux KO (CA3, `GET` O1 et O2 « différents ») venait du même vieillissement de `created_at` après la prise de la référence ; les statuts, raisons, échéances, `version` et montants sont inchangés. Première version de la rafale (`r17e.py`) : échéances en réalité déjà passées (recalage mal calculé), donc aucune vraie course ; refaite avec `r17f.py` (voir méthode). CA5, CA7, CA8, CA9 : non exécutables sur le jar.

## Anomalies et observations

1. Aucune anomalie fonctionnelle.
2. Le message de log observé est `Reservation expiry: N order(s) cancelled and their stock released` (niveau `INFO`, logger `ReservationExpiryJob`, thread `scheduling-1`) ; le critère ne fixe pas le texte.
3. `CONCURRENT_MODIFICATION` n'a pas été observé dans la rafale : la confirmation refuse (`RESERVATION_EXPIRED`) toute commande dont l'échéance est passée sans rien écrire, donc la collision avec le job n'a lieu qu'à l'instant de l'échéance (cas CA8, entrelacement déterministe). Aucun état incohérent, aucune 500.
4. Non vérifiable en boîte noire (à couvrir par les tests automatisés avec `MutableClock` et doublures) : frontière 14 min 59,999999 s / 15 min pile à la microseconde (CA2, vérifiée seulement à la seconde près en temps réel), erreur isolée sur une commande avec libération en échec (CA5), deux passages simultanés (CA7), transactions entrelacées job / confirmation et job / annulation (CA8, CA9), interruption du passage sur panne de base (une seule ligne `ERROR`, reprise au passage suivant), désactivation du job dans le contexte de test et absence d'exécution automatique (CA10, première partie). Non testé non plus : annulation API concurrente au job sur commandes déjà expirées (CA9 en vrais threads).
5. Effets de bord sur la base locale : 491 commandes créées (ids 203 à 693) : 374 `CANCELLED`, 117 `CONFIRMED`, 0 `PENDING` ; stock du produit 1 : 418 → 301 (117 unités encore réservées par les commandes `CONFIRMED`), produits 2, 3, 4, 5 inchangés (88, 200, 50, 2). Les commandes `PENDING` laissées par la recette CTT-11 avaient déjà disparu avant le lancement (aucune commande `PENDING` en base au départ : aucune donnée de Dan expirée par le job).

## Rapport au lead

- Critères observables (CA1, CA2, CA3, CA4, CA6, CA10 + rafale) : 0 KO. CA5, CA7, CA8, CA9 : non exécutables sur le jar, couverts par les tests automatisés.
- Aucune anomalie fonctionnelle ; `detail`, `orderId`, `currentStatus`, `application/problem+json` conformes ; 0 ligne `ERROR` dans les journaux.
- Stock rendu exactement (CA1 : [418, 88] retrouvé ; CA4 : 101 commandes, stock identique) ; lot : 100 puis 1, la plus récente reste en attente.
- Délais : 5 s avec l'option, 60,04 s entre deux passages par défaut ; log `INFO` uniquement pour un passage utile.
- Rafale : 240 confirmations à ±0,5 s de l'échéance + 40 pendant le job : 0 x 500, un seul gagnant, stock 301 attendu = 301.
- Préparation de données : `created_at` et échéance recalés sur mes seules commandes (203 à 693) ; aucun statut ni stock écrit.
- Jar arrêté, port 8081 libéré ; `./gradlew test` non lancé (aucun test ajouté, build interdit).
- Rapport : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/recette/CTT-17-expiration-reservations.md`.
