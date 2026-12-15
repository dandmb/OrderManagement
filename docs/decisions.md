# Décisions validées par le lead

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
| A12 | Liste d'un client | Triée par date de création décroissante, sans pagination. Client inconnu → 404. |
| A13 | Concurrence | Décrément atomique conditionnel du stock ; `@Version` sur la commande (conflit → 409) ; job d'expiration en `FOR UPDATE SKIP LOCKED`. |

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
| Commande / client introuvable | 404 | `ORDER_NOT_FOUND` / `CUSTOMER_NOT_FOUND` |
| Produit inconnu dans la requête | 422 | `UNKNOWN_PRODUCT` |
| Stock insuffisant | 409 | `INSUFFICIENT_STOCK` |
| Transition interdite | 409 | `INVALID_ORDER_STATUS` |
| Annulation après 24 h | 409 | `CANCELLATION_WINDOW_EXPIRED` |
| Confirmation après 15 min | 409 | `RESERVATION_EXPIRED` |
| Conflit de mise à jour concurrente | 409 | `CONCURRENT_MODIFICATION` |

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
- Index : `orders(customer_id, created_at DESC)`, index partiel `orders(reservation_expires_at) WHERE status = 'PENDING'`, `order_line(order_id)`, clés étrangères.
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
- Livraisons : `v1.0.0` API non sécurisée ; `v2.0.0` API sécurisée (JWT, administration des produits — à définir).
- CD : la fusion vers `main` construit et publie l'image Docker (détails à définir).
- Documentation : dépôt = source de vérité ; Jira (suivi) et Confluence (reprise de la doc).
