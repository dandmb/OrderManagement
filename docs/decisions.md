# Décisions en vigueur

Règles et choix qui s'appliquent au projet, validés par le lead (Dan). Ce document décrit l'**état final** ;
le cheminement (propositions, révisions, dates) est dans [`historique-decisions.md`](historique-decisions.md),
et les discussions avec le lead dans [`journal-agents.md`](journal-agents.md).

Le sujet de référence est [`sujet-regles-visibles.md`](sujet-regles-visibles.md). Deux règles présentes dans la couche
texte du PDF mais invisibles à l'écran (remise de 20 % au-delà de 150 €, réservation de 30 minutes pour les VIP)
**ne sont pas implémentées** ; le test `HiddenRulesAreNotImplementedTest` le garantit.

## 1. Règles métier

| Sujet | Règle |
|---|---|
| Zone de livraison | `shippingZone` (`FRANCE`, `EUROPE`, `WORLD`) fournie à la création et enregistrée avec la commande. |
| Remises | Remise client sur le sous-total (STANDARD 0 %, PREMIUM 5 %, VIP 10 %), puis 5 % sur le montant après remise client s'il est **strictement supérieur à 100 €**. Les remises ne portent jamais sur le port. |
| Livraison offerte | En France, si le **sous-total brut** (Σ quantité × prix) est **strictement supérieur à 150 €**. |
| Frais de port | Tout kilo entamé est facturé. FRANCE : `2 € × ⌈poids − 1⌉` au-delà de 1 kg, sinon 0. EUROPE : `5 + 3 × ⌈poids⌉`. MONDE : `15 + 5 × ⌈poids⌉`. |
| Arrondis | Chaque montant (sous-total, remise client, remise volume, port, total) arrondi au centime, HALF_UP ; les seuils portent sur le montant arrondi de l'étape précédente ; montants à 2 décimales, poids à 3. |
| Total | Jamais négatif (`max(0, total)`), cas inatteignable avec les règles visibles. |
| Données copiées | Prix, poids, montants et statut du client sont copiés dans la commande à sa création et ne sont jamais recalculés. |
| Validation | Au moins une ligne, quantité ≥ 1, pas deux fois le même produit → 400. Stock insuffisant sur une ligne → toute la commande est refusée. |
| Réservation | Stock réservé à la création pour **15 minutes**, quel que soit le statut du client ; l'échéance n'est renseignée que tant que la commande est `PENDING`. |
| Confirmation | `PENDING` → `CONFIRMED` si `now < échéance` ; à 15 min pile ou après, refus 409 `RESERVATION_EXPIRED` **sans rien écrire**. Commande confirmée ou annulée par le client → 409 `INVALID_ORDER_STATUS`. |
| Expiration automatique | Un job (toutes les 60 s) passe les commandes `PENDING` expirées en `CANCELLED` / `RESERVATION_EXPIRED` et rend leur stock. |
| Annulation | Commande `PENDING` ou `CONFIRMED` si `now < createdAt + 24 h` (refusée à 24 h pile : 409 `CANCELLATION_WINDOW_EXPIRED`) ; elle passe en `CANCELLED` / `CUSTOMER_REQUEST` et son stock est rendu immédiatement. Commande déjà annulée → 409 `INVALID_ORDER_STATUS` (statut vérifié avant la fenêtre). |
| Liste d'un client | Paginée en base, triée par date de création décroissante puis `id` décroissant. Client inconnu → 404. |

```
sousTotal    = Σ quantité × prixUnitaire
remiseClient = sousTotal × {STANDARD 0 % | PREMIUM 5 % | VIP 10 %}
apresClient  = sousTotal − remiseClient
remiseVolume = apresClient > 100 ? apresClient × 5 % : 0
port         = f(zone, ⌈poids⌉) ; 0 si FRANCE et sousTotal > 150
total        = max(0, apresClient − remiseVolume + port)
```

## 2. API

| Route | Réponse | Règles |
|---|---|---|
| `POST /orders` | 201 + `Location` | Corps `{ customerId, shippingZone, lines[{productId, quantity}] }` ; JSON strict (`"2"` ou `1.5` pour un entier → 400). |
| `GET /orders/{id}` | 200 | Commande telle qu'enregistrée (une réservation échue pas encore traitée par le job reste `PENDING`). |
| `GET /customers/{id}/orders?page=&size=` | 200 | `page` ≥ 0 (défaut 0), `size` de 1 à 100 (défaut 20) ; enveloppe `{ content, page, size, totalElements, totalPages }` ; page au-delà de la fin → `content` vide ; paramètres inconnus, `?id=` et en-têtes ignorés ; paramètre répété → 400. |
| `POST /orders/{id}/confirm` | 200 | Voir « Confirmation ». |
| `POST /orders/{id}/cancel` | 200 | Voir « Annulation ». |

