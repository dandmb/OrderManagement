# Recette CTT-10 — confirmation d'une commande (POST /orders/{id}/confirm), version simplifiée

> Script d'origine non conservé ; la non-régression est couverte par `docs/recette/scripts/recette-v1.py` (recette v1, 2026-12-18).

Branche `feature/CTT-10-confirmation-commande`. Sources des attendus : story CTT-10 (note de révision 2 et section « Révision 2 » : CA3 à CA5 et CA14 réécrits, CA15 supprimé, messages `detail` exacts) et `docs/decisions.md` (C13, C15, C15b, tableau des codes). Code source et PDF non lus. Cette recette remplace celle de la première version (libération du stock à l'expiration), devenue obsolète.

## Méthode et limites

- Recette en boîte noire par appels HTTP sur le jar construit (`build/libs/order-management-0.0.1-SNAPSHOT.jar`), lancé sur le port 8081 (le port 8080 n'a pas été touché, le jar n'a pas été reconstruit), base PostgreSQL locale existante, puis arrêté. Jar lancé avec `--logging.level.org.hibernate.SQL=DEBUG` (observation uniquement). Script rejouable : `/private/tmp/claude-501/s/214999009065/scratchpad/recette10b.py` (+ `ca3only.py`, voir note CA3). 60 contrôles exécutés, plus 6 contrôles de CA3 rejoués.
- Jeux de données : clients 1 (STANDARD) et 2 (PREMIUM), produits 1, 3 et 4, commandes créées par `POST /orders`.
- **Horloge réelle** : l'expiration est obtenue par `UPDATE orders SET created_at = created_at - 20 min, reservation_expires_at = reservation_expires_at - 20 min` (recul de 14, 15, 16, 20 ou 30 min selon le cas) sur les seules commandes créées par la recette. Commandes vieillies (ids) : 99, 100, 101, 102, 103, 104, 105, 106, 110, 112, 128 à 142, 143, 144. Deux commandes (ids 103 et 104) ont en plus été passées en base à `CANCELLED` (`RESERVATION_EXPIRED` / `CUSTOMER_REQUEST`) et le stock du produit 1 ajusté de +2 pour CA6 et CA8 (donnée de test, comme prévu par la story).
- Aucun code corrigé, aucun commit, aucun test `src/test` écrit pour cette recette.

## Résultats par critère

| Critère | Requête | Attendu | Obtenu | Résultat |
|---|---|---|---|---|
| CA1 nominal | `POST /orders` client 2 PREMIUM `[p3 x2, p1 x1]` puis `POST /orders/98/confirm` | 200 `application/json` ; `CONFIRMED` ; `reservationExpiresAt` et `cancellationReason` présents à `null` ; pas de `confirmedAt` ; montants, lignes (par `productId` croissant), `createdAt`, client identiques à la création | 200 ; `CONFIRMED` ; deux clés à `null` ; pas de `confirmedAt` ; amount (104.79 / 5.24 / 0.00 / 4.00 / 103.55), lignes [1, 3], `createdAt` identiques à la création | OK |
| CA1 stock | Stock produits 1 et 3 avant/après confirmation | Inchangé (ni rendu ni consommé) | [420, 54] avant et après | OK |
| CA1 relecture | `GET /orders/98` | Même texte JSON que la réponse de confirmation | Identique | OK |
| CA2 (partiel) | Commande vieillie de 14 min puis confirmée | 200 `CONFIRMED`, échéance null, stock inchangé | 200 `CONFIRMED`, null, stock inchangé | OK (partiel : 14 min 59,999999 s non vérifiable, horloge réelle) |
| CA3 refus sans écriture | Commandes 143 (recul 15 min, soit 15 min + quelques ms) et 144 (recul 16 min) : `POST /confirm` | 409 `RESERVATION_EXPIRED`, `application/problem+json`, `orderId`, `detail` exact « Order {id} can no longer be confirmed: its stock reservation expired at {échéance}. » | 409 `RESERVATION_EXPIRED` ; `orderId` exact ; `detail` strictement égal à l'attendu avec l'échéance lue par `GET` (ex. « …expired at 2026-12-15T23:32:26.256116Z. ») | OK |
| CA3 état après refus | `GET` avant/après + lecture en base + stock + logs SQL | `PENDING`, `cancellationReason` null, échéance inchangée, `version` inchangée (0), stock inchangé, `GET` identique, aucune écriture | Tout conforme pour 143 et 144 ; aucune instruction `update`/`insert`/`delete` dans les logs SQL pendant le refus | OK |
| CA4 deux produits | Client 1, `[p4 x2, p3 x3]` (stock 50→48 et 54→51), vieillie de 20 min, `POST /confirm` | 409 `RESERVATION_EXPIRED` + `orderId` + `detail` exact ; stocks inchangés ; `GET` : 200 `PENDING`, montants et lignes d'origine ; base inchangée ; présente telle quelle dans `GET /customers/1/orders` | Conforme : stocks [51, 48] avant et après ; `GET` identique octet pour octet à celui d'avant le refus ; base `PENDING\|-\|0` ; liste : `PENDING`, `cancellationReason` null | OK |
| CA5 relance | 2e et 3e `POST /confirm` sur la commande 102 | Même 409 `RESERVATION_EXPIRED` ; commande et stocks identiques à CA4 | 409 avec le même `detail` ; stocks, base et `GET` identiques | OK |
| CA6 (donnée de test) | Commande 103 passée en base à `CANCELLED` / `RESERVATION_EXPIRED`, stock rendu à la main ; `POST /confirm` (puis après vieillissement de 30 min) | 409 `RESERVATION_EXPIRED` citant l'échéance ; stock et commande inchangés | 409 `RESERVATION_EXPIRED`, `detail` conforme ; base `CANCELLED\|RESERVATION_EXPIRED\|0`, stock inchangé ; idem après vieillissement | OK (partiel : job CTT-17 absent, état fabriqué en base) |
| CA7 déjà confirmée | Commande 105 confirmée, puis `POST /confirm` (a) tout de suite, (b) après `created_at` -30 min | 409 `INVALID_ORDER_STATUS` (et non `RESERVATION_EXPIRED`), `orderId`, `currentStatus` `CONFIRMED`, `detail` exact « Order {id} is CONFIRMED: only a PENDING order can be confirmed. » ; état et stock inchangés | Conforme dans les deux cas ; commande `CONFIRMED`, échéance null, stock = avant - 1 | OK |
| CA8 (donnée de test) | Commande 104 passée en base à `CANCELLED` / `CUSTOMER_REQUEST` ; `POST /confirm` puis après vieillissement de 30 min | 409 `INVALID_ORDER_STATUS`, `currentStatus` `CANCELLED`, `detail` exact « Order {id} is CANCELLED: only a PENDING order can be confirmed. » ; rien ne change | Conforme dans les deux cas ; base `CANCELLED\|CUSTOMER_REQUEST\|0`, stock inchangé | OK (partiel : annulation client CTT-11 absente, état fabriqué en base) |
| CA9 identifiant invalide | `POST /orders/{abc, 1.5, 1e3, 0, -1, 9223372036854775808}/confirm` | 400 `VALIDATION_ERROR`, `errors` contient le champ `id` | 6 x 400, champ `id` (« must be an integer » ou « must be greater than 0 ») | OK |
| CA9 inexistant | `POST /orders/{9223372036854775807, 1000106}/confirm` | 404 `ORDER_NOT_FOUND`, `orderId` = id, `detail` citant l'id | 2 x 404, `orderId` exact, « Order {id} not found » | OK |
| CA9 intégrité | Commande PENDING et stock après ces 8 appels | Inchangés | `PENDING\|-\|0`, stock inchangé | OK |
| CA10 méthode / route | `GET` et `DELETE /orders/{id}/confirm` ; `POST /orders/{id}/confirmx` (commande échue) | 405 `METHOD_NOT_ALLOWED` x2 ; 404 `NOT_FOUND` ; aucune écriture | 405 x2 (« Method 'GET' is not supported. »), 404 `NOT_FOUND` ; commande échue relue `PENDING`, base et stock inchangés | OK |
| CA11 format des erreurs | 409 (CA3, CA7), 400, 404 (CA9), 405 et 404 de route (CA10) | `application/problem+json`, `status`, `title`, `detail`, `code`, sans trace, sans `Exception`, `com.carbookr`, `org.springframework`, SQL | Conforme sur toutes les réponses ; aucune 500 ; 0 ligne ` ERROR ` dans les logs applicatifs | OK |
| CA12 contrat sur toutes les routes | Client 2, 3 commandes ; O1 et O3 vieillies de 20 min ; O2 confirmée ; O3 confirmée (refusée) ; liste puis `GET` de chacune ; `POST /orders` | O1 `PENDING` (échéance présente), O2 `CONFIRMED` (échéance null), O3 `PENDING` (échéance présente, refus sans écriture) ; `cancellationReason` null partout ; clés toujours présentes ; texte de la liste identique à celui des `GET` ; 201 avec `"cancellationReason":null` et échéance non nulle | Conforme (commandes 110, 111, 112) ; texte identique ; clés présentes sur POST, GET et liste | OK (partiel : dates 10:00 à 10:02, tri, totaux 3/1 et stock exact non vérifiés, base partagée) |
| CA13 concurrence | 15 x deux `POST /confirm` simultanés (barrière de départ) sur une commande non expirée | 1 x 200 + 1 x 409 `CONCURRENT_MODIFICATION` (`detail` exact « The order was modified by another request at the same time: reload it and try again. ») ou `INVALID_ORDER_STATUS` (`detail` exact) ; `CONFIRMED` ; stock inchangé ; aucune 500 | 15 essais conformes : 14 x `CONCURRENT_MODIFICATION`, 1 x `INVALID_ORDER_STATUS` ; jamais deux 200 ; stock inchangé | OK |
| CA14 concurrence sur commande expirée | 15 x deux `POST /confirm` simultanés sur une commande vieillie de 20 min | 409 + 409 `RESERVATION_EXPIRED` avec `detail` exact ; `PENDING` ; base (dont `version`) et stock inchangés | 15 essais conformes : deux 409 `RESERVATION_EXPIRED`, aucune écriture, aucune 500 | OK |
| Q14 corps ignoré | `POST /confirm` avec corps JSON, `text/plain`, JSON invalide | 200, corps ignoré | 3 x 200 | OK |
| CA15 | Supprimé (révision 2) | Sans objet | Sans objet | Sans objet |

## Bilan

66 contrôles HTTP (60 du script complet + 6 de CA3 rejoués) : 66 OK, 0 KO. Critères CA1 à CA14 sans KO ; CA2, CA6, CA8 et CA12 ne sont validés que partiellement (voir ci-dessous).

## Anomalies et observations

- Aucune anomalie fonctionnelle.
- Faux KO de la recette elle-même : à la première exécution, les 2 contrôles « état après refus » de CA3 ont échoué parce que le script lisait le stock avant la création de la commande (décalage de 1 dû à la réservation). Erreur du script, corrigée dans `ca3only.py` et rejouée : OK.
- Non vérifiable sur le jar (horloge réelle) : l'écart exact de 14 min 59,999999 s (CA2), 15 min pile et +1 µs (CA3 : seuls 15 min + quelques ms et 16 min sont testés), l'instant précis 10:00 à 10:02 et le tri de CA12, le comparatif à la microseconde (Q10). À couvrir par les tests `@SpringBootTest` avec `MutableClock`.
- CA6 et CA8 reposent sur un état fabriqué en base (le job CTT-17 et l'annulation CTT-11 n'existent pas) ; le cas `CONCURRENT_MODIFICATION` strict (deux transactions entrelacées) n'est pas prouvable en HTTP pur : observé 14 fois sur 15 en conditions réelles.
- Comptage SQL (CA12) : non mesuré de bout en bout. Seul contrôle effectué : aucune instruction d'écriture dans les logs SQL pendant un refus après expiration.
- Effets de bord sur la base locale : une cinquantaine de commandes créées (clients 1 et 2, produits 1, 3 et 4), stocks décrémentés (aucun rendu : les refus n'écrivent plus), commandes 103 et 104 modifiées en base comme décrit plus haut.
