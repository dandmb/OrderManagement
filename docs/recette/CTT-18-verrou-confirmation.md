# Recette CTT-18 — verrouillage pessimiste de la confirmation (POST /orders/{id}/confirm)

> Script d'origine non conservé ; la non-régression est couverte par `docs/recette/scripts/recette-v1.py` (recette v1, 2026-12-18).

Branche `feature/CTT-18-verrou-confirmation`. Sources des attendus : story CTT-18 (CA1 à CA6, validée le 2026-12-16) et `docs/decisions.md` (C18, C19). Code source (`src/main`) et PDF non lus.

## Méthode et limites

- Recette en boîte noire sur un jar reconstruit pour refléter le code actuel (`./gradlew bootJar -q`, sans tests), lancé sur le port 8081 avec `--orders.expiration.fixed-delay=PT5S` (le port 8080 n'a pas été touché), base PostgreSQL locale existante. Jar arrêté à la fin (`pkill`, port 8081 libéré).
- **Horloge réelle** (pas de `MutableClock` sur le jar). Seule préparation de données : commandes créées par `POST /orders` (ids 695 à 868, dont les 24 appels de la collection Postman) et `UPDATE orders SET created_at = …, reservation_expires_at = …` sur ces seules commandes (recul d'une même durée ; pour la course, échéance recalée à `now() + 3 s + 0,1 s × k` avec `created_at` = échéance − 15 min). Aucune écriture de statut, de `version` ni de stock. Lecture SQL (statut, raison, échéance, `version`, stock) et journal de l'application.
- Scripts rejouables : `/private/tmp/claude-501/s/214999009065/scratchpad/r18.py` (rafales), `r18c.py` (non concurrent), `coll18.json` (collection copiée avec le port 8081) rejouée par `replay_postman.py`. Journal : `/private/tmp/claude-501/s/214999009065/scratchpad/app18.log`.
- Aucun code corrigé, aucun commit, aucun test écrit dans `src/test` (recette sur le jar), `./gradlew test` non lancé.

## Résultats par critère

| Critère | Requête / scénario | Attendu | Obtenu | Résultat |
|---|---|---|---|---|
| CA1 rafale à 2 | 40 commandes ; 2 `POST /confirm` simultanés par commande (barrière de threads) | Toujours 200 + 409 `INVALID_ORDER_STATUS`, `orderId`, `currentStatus` `CONFIRMED`, `detail` `Order {id} is CONFIRMED: only a PENDING order can be confirmed.`, `application/problem+json`, 200 avec `reservationExpiresAt` `null`, commande finale `CONFIRMED` `version` 1 ; jamais `CONCURRENT_MODIFICATION` ni 500 | 40 x (200, 409) ; tous les 409 conformes ; `version` 1 ; 0 écart | OK |
| CA1 rafale à 4 | 10 commandes ; 4 `POST /confirm` simultanés | 1 x 200 + 3 x 409 `INVALID_ORDER_STATUS` exacts | 10 x (200, 409, 409, 409) ; 0 écart | OK |
| CA1 stock (A5) | Stock p1 avant / après 50 confirmations | Inchangé par les confirmations (base − 50) | 301 → 251 (création seule) | OK |
| CA3 course job / confirmation | 120 commandes à échéances étalées sur 12 s ; 3 confirmations par commande à ±0,5 s de l'échéance (360 appels) ; job toutes les 5 s | Un seul gagnant, `RESERVATION_EXPIRED` exact quand le job gagne, aucune 500, jamais `CONCURRENT_MODIFICATION` | 103 x 200, 206 x 409 `INVALID_ORDER_STATUS`, 51 x 409 `RESERVATION_EXPIRED`, 0 x 500, 0 `CONCURRENT_MODIFICATION` ; 103 `CONFIRMED`, 17 `CANCELLED` / `RESERVATION_EXPIRED`, 0 `PENDING` ; `detail` = `createdAt` + 15 min pour tous ; 0 commande avec 0 ou 2 x 200 | OK |
| CA3 / CA4 stock rendu une fois | Stock p1 après la course | 148 = 251 − 103 (17 commandes rendues une seule fois, jamais deux) | 148 | OK |
| CA5 (a) | Commande confirmée, puis reconfirmée | 200 `CONFIRMED`, `reservationExpiresAt` `null`, `amount` identique à la création, `cancellationReason` `null` ; 2e : 409 `INVALID_ORDER_STATUS`, `currentStatus` `CONFIRMED`, `detail` exact | Conforme (total 9.98) | OK |
| CA5 délai limite | Commande vieillie de 14 min 50 s, confirmée | 200 | 200 | OK (14 min 59,999999 s non vérifiable à la µs) |
| CA5 (b) | Commande vieillie de 15 min, confirmée avant le passage du job | 409 `RESERVATION_EXPIRED`, `orderId`, `detail` `… expired at {createdAt + 15 min}.`, rien écrit par la confirmation | 409 ; `detail` = `Order 867 can no longer be confirmed: its stock reservation expired at 2026-12-16T02:43:38.337838Z.` ; état avant et après : `PENDING`, `version` 0 | OK |
| CA5 (b) suite | Après un passage du job, reconfirmer | `CANCELLED` / `RESERVATION_EXPIRED`, `version` 1 ; confirmer → 409 `RESERVATION_EXPIRED` | Conforme | OK |
| CA5 (c) | `POST /orders/9223372036854775807/confirm` | 404 `ORDER_NOT_FOUND`, `orderId` | Conforme | OK |
| Entrées invalides | `/orders/abc/confirm`, `/orders/0/confirm` | 400 `VALIDATION_ERROR` | 400 `VALIDATION_ERROR` (les deux) | OK |
| Régression globale | Collection Postman rejouée (port 8081) | 24 appels conformes | 24 OK, 0 KO | OK |
| Journal | `app18.log` après toutes les rafales | Aucune ligne `ERROR` | 0 | OK |
| CA2 verrou tenu par une transaction tierce | Nécessite une transaction qui tient `FOR NO KEY UPDATE` pendant l'appel HTTP | Non produisible sur le jar sans écrire en base hors préparation autorisée | Non exécuté : test automatisé (ordre forcé) | Non exécuté |
| CA3 / CA4 ordre forcé | Job suspendu après verrouillage ; confirmation suspendue avant validation ; `SKIP LOCKED` sans log | Idem : entrelacement imposé impossible en HTTP | Non exécuté : tests automatisés ; la course en rafale (ci-dessus) n'en couvre que l'issue probabiliste | Non exécuté |
| CA6 coût SQL | 3 requêtes dont `for no key update`, sans jointure | Nécessite un compteur de requêtes (Hibernate statistics / proxy JDBC) | Non exécuté : test automatisé | Non exécuté |

## Bilan

Critères observables en boîte noire : CA1, CA5, régression Postman et course job / confirmation : **0 KO**. CA2, CA3 et CA4 en entrelacement déterministe, CA6 (comptage SQL) : non exécutables sur le jar, à garantir par les tests automatisés.

## Anomalies et observations

1. Aucune anomalie fonctionnelle : 0 x 500, 0 `CONCURRENT_MODIFICATION`, 0 ligne `ERROR`, stock exact (251 puis 148 attendus = obtenus).
2. Contrairement à CTT-17 (où le gagnant du doublon n'était pas déterministe), les rafales à 2 et 4 confirmations donnent toujours exactement un 200 et le reste en `INVALID_ORDER_STATUS` (50 rafales sur 50) : cohérent avec C19-V3.
3. Les refus `RESERVATION_EXPIRED` de la course peuvent venir soit d'une confirmation arrivée après l'échéance, soit d'une confirmation qui a attendu le job : l'attente effective du verrou n'est pas distinguable en HTTP.
4. À couvrir par les tests automatisés : ordre forcé CA2, CA3, CA4 (attente, relecture de l'état modifié, `SKIP LOCKED` sans log), frontière 14 min 59,999999 s / 15 min pile à la µs, `version` = v + 1 par scénario, comptage SQL (CA6 : 3 requêtes, 1 ou 2 lignes, `for no key update`, aucune requête de stock ni de client).
5. Effets de bord sur la base locale : ids 695 à 868 créés ; commandes `PENDING` laissées : aucune ; stock produit 1 : 301 → 144 (réservations des commandes `CONFIRMED`) ; produits 2, 3, 4, 5 inchangés (200, 88, 50, 2).

## Rapport au lead

- Boîte noire : CA1, CA5, Postman (24/24) et course job / confirmation : 0 KO ; CA2, CA3 et CA4 en ordre forcé et CA6 (SQL) non exécutables sur le jar (tests automatisés).
- 50 rafales (40 à 2 threads, 10 à 4) : toujours un 200 et des 409 `INVALID_ORDER_STATUS` exacts ; jamais `CONCURRENT_MODIFICATION` ni 500 ; `version` 1.
- Course avec job à 5 s : 360 confirmations, 103 x 200, 51 x `RESERVATION_EXPIRED` exact, 0 x 500 ; un seul gagnant par commande, stock 148 attendu = obtenu (rendu une seule fois).
- Non concurrent inchangé : 200, 409 confirmée, 409 expirée (rien écrit), 404, 400.
- Aucune anomalie ; préparation : commandes 695 à 868 et recul de `created_at` / échéance sur mes seules commandes. Jar arrêté, 8080 intact, `./gradlew test` non lancé.
