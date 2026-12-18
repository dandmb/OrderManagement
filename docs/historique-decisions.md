# Historique des décisions

> Registre complet des décisions et de leurs révisions successives, dans l'ordre où elles ont été prises (copie intégrale de `decisions.md` au 2026-12-16, avant sa remise à l'état final). Les règles en vigueur sont dans [`decisions.md`](decisions.md). Les discussions et arbitrages du lead sont dans [`journal-agents.md`](journal-agents.md).


Toute évolution de ce fichier passe par la validation de Dan.

## Règles métier

| # | Sujet | Décision |
|---|---|---|
| A1 | Zone de livraison | `shippingZone` (`FRANCE`, `EUROPE`, `WORLD`) fournie à la création et enregistrée avec la commande. |
| A2 | Cumul des remises | Successif : remise client sur le sous-total, puis 5 % sur le montant après remise client si celui-ci est **strictement supérieur à 100 €**. Les remises ne portent que sur les produits, jamais sur le port. |
| A3 | Livraison offerte (France) | Si le **sous-total brut** des produits (Σ quantité × prix, avant toute remise) est **strictement supérieur à 150 €**. |
| A4 | Poids | Tout kilo entamé est facturé (arrondi au kilo supérieur). FRANCE : `2 € × ⌈poids − 1⌉` si poids > 1 kg, sinon 0. EUROPE : `5 + 3 × ⌈poids⌉`. MONDE : `15 + 5 × ⌈poids⌉`. |
| A5 | Annulation et stock | L'annulation (PENDING ou CONFIRMED) rend immédiatement le stock. La confirmation ne touche pas au stock : elle supprime l'échéance de réservation. |
| A6 | Réservation expirée | La commande passe en `CANCELLED` avec `cancellationReason = RESERVATION_EXPIRED` (sinon `CUSTOMER_REQUEST`). Confirmer après expiration → 409. Pas de statut supplémentaire. |
| A7 | Arrondis | Chaque montant du détail (sous-total, remise client, remise volume, port, total) est arrondi au centime, HALF_UP. Les seuils sont évalués sur le montant arrondi de l'étape précédente. Prix en entrée : 2 décimales max. |
| A7b | Montant jamais négatif | Plancher `max(0, total)`. Avec les règles visibles, ce cas ne peut pas se produire (noté dans le README). |
| A7c | Détail du montant (CTT-8) | Remises exprimées en montants positifs retranchés ; montants toujours à 2 décimales (domaine et JSON) ; poids à 3 décimales ; poids et prix unitaires strictement positifs (contraintes V1), donc poids total > 0. |
| A8 | Catalogue et clients | Tables `product` (prix, poids unitaire, stock) et `customer` (statut) pré-remplies par Flyway. La requête envoie `customerId`, et `productId` + `quantity` par ligne. Prix et poids sont copiés dans la ligne. |
| A9 | Expiration | Job planifié (60 s) qui libère les réservations expirées, **et** contrôle de `expiresAt` à la confirmation. |
| A10 | Fenêtre d'annulation | Autorisée si `now < createdAt + 24 h` (refusée à 24 h pile). Annuler une commande CANCELLED → 409. |
| A11 | Validation | Au moins une ligne, quantité ≥ 1, produit en double dans une commande → 400. Stock insuffisant sur une ligne → toute la commande est refusée. |
| A12 | Liste d'un client | **Paginée** (corrigé le 2026-12-15 : la version « sans pagination » était un raccourci de l'IA), triée par date de création décroissante puis `id` décroissant. Client inconnu → 404. Détails de pagination : C14. |
| A13 | Concurrence | Décrément atomique conditionnel du stock ; `@Version` sur la commande (conflit → 409) ; job d'expiration en `FOR UPDATE SKIP LOCKED`. |
| C1 | Requête de création | `{ customerId, shippingZone, lines: [{ productId, quantity }] }` ; prix et poids lus dans le catalogue (A8). |
| C2 | Réponse d'une commande | id, client (id + statut), statut, zone, lignes (produit, quantité, prix unitaire, poids unitaire, montant), détail du montant (sous-total, remise client, remise volume, port, total), `createdAt`, `reservationExpiresAt`. |
| C3 | Montants | Calculés et **enregistrés à la création** ; jamais recalculés à la lecture. |
| C4 | Statut client | **Copié dans la commande** à la création. |
| C5 | Client inconnu | Dans le corps de la requête → 422 `UNKNOWN_CUSTOMER` ; dans l'URL (`GET /customers/{id}/orders`) → 404 `CUSTOMER_NOT_FOUND`. |
| C6 | Réservation du stock | Décrément atomique conditionnel par ligne, dans la transaction de création, lignes traitées par `productId` croissant (évite les interblocages) ; un échec annule tout → 409 `INSUFFICIENT_STOCK` (produit, quantité demandée, quantité disponible). |
| C7 | Identifiant de commande | `BIGINT` identity, comme les autres tables. |
| C8 | Concurrence | Test : commandes simultanées sur les dernières unités → une seule réussit, le stock ne devient jamais négatif. |
| C9 | Données de test | Les tests (dev et recette) créent leurs propres produits **et clients** et ne dépendent pas du jeu de départ. |
| C10 | Contrat JSON (CTT-9) | Réponse : `id, customer{id,status}, status, shippingZone, lines[{productId, quantity, unitPrice, unitWeightKg, lineAmount}]` (lignes par `productId` croissant), `amount{subtotal, customerDiscount, volumeDiscount, shippingFee, total}`, `createdAt`, `reservationExpiresAt` ; montants en nombres JSON à 2 décimales ; dates ISO-8601 UTC tronquées à la microseconde ; `Location` en URL absolue. |
| C11 | Erreurs (CTT-9) | Priorité 400 → 422 → 409 ; messages en anglais ; `VALIDATION_ERROR` avec `errors[{field, message}]` (JSON mal formé, type erroné, identifiant ≤ 0, zone inconnue ou en minuscules inclus) ; `INSUFFICIENT_STOCK` avec `productId`, `requestedQuantity`, `availableQuantity` (première ligne en rupture par `productId`) ; `UNKNOWN_PRODUCT` / `UNKNOWN_CUSTOMER` avec `productId` / `customerId`. Aucune borne maximale. |
| C12 | Robustesse de l'API (CTT-9) | Types JSON stricts : nombre décimal ou chaîne à la place d'un entier → 400 ; élément `null` dans `lines` → 400 ; toute erreur porte un `code` (y compris 405/415) ; erreur imprévue → 500 `INTERNAL_ERROR` sans détail technique, journalisée ; `BusinessException` commune à la racine de `shared` ; `StockService.reserve` exige une transaction existante (`MANDATORY`) ; `forward-headers-strategy` en prod pour un `Location` correct. |
| C13 | Consultation (CTT-15) | `GET /orders/{id}` renvoie le contrat C10 tel qu'enregistré (jamais recalculé ; une réservation échue non traitée reste `PENDING`) ; identifiant non numérique, ≤ 0 ou hors `BIGINT` → 400 `VALIDATION_ERROR` (champ `id`) ; inexistant → 404 `ORDER_NOT_FOUND` (propriété `orderId`) ; ≤ 2 requêtes SQL quel que soit le nombre de lignes ; `cancellationReason` ajouté au contrat avec la première story qui annule. |
| C14 | Liste paginée (CTT-16) | `GET /customers/{id}/orders?page=&size=` : `page` ≥ 0 (défaut 0), `size` de 1 à 100 (défaut 20) ; tri fixe `createdAt` desc puis `id` desc ; enveloppe `{ content, page, size, totalElements, totalPages }` avec les valeurs demandées ; page au-delà de la fin ou client sans commande → 200, `content` vide ; paramètres invalides (hors bornes, non numériques, hors `int`) → 400 `VALIDATION_ERROR` listant **tous** les champs en cause ; paramètre vide → valeur par défaut ; paramètre répété (`?size=1&size=2`) → 400 `VALIDATION_ERROR` sur ce champ, la valeur étant ambiguë ; paramètres inconnus ignorés ; priorité URL invalide → paramètres invalides → 404 `CUSTOMER_NOT_FOUND` (`customerId`) ; commandes complètes (C10), tous statuts ; ≤ 4 requêtes SQL, nombre fixe, pagination faite en base (pas en mémoire). Tri paramétrable (`?sort=`) : hors périmètre (décision du 2026-12-15), à mentionner comme évolution possible dans le README (CTT-12).  **Révision (CTT-22, décision du lead)** : les nombres sont lus strictement (`toLongOrNull` / `toIntOrNull`) : hexadécimal (`0x10`, `#10`) et espaces autour de la valeur refusés (400 « must be an integer »), y compris pour l'`id` ; un paramètre fait uniquement d'espaces → 400 ; `+5` (encodé `%2B5`) accepté ; non encodé (`?page=+5`), le serveur décode le `+` en espace → 400 (vérifié sur l'application ; MockMvc ne fait pas ce décodage, d'où un test limité à `%2B5`). |
| C15 | Confirmation (CTT-10) | K1 `POST /orders/{id}/confirm` sans corps → 200 + contrat C10 ; erreurs d'URL comme C13 (400 `VALIDATION_ERROR` champ `id`, 404 `ORDER_NOT_FOUND`). K2 réservation expirée si `now ≥ createdAt + 15 min` (refus à 15 min pile). K3 confirmation après expiration : la commande passe en `CANCELLED` / `RESERVATION_EXPIRED`, le stock est rendu, **cette annulation est enregistrée** puis 409 `RESERVATION_EXPIRED` (pas d'annulation des écritures par l'exception). K4 commande `CONFIRMED` ou annulée par le client → 409 `INVALID_ORDER_STATUS` (statut actuel en propriété) ; annulée par expiration → toujours 409 `RESERVATION_EXPIRED`. K5 contrat C10 étendu à toutes les routes : `reservationExpiresAt` = `null` une fois confirmée, ajout de `cancellationReason` (`null` sauf annulée) ; pas de `confirmedAt`. K6 `catalog.StockService.release(...)` public, transaction obligatoire, lignes par `productId` croissant ; transition dans `Order.confirm(now)`. K7 confirmations concurrentes : une 200, l'autre 409 `CONCURRENT_MODIFICATION` (`@Version`), libération du stock dans la même transaction (jamais rendue deux fois), test à deux threads. Aucune migration.  Story (Q10-Q15) : 15 min jugées sur la valeur enregistrée (microseconde) ; `reservationExpiresAt` conservée pour une commande annulée ; propriétés d'erreur `orderId` (+ `currentStatus` pour `INVALID_ORDER_STATUS`) ; champs nuls toujours présents ; corps de `/confirm` ignoré ; test HTTP de concurrence tolérant l'entrelacement, cas strict `CONCURRENT_MODIFICATION` prouvé par deux transactions entrelacées. Revue : `confirmOrder` doit être appelée **hors transaction** (une transaction englobante annulerait l'annulation pour expiration) ; le job d'expiration (CTT-17) traitera **une commande par transaction** (verrouillage des produits par id croissant garanti, pas d'interblocage avec une confirmation) ; coût SQL : 2 requêtes en confirmation réussie, 2 + une écriture de stock par produit en expiration. **Révisions** : K3, K6 et la libération de K7 remplacées par C15b ; la concurrence de K7 (perdant en `CONCURRENT_MODIFICATION`) remplacée par C19 (verrouillage pessimiste, refus métier exact). |
| C15b | Confirmation simplifiée (révision du 2026-12-16, remplace K3, K6, la libération du stock de K7 et la note « hors transaction » de C15) | Une confirmation après expiration **refuse sans rien écrire** : 409 `RESERVATION_EXPIRED`, commande toujours `PENDING`, stock toujours réservé ; seul le job (CTT-17) annule et libère (A9 : contrôle à la confirmation = refus). Service `@Transactional` ordinaire ; les refus sont des exceptions métier levées par `Order.confirm` **avant toute modification**, traduites en un seul endroit (`ApiExceptionHandler`), le contrôleur ne gère aucune erreur. Conflit de version (`@Version`, conservé) traduit globalement en 409 `CONCURRENT_MODIFICATION`. `StockService.release` retiré (YAGNI), réintroduit avec l'annulation (CTT-11). Messages `detail` distincts et compréhensibles par code (story CTT-10, révision 2). |
| C16 | Annulation (CTT-11) | L1 `POST /orders/{id}/cancel` sans corps → 200 + contrat C10 (`CANCELLED`, `CUSTOMER_REQUEST`, `reservationExpiresAt` = `null`) ; erreurs d'URL comme C13. L2 fenêtre `now < createdAt + 24 h` (valeur enregistrée), refus à 24 h pile → 409 `CANCELLATION_WINDOW_EXPIRED`. L3 PENDING ou CONFIRMED → annulée, stock rendu immédiatement (A5) ; déjà CANCELLED (toute raison) → 409 `INVALID_ORDER_STATUS` ; statut vérifié avant la fenêtre. L4 PENDING à réservation échue non traitée par le job → annulation acceptée (`CUSTOMER_REQUEST`), stock rendu une fois. L5 `Order.cancel(now)` vérifie avant toute modification, puis le service rend le stock dans la même transaction (`@Transactional` ordinaire) ; `catalog.StockService.release` réintroduit (MANDATORY, id croissant, incrément SQL). L6 messages : « Order {id} can no longer be cancelled: the 24-hour cancellation window ended at {createdAt+24h}. » ; `INVALID_ORDER_STATUS` générique par action (« only a PENDING or CONFIRMED order can be cancelled. »), message de confirmation inchangé. L7 `@Version` et 409 `CONCURRENT_MODIFICATION` existants ; stock rendu une seule fois (transaction perdante annulée) ; verrous : **commande d'abord** (UPDATE envoyé par `flush` avant `release`), puis produits par id croissant — règle unique du projet, compatible avec le job CTT-17 qui verrouille la commande puis les produits (corrigé après revue : l'ordre inverse initialement cadré par l'IA aurait provoqué un interblocage avec le job). L8 Postman CTT-11 ; CA8 de CTT-10 rejoué par l'API. Aucune migration.  **Révision** : L7 réalisé par un verrou à la lecture de la commande depuis C20 (`flush` retiré). |
| C16b | Échéance d'une commande annulée (révision de Q11, 2026-12-16) | `reservationExpiresAt` n'est renseignée que pour une commande `PENDING` : elle passe à `null` à la confirmation **et à toute annulation** (client ou expiration par le job CTT-17). Une échéance présente signifie toujours « du stock est réservé ». Aucune information perdue (échéance = `createdAt` + 15 min). Le message `RESERVATION_EXPIRED` d'une commande déjà annulée pour expiration calcule l'heure depuis `createdAt` + 15 min (plus de `checkNotNull` sur le champ). |
| C17 | Expiration automatique (CTT-17) | J1 `@Scheduled(fixedDelay = 60 s)`, délai réglable, pas de chevauchement sur une instance. J2 cibles : `PENDING` et `reservationExpiresAt ≤ now`, au plus 100 par passage, plus anciennes d'abord. J3 identifiants lus sans verrou, puis **une transaction par commande** : relecture `FOR UPDATE SKIP LOCKED` avec revérification (PENDING et expirée), sinon sautée ; erreur journalisée sans arrêter les autres. J4 `Order.expire(now)` : `CANCELLED` / `RESERVATION_EXPIRED`, échéance `null` (C16b) ; autre cas = erreur de programmation. J5 commande d'abord puis produits par id croissant via `StockService.release` (C16-L7). J5b multi-instance par `SKIP LOCKED`, chaque commande expirée une fois. J6 contre confirmation/annulation : un seul gagnant (job premier → 409 `CONCURRENT_MODIFICATION` ; API première → commande sautée), stock jamais rendu deux fois. J7 job désactivé dans les tests, appelé directement avec l'horloge contrôlée. J8 log `info` seulement si au moins une commande traitée ; pas d'API ni de Postman ; recette sur l'application en vieillissant les commandes. Écartés : verrou distribué, lot dans une transaction, métriques. `FOR UPDATE` sur la commande seule (PostgreSQL refuse le verrou avec `LEFT JOIN`), lignes chargées ensuite. Aucune migration. |
| C18 | Verrouillage pessimiste (décision du lead, 2026-12-16) | Règle : **celui qui lit la commande en premier la verrouille jusqu'à la fin de sa transaction** (`SELECT … FOR UPDATE`) ; le second attend, relit l'état modifié et reçoit le refus métier exact (`RESERVATION_EXPIRED`, `INVALID_ORDER_STATUS`) au lieu de `CONCURRENT_MODIFICATION`. Le job applique la règle avec `SKIP LOCKED` (il ne prend jamais une commande verrouillée et ne patiente pas : il la retrouvera au passage suivant). Ordre unique : commande (à la lecture) puis produits par id croissant. `@Version` conservé comme filet de sécurité. Marge de grâce du job abandonnée (inutile : le job ne cible que des commandes déjà expirées, une confirmation arrivée à temps verrouille la première). **Mise en œuvre** : le job dans CTT-17 ; la confirmation dans CTT-18 et l'annulation dans CTT-19, tickets créés après la fusion de CTT-17 (d'ici là, elles restent en optimiste, cohérentes avec le job grâce à `@Version` — **fait** : CTT-18 (C19) et CTT-19 (C20)). Q18 : échec d'une commande journalisé en `ERROR` (id + cause). Q19 : commande toujours en échec non traitée en V1, limite signalée dans le README.  Sous PostgreSQL, Hibernate traduit ce verrou (`PESSIMISTIC_WRITE`) en `FOR NO KEY UPDATE` : il bloque les mises à jour de la commande (confirmation, annulation, autre passage du job) comme `FOR UPDATE`, sans gêner l'insertion de lignes qui la référencent. Panne de base en plein passage (revue CTT-17, option 1 validée) : sur une exception de connexion, **une seule** ligne `ERROR` et passage interrompu ; le passage suivant (60 s) reprend les commandes encore expirées. |
| C19 | Verrouillage de la confirmation (CTT-18) | V1 lecture de la commande seule avec `PESSIMISTIC_WRITE` (`FOR NO KEY UPDATE`), puis ses lignes : 3 requêtes pour une confirmation réussie (au lieu de 2). V2 pas de délai maximal d'attente (transactions de quelques millisecondes), limite notée au README. V3 deux confirmations : 200 puis 409 `INVALID_ORDER_STATUS`, de façon déterministe ; job premier : la confirmation attend puis 409 `RESERVATION_EXPIRED`. V4 tests CTT-10 (CA13, test strict) et CTT-17 (CA8) alignés, sans tolérance d'entrelacement. V5 inchangés : annulation (CTT-19), contrat, messages, `@Version` et son gestionnaire ; aucune migration ni changement Postman. |
| C20 | Verrouillage de l'annulation (CTT-19) | W1 `cancelOrder` lit la commande avec `findForUpdateById` (verrou dès la lecture) ; `flush()` retiré ; 3 + n requêtes (lecture verrouillée, lignes, n stocks, UPDATE de la commande). W2 deux annulations : 200 puis 409 `INVALID_ORDER_STATUS`, stock rendu une fois ; confirmation première : l'annulation attend puis annule (200, une commande confirmée reste annulable 24 h) ; annulation première : confirmation 409 `INVALID_ORDER_STATUS` ; job premier : annulation 409 `INVALID_ORDER_STATUS` ; annulation première : le job saute la commande. W3 tests CTT-11 (CA8, CA9) et CTT-17 (CA9) déterministes, comptage 2 + n → 3 + n. W4 plus aucun chemin ne produit de conflit de version : un test minimal prouve que `@Version` refuse une écriture périmée ; gestionnaire du 409 et son test conservés. W5 contrat, messages, 24 h, échéance effacée inchangés ; commentaire d'`ApiExceptionHandler` mis à jour ; aucune migration ni changement Postman. |

### Calcul du montant
```
sousTotal    = Σ quantité × prixUnitaire
remiseClient = sousTotal × {STANDARD 0 % | PREMIUM 5 % | VIP 10 %}
apresClient  = sousTotal − remiseClient
remiseVolume = apresClient > 100 ? apresClient × 5 % : 0
port         = f(zone, ⌈poids⌉) ; 0 si FRANCE et sousTotal > 150
total        = max(0, apresClient − remiseVolume + port)
```

### Codes d'erreur
| Cas | HTTP | `code` |
|---|---|---|
| Données invalides | 400 | `VALIDATION_ERROR` |
| Commande introuvable / client de l'URL introuvable | 404 | `ORDER_NOT_FOUND` / `CUSTOMER_NOT_FOUND` |
| Client inconnu dans la requête | 422 | `UNKNOWN_CUSTOMER` |
| Produit inconnu dans la requête | 422 | `UNKNOWN_PRODUCT` |
| Stock insuffisant | 409 | `INSUFFICIENT_STOCK` |
| Transition interdite | 409 | `INVALID_ORDER_STATUS` |
| Annulation après 24 h | 409 | `CANCELLATION_WINDOW_EXPIRED` |
| Confirmation après 15 min | 409 | `RESERVATION_EXPIRED` |
| Conflit de mise à jour concurrente | 409 | `CONCURRENT_MODIFICATION` |

Erreurs produites par le framework (liste fermée : tout nouveau code se décide ici) :

| Cas | HTTP | `code` |
|---|---|---|
| Requête mal formée détectée par le framework (JSON illisible, type erroné, paramètre d'URL invalide comme `/orders/abc`) | 400 | `VALIDATION_ERROR` |
| URL inconnue (route inexistante ; à distinguer de `ORDER_NOT_FOUND` : ressource inexistante) | 404 | `NOT_FOUND` |
| Méthode HTTP non supportée | 405 | `METHOD_NOT_ALLOWED` |
| Type de contenu non supporté | 415 | `UNSUPPORTED_MEDIA_TYPE` |
| Erreur imprévue (sans détail technique, journalisée en `ERROR`) | 500 | `INTERNAL_ERROR` |

## Choix techniques
- Kotlin / JVM 21 / Spring Boot 4.2.0 / Gradle Kotlin DSL.
- PostgreSQL + pgAdmin via Docker Compose ; Flyway ; tests d'intégration avec Testcontainers.
- Architecture : **monolithe orienté domaine** (découpage par domaine, couches à l'intérieur de chaque module), vérifié par **Spring Modulith** (`ApplicationModules.verify()` en test). Paquet racine `com.carbookr.ordermanagement` :
  ```
  order/     controller/ dto/ entity/ repository/ service/ exception/ pricing/ (Kotlin pur)
  catalog/   StockService.kt, ProductSnapshot.kt   ← API publique (racine du module)
             entity/ repository/                    ← internes
  customer/  CustomerService.kt                     ← API publique (racine du module)
             entity/ repository/                    ← internes
  shared/    config/ (Clock) exception/ (ProblemDetail)
  ```
  - **Option A retenue** : l'API publique d'un module est à la racine de son paquet (convention Spring Modulith, aucune annotation) ; les sous-paquets sont internes.
  - `order` dépend de `catalog` et `customer`, jamais l'inverse ; il n'appelle que leurs classes racine et ne voit jamais leurs entités (il reçoit des DTO, ex. `ProductSnapshot`).
  - Appels inter-modules synchrones, pas d'événements sans besoin avéré ; base partagée.
  - Écartés : architecture hexagonale (sur-ingénierie pour 4 modules), classes « façade » dédiées, `@NamedInterface` (option B).
- `Clock` injectable ; `MutableClock` dans les tests ; scheduler désactivé en test.
- Index : `orders(customer_id, created_at DESC)`, index partiel `orders(reservation_expires_at) WHERE status = 'PENDING'`, unicité `order_line(order_id, product_id)` (sert aussi d'index par commande), clés étrangères.
- N+1 : `open-in-view=false`, `@EntityGraph` / fetch join, test comptant les requêtes.
- Actuator (`health`, `info` exposés) et OpenAPI (springdoc + Swagger UI).
- Profils Spring : deux profils seulement.
  - `application.yaml` : configuration commune, aucun secret ; `spring.profiles.default: dev`.
  - `application-dev.yaml` : base du Docker Compose, Swagger UI ouvert, logs plus bavards.
  - `application-prod.yaml` : base et identifiants fournis par variables d'environnement (`DB_URL`, `DB_USER`, `DB_PASSWORD`), Swagger UI désactivé, logs sobres.
  - Tests : Testcontainers fournit la base (`@ServiceConnection`), scheduler désactivé par propriété.
- API : `POST /orders` (201 + `Location`), `GET /orders/{id}`, `GET /customers/{id}/orders`, `POST /orders/{id}/confirm`, `POST /orders/{id}/cancel`.

## Organisation
- Agents : `po`, `dev` (TDD + tests unitaires), `reviewer` (grille validée), `testeur` (recette fonctionnelle boîte noire).
- Branches : `feature/CTT-n-<sujet>` créée depuis `develop`, PR vers `develop` (intégration) ; `main` = livraisons uniquement (PR `develop` → `main`, puis tag). CI sur les push vers `develop` et `main` et sur toutes les PR. Seul Dan commite et pousse.
- Livraisons : `v1.0.0` API non sécurisée. `v2.0.0` (JWT, administration des produits) non réalisée : hors périmètre retenu par le lead le 2026-12-16, citée en évolution dans le README.
- CD : image Docker à la fusion vers `main` non réalisée (CTT-13, hors périmètre retenu par le lead le 2026-12-16), citée en évolution dans le README.
- Documentation : dépôt = source de vérité ; Jira (suivi) et Confluence (reprise de la doc).

## Limites connues (reprises dans le README, CTT-12)

- Q19 (CTT-17) : une commande qui échoue toujours au passage du job est réessayée à chaque passage ; si 100 commandes ou plus étaient dans ce cas, elles occuperaient tout le lot.
- C18 (CTT-17) : en cas de panne de base au milieu d'un passage, jusqu'à 2 lignes `ERROR` (la commande en cours, puis « database unavailable »).
- C19-V2 (CTT-18) : pas de délai maximal d'attente du verrou de la commande ; une transaction anormalement longue ferait attendre les requêtes concurrentes sur la même commande.
