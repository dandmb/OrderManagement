# Recette CTT-19 — verrouillage pessimiste de l'annulation (POST /orders/{id}/cancel)

> Script d'origine non conservé ; la non-régression est couverte par `docs/recette/scripts/recette-v1.py` (recette v1, 2026-12-18).

Branche `feature/CTT-19-verrou-annulation`. Sources des attendus : story CTT-19 (CA1 à CA6, validée le 2026-12-16) et `docs/decisions.md` (C18, C20). Code source (`src/main`) et PDF non lus.

## Méthode et limites

- Recette en boîte noire sur le jar déjà construit depuis le code actuel, lancé sur le port 8081 avec `--orders.expiration.fixed-delay=PT5S` (le port 8080 n'a pas été touché), base PostgreSQL locale existante. Jar arrêté à la fin (`pkill`, port 8081 libéré).
- **Horloge réelle** (pas de `MutableClock` sur le jar). Seule préparation de données : commandes créées par `POST /orders` (ids 869 à 1544 environ, dont les 24 appels de la collection Postman) et `UPDATE orders SET created_at = …, reservation_expires_at = …` sur ces seules commandes (recul d'une même durée ; pour les courses, échéance recalée à `now() + 3 s + 0,1 s × k` puis `now() + 1 s`, avec `created_at` = échéance − 15 min ; pour la fenêtre de 24 h, `created_at` seul reculé sur des commandes déjà confirmées, pour que le job ne les prenne pas). Aucune écriture de statut, de `version` ni de stock.
- Incident de préparation (sans effet résiduel) : un premier lancement de la course 2 sur le produit 1 (stock 144) a créé 144 commandes `PENDING` avant de buter sur `INSUFFICIENT_STOCK` ; elles ont été annulées par l'API (`POST /cancel`), stock revenu à 144. Course 2 relancée sur le produit 2.
- Scripts rejouables : `/private/tmp/claude-501/s/214999009065/scratchpad/r19.py` (rafales A, B et course 1), `r19b.py` (course 2), `r19c.py` (non-régression), `coll19.json` (collection copiée avec le port 8081) rejouée par `replay_postman.py`. Journal : `/private/tmp/claude-501/s/214999009065/scratchpad/app19.log`.
- Aucun code corrigé, aucun commit, aucun test écrit dans `src/test` (recette sur le jar), `./gradlew test` non lancé.

## Résultats par critère

| Critère | Requête / scénario | Attendu | Obtenu | Résultat |
|---|---|---|---|---|
| CA1 rafale à 2 | 40 commandes ; 2 `POST /cancel` simultanés par commande (barrière de threads) | Toujours 200 + 409 `INVALID_ORDER_STATUS` (`orderId`, `currentStatus` `CANCELLED`, `detail` `Order {id} is CANCELLED: only a PENDING or CONFIRMED order can be cancelled.`, `application/problem+json`) ; 200 : `CANCELLED`, `CUSTOMER_REQUEST`, `reservationExpiresAt` `null`, montants de la création ; base `CANCELLED / CUSTOMER_REQUEST`, `version` 1 | 40 x (200, 409) ; tous conformes ; `version` 1 ; 0 écart | OK |
| CA1 rafale à 4 | 10 commandes ; 4 `POST /cancel` simultanés | 1 x 200 + 3 x 409 exacts | 10 x (200, 409, 409, 409) ; 0 écart | OK |
| CA1 stock rendu une fois | Stock produit 1 avant (144) / après 50 créations + 50 commandes annulées en double | 144 (jamais 144 + n) | 144 | OK |
| CA2 / CA3 rafale annulation et confirmation | 60 commandes ; `POST /cancel` et `POST /confirm` simultanés | Annulation toujours 200 (`CUSTOMER_REQUEST`, échéance `null`) ; soit confirmation 200 puis annulation (`version` 2), soit annulation puis confirmation 409 `INVALID_ORDER_STATUS` avec le message de confirmation `Order {id} is CANCELLED: only a PENDING order can be confirmed.` (`version` 1) ; jamais `CONCURRENT_MODIFICATION` ni 500 | 25 x confirmation puis annulation (200, 200, `version` 2) ; 35 x annulation puis confirmation (200, 409 exact, `version` 1) ; 0 écart | OK |
| CA2 / CA3 stock | Stock produit 1 après les 60 scénarios | 144 | 144 | OK |
| CA4 course 1 job / annulation | 120 commandes à échéances étalées sur 12 s ; 3 annulations par commande de −0,5 s à +4 s de l'échéance (360 appels) ; job toutes les 5 s | Seulement 200 et 409 `INVALID_ORDER_STATUS` ; par commande : un seul 200 si et seulement si `CUSTOMER_REQUEST`, sinon `RESERVATION_EXPIRED` ; `version` 1 ; échéance `null` | 119 x 200, 241 x 409 `INVALID_ORDER_STATUS` ; 119 `CUSTOMER_REQUEST`, 1 `RESERVATION_EXPIRED` ; 0 incohérence ; 0 écart de message | OK (le job ne gagne que rarement : voir course 2) |
| CA4 course 2 job / annulation | 150 commandes à échéance commune (`now() + 1 s`) ; 6 annulations par commande étalées au hasard sur 6 s, donc réparties de part et d'autre du passage du job | Idem | 69 x 200, 831 x 409 `INVALID_ORDER_STATUS` ; 69 `CUSTOMER_REQUEST`, 81 `RESERVATION_EXPIRED` ; un seul gagnant par commande, `version` 1, échéance `null` ; 0 écart de message ; 0 x 500, 0 `CONCURRENT_MODIFICATION` | OK |
| CA4 stock rendu une fois | Stock produit 1 (course 1) puis produit 2 (course 2) avant création et après la course | Identique à l'initial (144 ; 200) : chaque commande rendue exactement une fois, par le job ou par l'annulation | 144 ; 200 | OK |
| CA5 coût SQL 3 + n | Compteur de requêtes (lecture avec `for no key update`, sans jointure, UPDATE en dernier) | Nécessite un compteur SQL | Non exécuté : test automatisé | Non exécuté |
| CA6 filet `@Version` | Écriture périmée refusée | Nécessite deux transactions entrelacées | Non exécuté : test automatisé | Non exécuté |
| Ordre forcé CA1 à CA4 | Annulation / job / confirmation suspendus après verrouillage, observation de l'attente, `SKIP LOCKED` sans log | Entrelacement imposé impossible en HTTP | Non exécuté : tests automatisés ; les rafales ne couvrent que l'issue probabiliste | Non exécuté |
| Non-régression : nominal | `POST /cancel` sur PENDING | 200 `CANCELLED`, `CUSTOMER_REQUEST`, échéance `null`, `amount` identique à la création, stock rendu | Conforme (total 9.98), stock 144 | OK |
| Non-régression : CONFIRMED | Confirmée puis annulée | 200 `CUSTOMER_REQUEST`, `version` 2, stock rendu | Conforme | OK |
| Non-régression : fenêtre 24 h | Confirmée, `created_at` reculé de 23 h 59 min 50 s ; puis de 24 h | 200 ; puis 409 `CANCELLATION_WINDOW_EXPIRED`, `detail` `Order {id} can no longer be cancelled: the 24-hour cancellation window ended at {createdAt + 24 h}.`, rien écrit | 200 ; 409 conforme, état avant et après `CONFIRMED`, `version` 1 | OK (23 h 59 min 59,999999 s non vérifiable à la µs) |
| Non-régression : déjà annulée | Seconde annulation ; annulée puis vieillie de 25 h ; annulée par le job | 409 `INVALID_ORDER_STATUS` exact (statut vérifié avant la fenêtre) ; job : base `RESERVATION_EXPIRED`, `version` 1 | Conforme (3 cas) | OK |
| Non-régression : annuler puis confirmer | `POST /confirm` sur annulée | 409 `INVALID_ORDER_STATUS`, message de confirmation | Conforme | OK |
| Non-régression : 404 | `POST /orders/9223372036854775807/cancel` | 404 `ORDER_NOT_FOUND`, `orderId` | Conforme | OK |
| Non-régression : 400 | `/orders/abc/cancel`, `/orders/0/cancel`, `/orders/-1/cancel` | 400 `VALIDATION_ERROR` | 400 `VALIDATION_ERROR` (les trois) | OK |
| Régression globale | Collection Postman rejouée (port 8081) | 24 appels conformes | 24 OK, 0 KO | OK |
| Journal | `app19.log` après toutes les exécutions | Aucune ligne `ERROR`, aucun `CONCURRENT_MODIFICATION` | 0 `ERROR`, 0 `CONCURRENT` ; 3 `WARN` bénins (voir observations) | OK |

## Bilan

Critères observables en boîte noire (CA1 à CA4 en issue probabiliste, non-régression CTT-11, Postman) : **0 KO**. CA5 (comptage SQL), CA6 (`@Version`) et l'ordre forcé des CA1 à CA4 ne sont pas exécutables sur le jar : à garantir par les tests automatisés.

## Anomalies et observations

1. Aucune anomalie fonctionnelle : 0 x 500, 0 `CONCURRENT_MODIFICATION`, 0 ligne `ERROR`, stock exact après chaque série.
2. Les rafales à 2 et 4 annulations donnent toujours exactement un 200 (50 sur 50), conforme à C18 / C20-W2 ; la rafale annulation / confirmation produit bien les deux ordres (25 et 35), tous deux conformes.
3. Première exécution de ma course 2 : mon script attendait par erreur un stock de 264 (base + 120) au lieu de 144 ; erreur de mon script, pas du code, corrigée (le stock obtenu, 144, est le bon). Les résultats ci-dessus sont ceux des exécutions finales.
4. Les 3 lignes `WARN` du journal sont sans lien avec la story : avertissement de dépréciation de Hibernate Validator (`HV000271`, `@Valid` sur `List` du DTO `lines`, à la première validation) et 2 x `Request method 'GET' is not supported` produits par les appels Postman 405 voulus.
5. À couvrir par les tests automatisés : attente observée du second appelant (CA1 à CA3), job suspendu puis annulation bloquée (CA4a), `SKIP LOCKED` sans log ni erreur (CA4b), `version` v + 1 / v + 2 par scénario, comptage 3 + n (5 requêtes pour 2 produits, 4 pour 1) avec `for no key update`, UPDATE en dernier, sans jointure ni requête client (CA5), refus d'une écriture périmée (CA6), frontières 23 h 59 min 59,999999 s / 24 h à la µs.
6. Effets de bord sur la base locale : ids 869 à 1544 créés ; commandes `PENDING` laissées : aucune ; stock produit 1 : 144 → 142 (commande confirmée de 2 unités du test de la fenêtre de 24 h, refusée à l'annulation) ; produits 2 à 5 inchangés (200, 88, 50, 2).

## Rapport au lead

- Boîte noire : CA1 à CA4 (issue probabiliste), non-régression CTT-11 et Postman (24/24) : 0 KO ; CA5 (SQL 3 + n), CA6 (`@Version`) et ordre forcé non exécutables sur le jar (tests automatisés).
- 50 rafales de doublons (40 à 2, 10 à 4) : toujours un 200 + 409 `INVALID_ORDER_STATUS` exacts, `version` 1, stock rendu une fois ; 60 rafales annulation / confirmation : les deux ordres observés, tous conformes.
- Courses avec job à 5 s (270 commandes, 1 260 annulations, dont 82 commandes gagnées par le job) : un seul gagnant par commande, stock exact, 0 x 500, 0 `CONCURRENT_MODIFICATION`, 0 ligne `ERROR`.
- Aucune anomalie ; préparation : commandes 869 à 1544 et recul de `created_at` / échéance sur mes seules commandes. Jar arrêté, 8080 intact, `./gradlew test` non lancé.