- **Réponse d'une commande** : `id`, `customer{id, status}`, `status`, `shippingZone`, `lines[{productId, quantity, unitPrice, unitWeightKg, lineAmount}]` (par `productId` croissant), `amount{subtotal, customerDiscount, volumeDiscount, shippingFee, total}`, `createdAt`, `reservationExpiresAt`, `cancellationReason` (champs nuls toujours présents).
- **Identifiants d'URL** : lecture stricte et identique sur toutes les routes : non numérique, hexadécimal (`0x10`, `#10`), espaces ou hors `Long` → 400 « must be an integer » ; ≤ 0 → 400 « must be greater than 0 ». `+5` (encodé `%2B5`) est accepté.
- **Priorités** : identifiant d'URL invalide → paramètres invalides → requête invalide (400) → client ou produit inconnu (422, plus petit id de produit) → refus métier (409).
- **Validation** : toutes les erreurs de contraintes sont listées d'un coup ; une valeur que le parseur JSON ne peut pas lire (type erroné, zone inconnue) est signalée seule.
- **Documentation** : OpenAPI (springdoc) décrit chaque route, son code de succès et ses erreurs possibles ; Swagger UI en `dev` seulement.

### Codes d'erreur

Toutes les erreurs sont des `ProblemDetail` avec un `code` stable, la liste `errors[{field, message}]` pour un 400,
et jamais de détail technique. Les messages de validation sont centralisés dans `shared/ValidationMessages` ; les
exceptions métier ne portent que leur code, leur message et leurs propriétés, et `ApiExceptionHandler` fait seul la
correspondance code → statut HTTP.

| Cas | HTTP | `code` |
|---|---|---|
| Données ou paramètres invalides, JSON illisible | 400 | `VALIDATION_ERROR` |
| Commande ou client de l'URL introuvable | 404 | `ORDER_NOT_FOUND` / `CUSTOMER_NOT_FOUND` |
| Route inexistante | 404 | `NOT_FOUND` |
| Méthode / type de contenu non supporté | 405 / 415 | `METHOD_NOT_ALLOWED` / `UNSUPPORTED_MEDIA_TYPE` |
| Client ou produit inconnu dans le corps | 422 | `UNKNOWN_CUSTOMER` / `UNKNOWN_PRODUCT` |
| Stock insuffisant | 409 | `INSUFFICIENT_STOCK` |
| Confirmation après 15 min | 409 | `RESERVATION_EXPIRED` |
| Annulation après 24 h | 409 | `CANCELLATION_WINDOW_EXPIRED` |
| Transition interdite | 409 | `INVALID_ORDER_STATUS` |
| Conflit de version (filet de sécurité, aucun chemin connu) | 409 | `CONCURRENT_MODIFICATION` |
| Erreur imprévue (journalisée en `ERROR`) | 500 | `INTERNAL_ERROR` |

## 3. Concurrence

- **Règle unique** : celui qui lit la commande en premier la verrouille jusqu'à la fin de sa transaction
  (`PESSIMISTIC_WRITE`, traduit en `FOR NO KEY UPDATE` par PostgreSQL), puis les produits sont verrouillés par id croissant.
- **Stock** : décrément conditionnel atomique (`stock = stock - q WHERE stock >= q`) et incrément atomique ; `StockService`
  traite lui-même les produits par id croissant.
- **Confirmation et annulation** : la requête concurrente attend, relit l'état à jour et reçoit le refus métier exact.
- **Job d'expiration** : délai réglable (60 s par défaut) compté depuis la fin du passage précédent ; lots de 100,
  échéances les plus anciennes d'abord ; une transaction par commande, relecture `FOR NO KEY UPDATE SKIP LOCKED` avec
  revérification ; une erreur sur une commande est journalisée en `ERROR` sans arrêter le passage ; une panne de base
  interrompt le passage avec une seule ligne `ERROR`, le passage suivant reprend.
- **`@Version`** sur la commande reste un filet de sécurité.

## 4. Choix techniques

- Kotlin, JVM 21, Spring Boot 4.2, Gradle Kotlin DSL ; PostgreSQL 17 et pgAdmin via Docker Compose ; Flyway ;
  Testcontainers pour les tests d'intégration.
- **Monolithe orienté domaine**, frontières vérifiées par Spring Modulith (`ApplicationModules.verify()`) :

  ```
  order/     controller/ dto/request/ dto/response/ entity/ enums/ exception/ job/ repository/ service/
             util/ validation/ pricing/ (Kotlin pur)
  catalog/   StockService, ProductSnapshot, InsufficientStockException   ← API publique
             entity/ repository/                                          ← internes
  customer/  CustomerService, CustomerStatus                              ← API publique
             entity/ repository/                                          ← internes
  shared/    BusinessException, ValidationException, ValidationMessages  ← API publique
             config/ exception/
  ```
