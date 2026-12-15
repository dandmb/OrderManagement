# Recette CTT-16 — liste paginée des commandes d'un client (GET /customers/{id}/orders)

Branche `feature/CTT-16-liste-commandes-client`. Sources des attendus : story CTT-16 (CA1 à CA11, réponses du lead Q7 à Q9) et `docs/decisions.md` (A12, C10, C11, C14, codes d'erreur). Code source non lu.

## Méthode et limites

- Recette en boîte noire par appels HTTP sur le jar construit (`build/libs/order-management-0.0.1-SNAPSHOT.jar`), lancé sur le port 8081 (le port 8080 n'a pas été touché), base PostgreSQL locale existante. Script rejouable : `/private/tmp/claude-501/s/214999009065/scratchpad/recette.py`. 61 contrôles exécutés.
- Les jeux de données sont créés par `POST /orders` (client 2 PREMIUM vierge au départ, produits 1 à 3). Le jar a été lancé avec `--logging.level.org.hibernate.SQL=DEBUG` (observation uniquement) pour compter les requêtes SQL de CA11.
- **Limite principale** : le jar utilise l'horloge réelle. Les parties des critères qui exigent `MutableClock` ne sont pas vérifiables en HTTP pur sur ce jar : dates précises de CA1 (10:10, 10:05, 10:00, instant intercalé de OL), départage à `createdAt` identique et écart de 1 µs de CA2, `createdAt` `.123456789` de CA4, montants de CA1 à produit dédié. Elles sont signalées « partiel » ; aucun test `src/test/.../acceptance/` n'a été écrit pour les couvrir (voir anomalies).
- Aucun code corrigé, aucun commit.

## Résultats par critère

| Critère | Requête | Attendu | Obtenu | Résultat |
|---|---|---|---|---|
| CA1 (partiel) tri, isolation | Commandes créées en alternance client 1 / 2 / 1, puis `GET /customers/1/orders` et `/customers/2/orders` | 200 `application/json` ; uniquement des commandes du client 1, la plus récente en tête, `createdAt` décroissant ; aucune commande commune avec le client 2 | 200 ; ids client 1 = [37, 35, 13, 6], totaux 4/1 ; commande 36 (client 2) absente de la liste du client 1 et présente chez le client 2 | OK (partiel) |
| CA1 (partiel) deux pages | `GET /customers/1/orders?size=2` puis `&page=1` | Pages contiguës, ordre global conservé, totaux cohérents | p0 = [37, 35], p1 = [13, 6], totaux 4/2 | OK (partiel) |
| CA2 (partiel) | `GET /customers/2/orders` deux fois ; `?size=1&page=0..20` (21 appels) | Réponses identiques ; aucun doublon ni oubli entre pages ; tri id décroissant à dates distinctes | Identiques ; 21 ids distincts, ordre décroissant exact | OK (partiel) ; départage à date égale et ±1 µs non vérifiable (horloge réelle) |
| CA3 client sans commande | `GET /customers/2/orders` (client 2 vierge) | 200, `{"content":[],"page":0,"size":20,"totalElements":0,"totalPages":0}` | 200, corps strictement identique | OK |
| CA4 contrat C10 identique à `GET /orders/{id}` | `POST /orders` client 2, lignes `[p2 x1, p1 x2]` ; `GET /customers/2/orders` ; `GET /orders/{id}` | 200, totaux 1/1, 1 élément dont le texte JSON est identique au POST et au GET, lignes par `productId` croissant, `customer {2, PREMIUM}`, `status` `PENDING` | 200, totaux 1/1 ; identique au GET et au POST ; lignes [1, 2] ; `createdAt` en microsecondes (6 décimales) | OK (partiel : troncature `.123456789` non vérifiable sans horloge contrôlée) |
| CA5 pagination par défaut | 21 commandes client 2 ; `GET /customers/2/orders` puis `?page=1` | Page 0 : `page` 0, `size` 20, 20 éléments décroissants, totaux 21/2 ; page 1 : 1 élément (le plus ancien), 21 ids distincts au total ; `total` 4.74 (4,99 − 5 %) | Conforme : 20 éléments (ids 34 à 15), page 1 = [14], 21 distincts, `total` 4.74 partout | OK |
| CA6 bornes | `?size=1` ; `?size=1&page=20` ; `?size=1&page=21` ; `?size=21` ; `?size=100` ; `?page=2` | 200 ; `page`/`size` = valeurs demandées ; 1 / 1 / 0 / 21 / 21 / 0 éléments ; totaux 21/21, 21/21, 21/21, 21/1, 21/1, 21/2 | Conforme sur les 6 appels (ex. `page=2` : `content` vide, `page` 2, totaux 21/2) | OK |
| CA7 paramètres invalides | `?page=-1`, `?page=abc`, `?page=1.5`, `?size=0`, `?size=-1`, `?size=101`, `?size=abc` ; contrôle `?size=100`, `?page=0` | 400 `VALIDATION_ERROR`, `errors` = `[{field: page|size, message}]` ; les bornes valides restent 200 | Conforme : 7 x 400 avec le seul champ fautif, 2 x 200 | OK |
| CA8 client inconnu | `GET /customers/{9223372036854775807 puis 1000003}/orders`, `?page=0&size=5`, `?page=3` | 404 `CUSTOMER_NOT_FOUND`, `customerId` = id, `detail` citant l'id | 6 x 404, `code` `CUSTOMER_NOT_FOUND`, `customerId` exact, `detail` « Customer {id} not found » | OK |
| CA9 identifiant invalide | `GET /customers/{abc, 1.5, 1e3, 0, -1, 9223372036854775808}/orders` | 400 `VALIDATION_ERROR`, `errors` contient `id` | 6 x 400, champ `id` | OK |
| CA9 priorité | `GET /customers/1000003/orders?size=0` (client inconnu) ; `GET /customers/abc/orders?size=0` | 400 champ `size` (pas 404) ; 400 avec `id` | 400 `[size]` ; 400 `[id, size]` | OK |
| CA10 format des erreurs | 404 et 400 de CA7 à CA9 (6 requêtes) | `application/problem+json`, `status`, `title`, `detail`, `code`, sans `Exception`, `com.carbookr`, `org.springframework`, SQL, trace | Conforme, aucune fuite | OK |
| CA10 méthode non supportée | `POST /customers/2/orders` | 405 `METHOD_NOT_ALLOWED` avec `code`, aucune commande créée | 405, `application/problem+json`, `METHOD_NOT_ALLOWED` ; total du client 2 inchangé (22 avant et après) | OK |
| CA11 pas de N+1 | `GET /customers/1/orders?size=1` (1 commande, 1 ligne) puis `GET /customers/3/orders?size=10` (10 commandes, 3 lignes chacune, totaux 23/3) ; logs `org.hibernate.SQL` | SQL(K) = SQL(L) ≤ 4 ; sélection de page limitée en base ; pas d'avertissement de pagination en mémoire | 4 et 4 instructions : client, `count`, ids de la page (`order by created_at desc, id desc fetch first ? rows only`), commandes avec lignes (`left join`, `id in (?…)`) ; aucun avertissement `firstResult/maxResults` ; aucune ligne `ERROR` dans les logs | OK |

## Vérifications complémentaires demandées

| Cas | Requête | Attendu | Obtenu | Résultat |
|---|---|---|---|---|
| `?id=` d'un autre client ignoré | `GET /customers/2/orders?id=1` | Liste du client 2 inchangée | 200, corps identique à l'appel sans paramètre | OK |
| Client inconnu + `?id=` existant | `GET /customers/9223372036854775807/orders?id=2` | 404 `CUSTOMER_NOT_FOUND` | 404 `CUSTOMER_NOT_FOUND`, `customerId` exact | OK |
| En-têtes `Page`/`Size` ignorés | `GET /customers/2/orders` avec `Page: 1`, `Size: 1` | Réponse par défaut | 200, corps identique au défaut | OK |
| `?sort=foo` ignoré | `?sort=foo`, `?sort=createdAt,asc` | Réponse par défaut, ordre décroissant inchangé | 200, corps identiques au défaut | OK |
| Cumul d'erreurs (Q7) | `?page=-1&size=0` ; `?page=abc&size=101` ; `/customers/abc/orders?page=-1&size=0` | `errors` liste tous les champs en cause | `[page, size]` x2 ; `[id, page, size]` | OK |
| Hors `int` (Q8a) | `?page=2147483648`, `?size=2147483648`, `?page=99999999999999999999` | 400, champ `page` / `size` | 3 x 400 `VALIDATION_ERROR`, champ correct | OK |
| Paramètres vides (Q8b) | `?size=`, `?page=`, `?page=&size=` | Valeurs par défaut | 200, corps identique à l'appel par défaut | OK |
| Page au-delà de la fin (Q9) | `?page=2` ; `?size=1&page=21` | 200, `content` vide, `page`/`size` demandés, totaux exacts | Conforme (voir CA6) | OK |
| Contrat de chaque commande | `GET /orders/{id}` pour les 10 commandes de `GET /customers/3/orders?size=10` | Texte JSON identique | 0 différence | OK |

## Bilan

61 contrôles HTTP : 61 OK, 0 KO. Critères : CA1 à CA11 sans KO ; CA1, CA2 et CA4 ne sont validés que partiellement (horloge réelle, voir limite).

## Anomalies et observations

- Aucune anomalie fonctionnelle.
- Non couvert (nécessite `MutableClock`) : dates précises et instant intercalé de CA1, départage à date identique et écart de 1 µs de CA2, troncature `.123456789` de CA4. À couvrir par un test d'acceptation `@SpringBootTest` si le lead le souhaite ; la consigne de cette recette demandait des appels HTTP sur le jar, aucun test `src/test` n'a donc été écrit.
- Observation (hors critères, non tranché) : un paramètre répété, `?size=1&size=2`, renvoie 400 `VALIDATION_ERROR` (champ `size`, « must be an integer »). Q8 ne tranchait pas ce cas ; le comportement est cohérent mais à documenter dans C14.
- Effets de bord sur la base locale : une cinquantaine de commandes créées (clients 1 à 3, produits 1 à 3), stocks décrémentés en conséquence.