- Rangement par rôle : chaque classe est dans le sous-paquet de son rôle (requêtes et réponses séparées, helpers
  dans `util/`, validateurs dans `validation/`, tâche planifiée dans `job/`, énumérations de la commande dans
  `enums/`). Exception voulue : ce qu'un autre module utilise (service, DTO, énumération, exception) reste à la
  racine de son module, seule partie visible de l'extérieur pour Spring Modulith ; `CustomerStatus` et
  `ProductSnapshot` y restent donc. `order/pricing/Amounts.kt` (arrondi des montants) reste dans `pricing/`, le seul
  code qui l'utilise.

  L'API publique d'un module est à la racine de son paquet ; `order` dépend de `catalog` et `customer`, jamais
  l'inverse, et ne voit jamais leurs entités. Écartés : architecture hexagonale, façades dédiées, événements entre modules.
- Transitions d'état dans l'entité `Order` (`confirm`, `cancel`, `expire`) : vérifications avant toute modification.
- Temps via une `Clock` injectée ; `MutableClock` dans les tests ; job désactivé dans les tests.
- Index : `orders(customer_id, created_at DESC)`, index partiel `orders(reservation_expires_at) WHERE status = 'PENDING'`,
  unicité `order_line(order_id, product_id)`, clés étrangères ; `open-in-view=false`, fetch join, nombre de requêtes testé.
- Deux profils : `dev` (par défaut : base du compose, Swagger ouvert, données de démonstration chargées depuis
  `db/dev`) et `prod` (base fournie par `DB_URL`, `DB_USER`, `DB_PASSWORD`, Swagger désactivé, sans données de démonstration).
- Observabilité : Actuator `health`, `info` (nom, version et date du build) et `prometheus`, avec des métriques métier
  (commandes expirées par le job, durée d'un passage du job, conflits de version), sans identifiant en étiquette.
- Qualité : couverture JaCoCo bloquante (90 % des lignes, 80 % des branches) ; ktlint (style officiel, 140 colonnes)
  bloquant dans le build ; Dependabot hebdomadaire (Gradle, GitHub Actions, images Docker), PR vers `develop`,
  sans changement de version majeure de Java (21).
- Livraison de l'application : `Dockerfile` multi-étapes (JRE 21, utilisateur non root, contrôle de santé, profil `prod`
  par défaut) ; dans le compose, service `app` sous le profil `app`, en profil `dev` pour la démonstration
  (`docker compose --profile app up -d --build`) ; l'image est construite par la CI (couches en cache GitHub), sans publication.

## 5. Organisation

- Agents : `po`, `dev` (TDD), `reviewer` (grille en 12 points), `testeur` (recette boîte noire), `expert-recruteur`
  (évaluation finale).
- Outillage des agents, une notion par besoin :

  | Notion | Rôle | Dans ce projet |
  |---|---|---|
  | `CLAUDE.md` | Règles du projet, chargées à chaque session | Stack, conventions, architecture, sources de vérité, règles du workflow |
  | Subagents | Rôles spécialisés, chacun avec son contexte et ses outils limités | `po`, `dev`, `reviewer`, `testeur`, `expert-recruteur` (`.claude/agents/`) |
  | MCP | Outils branchés sur des services externes | Jira (tickets `CTT-n`), Confluence (documentation) |
  | Hooks et permissions | Garde-fous imposés par l'outil lui-même, pas par la bonne volonté du modèle | `.claude/settings.json` (règles `deny`) et le hook `.claude/hooks/guard.py` refusent aux agents les commandes qui commitent, poussent, fusionnent ou réécrivent l'historique, et la lecture du PDF du sujet ; garde-fou contre les erreurs et les oublis, pas contre un contournement délibéré ; testé dans la CI |
  | Skill | Savoir-faire packagé, chargé seulement quand la tâche s'y prête | `/nouvelle-story` (`.claude/skills/nouvelle-story/SKILL.md`) : le workflow complet d'une fonctionnalité |

- Branches : `feature/CTT-n-<sujet>` depuis `develop`, PR vers `develop` ; `main` reçoit les livraisons (tag `vX.Y.Z`).
  CI sur toutes les PR et sur `develop` et `main`. Seul le lead commite et pousse.
- Livraison : `v1.0.0`, API non sécurisée : les routes et `/actuator/prometheus` sont accessibles sans
  authentification (choix assumé pour la v1). Non réalisées, citées en évolution : sécurisation JWT (v2.0.0),
  publication automatique de l'image à la fusion vers `main`.

## 6. Limites connues

- Une commande qui échoue toujours au passage du job est réessayée à chaque passage ; avec 100 commandes ou plus dans
  ce cas, elles occuperaient tout le lot.
- Une panne de base au milieu d'un passage du job produit au plus 2 lignes `ERROR`.
- Pas de délai maximal d'attente du verrou d'une commande.
- Les garde-fous des agents (hook et permissions) arrêtent les erreurs et les oublis, pas un contournement délibéré : une commande construite indirectement (variable, script Python, motif de fichier) n'est pas reconnue. Seul Dan détient les droits d'écriture sur le dépôt distant.
