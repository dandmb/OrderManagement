# Service de gestion de commandes — Carbookr

API REST de gestion de commandes réalisée pour le test technique Carbookr (cabinet Finance Plus) :
création d'une commande avec calcul des remises et des frais de port, réservation du stock pendant 15 minutes,
confirmation, annulation sous 24 heures et libération automatique des réservations expirées.

Kotlin · JVM 21 · Spring Boot 4.2 · PostgreSQL 17 · Flyway · Spring Modulith · Testcontainers · JaCoCo · GitHub Actions

> **Règles cachées du sujet.** La couche texte du PDF du sujet contient deux règles **invisibles à l'écran** :
> « remise supplémentaire de 20 % si le montant après remise client dépasse 150 € » et
> « pour les clients VIP, la réservation est de 30 minutes ». Elles ont été repérées et **volontairement non
> implémentées** : seules les règles visibles du sujet le sont (voir [`docs/sujet-regles-visibles.md`](docs/sujet-regles-visibles.md)).

## Sommaire
1. [Démarrage rapide](#1-démarrage-rapide)
2. [API](#2-api)
3. [Règles métier](#3-règles-métier)
4. [Architecture](#4-architecture)
5. [Modèle de données et cycle de vie](#5-modèle-de-données-et-cycle-de-vie)
6. [Concurrence](#6-concurrence)
7. [Qualité](#7-qualité)
8. [Limites connues et évolutions](#8-limites-connues-et-évolutions)
9. [Démarche : un projet piloté avec une équipe d'agents IA](#9-démarche--un-projet-piloté-avec-une-équipe-dagents-ia)

## 1. Démarrage rapide

Prérequis : Git, Docker (et un JDK 21 seulement pour lancer l'application hors conteneur).

Récupérer le projet :

```bash
git clone https://github.com/dandmb/OrderManagement.git
cd OrderManagement
```

**Tout en conteneurs** (le plus simple, sans JDK) :

```bash
cp .env.example .env                          # une seule fois, à l'installation
docker compose --profile app up -d --build    # PostgreSQL 17 + pgAdmin + l'application (port 8080)
```

**Ou l'application lancée depuis les sources** :

```bash
cp .env.example .env          # une seule fois, à l'installation
docker compose up -d          # PostgreSQL 17 + pgAdmin seulement
./gradlew bootRun             # profil dev par défaut, port 8080
```

| Outil | Adresse |
|---|---|
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Santé | http://localhost:8080/actuator/health |
| Métriques (Prometheus) | http://localhost:8080/actuator/prometheus |
| Version du build | http://localhost:8080/actuator/info |
| pgAdmin | http://localhost:5050 (identifiants dans `.env`) |
| Collection Postman | [`docs/postman/order-management.postman_collection.json`](docs/postman/order-management.postman_collection.json) |

Données de démonstration (profil `dev` uniquement) : trois clients, un par statut (1 `STANDARD`, 2 `PREMIUM`,
3 `VIP`), et cinq produits (le produit 5 n'a que 2 unités en stock, pour tester le refus).

### Tester l'API avec Postman

La collection couvre chaque route, cas nominaux et erreurs, avec ses assertions (33 au total). Les requêtes
s'enchaînent : la création enregistre l'identifiant de la commande dans la variable `orderId`, que la consultation, la
confirmation et l'annulation réutilisent. Il faut donc lancer la collection entière, dans l'ordre.

1. Lancer l'application (ci-dessus) et vérifier http://localhost:8080/actuator/health → `{"status":"UP"}`.
2. Dans Postman : **Import** → le fichier `docs/postman/order-management.postman_collection.json`.
3. Sur la collection : **⋯** → **Run collection**, toutes les requêtes cochées dans l'ordre, 1 itération → **Run**.
4. Résultat attendu : **33 passed, 0 failed**.

La variable `baseUrl` de la collection vaut `http://localhost:8080` ; la modifier pour viser un autre port. Si le test
« 409 - Stock insuffisant » échoue après d'anciens essais, `docker compose down -v && docker compose up -d` remet les
données de départ. Sans Postman : `node docs/recette/scripts/postman-runner.mjs http://localhost:8080`.

```bash
./gradlew build               # tests (Docker requis pour Testcontainers) + seuil de couverture
```

Profil `prod` : base fournie par `DB_URL`, `DB_USER` et `DB_PASSWORD` ; Swagger désactivé ; aucune donnée de
démonstration.

## 2. API

| Méthode | Route | Réponse | Rôle |
|---|---|---|---|
| `POST` | `/orders` | 201 + `Location` | Crée une commande `PENDING` et réserve le stock |
| `GET` | `/orders/{id}` | 200 | Consulte une commande telle qu'enregistrée |
| `GET` | `/customers/{id}/orders?page=&size=` | 200 | Liste paginée des commandes d'un client, les plus récentes d'abord |
| `POST` | `/orders/{id}/confirm` | 200 | `PENDING` → `CONFIRMED` dans les 15 minutes |
| `POST` | `/orders/{id}/cancel` | 200 | Annule une commande `PENDING` ou `CONFIRMED` de moins de 24 heures et rend le stock |

Exemple de création :

```json
POST /orders
{ "customerId": 3, "shippingZone": "FRANCE",
  "lines": [ { "productId": 3, "quantity": 2 }, { "productId": 1, "quantity": 1 } ] }
```

Le contrat complet (codes de succès, erreurs possibles de chaque route, schémas) est décrit dans Swagger UI.
Les erreurs sont des `ProblemDetail` (RFC 9457) avec un `code` stable, la liste des champs en cause
(`errors`) pour les erreurs de validation, et jamais de détail technique :

| Statut | `code` | Cas |
|---|---|---|
| 400 | `VALIDATION_ERROR` | Requête ou identifiant d'URL invalide |
| 404 | `ORDER_NOT_FOUND`, `CUSTOMER_NOT_FOUND` | Ressource de l'URL inconnue |
| 422 | `UNKNOWN_CUSTOMER`, `UNKNOWN_PRODUCT` | Référence inconnue dans le corps de la requête |
| 409 | `INSUFFICIENT_STOCK` | Stock insuffisant sur une ligne : toute la commande est refusée |
| 409 | `RESERVATION_EXPIRED` | Confirmation après les 15 minutes |
| 409 | `CANCELLATION_WINDOW_EXPIRED` | Annulation après 24 heures |
| 409 | `INVALID_ORDER_STATUS` | Transition interdite (ex. confirmer une commande annulée) |

Les erreurs de validation des champs sont toutes listées dans la même réponse. Une valeur que le JSON ne permet pas
de lire (type erroné, zone inconnue) est en revanche signalée seule. Les identifiants d'URL sont lus strictement sur
toutes les routes : `0x10`, `#10` ou une valeur entourée d'espaces sont refusés.

## 3. Règles métier

Toutes les ambiguïtés du sujet ont été tranchées et tracées dans [`docs/decisions.md`](docs/decisions.md).

- **Remises** : 5 % `PREMIUM`, 10 % `VIP` sur le sous-total, puis 5 % supplémentaires si le montant après remise
  client dépasse strictement 100 €. Chaque montant est arrondi au centime (HALF_UP) ; le total n'est jamais négatif.
- **Frais de port** : FRANCE 0 € jusqu'à 1 kg puis 2 € par kilo entamé ; EUROPE 5 € + 3 €/kg ; MONDE 15 € + 5 €/kg ;
  livraison offerte en France si le sous-total brut dépasse strictement 150 €.
- **Stock** : réservé à la création ; une commande non confirmée dans les 15 minutes est annulée
  (`RESERVATION_EXPIRED`) et son stock rendu par un job toutes les 60 secondes ; une confirmation tardive est refusée
  sans rien écrire.
- **Annulation** : `PENDING` ou `CONFIRMED`, refusée à 24 heures pile ; le stock est rendu immédiatement.
- **Échéance de réservation** : présente seulement tant que la commande est `PENDING` (`null` une fois confirmée
  ou annulée). Une échéance présente signifie donc toujours « du stock est réservé ».

## 4. Architecture

Monolithe orienté domaine : un paquet par domaine, des couches à l'intérieur. Les frontières sont vérifiées
par Spring Modulith (`ApplicationModules.verify()` dans les tests).

```mermaid
flowchart LR
    order["order<br/>commandes, calcul des prix, job d'expiration"]
    catalog["catalog<br/>produits et stock"]
    customer["customer<br/>clients"]
    shared["shared<br/>erreurs, horloge"]
    order -->|StockService| catalog
    order -->|CustomerService| customer
    order --> shared
    catalog --> shared
```

- L'API publique d'un module est à la racine de son paquet (`catalog/StockService.kt`, `customer/CustomerService.kt`) ;
  ses sous-paquets (`entity/`, `repository/`) sont internes. `order` ne voit jamais les entités des autres modules.
- Dans un module, chaque classe est dans le sous-paquet de son rôle : `controller/`, `dto/request/`,
  `dto/response/`, `entity/`, `enums/`, `exception/`, `job/`, `repository/`, `service/`, `util/`, `validation/`.
- Le calcul des prix (`order/pricing`) est en Kotlin pur, sans Spring ni JPA.
- Les transitions d'état sont dans l'entité `Order` (`confirm`, `cancel`, `expire`) : chaque méthode vérifie ses
  règles **avant** toute modification et lève une exception métier ; les services font quelques lignes.
- Les exceptions métier ne connaissent pas HTTP : elles portent un code, et `ApiExceptionHandler` les traduit à un seul
  endroit (code → statut) ; les contrôleurs ne gèrent aucune erreur.
- Le temps passe toujours par une `Clock` injectée ; les tests la pilotent (`MutableClock`).

Choix écartés et pourquoi : architecture hexagonale et classes « façade » (sur-ingénierie pour quatre modules),
événements entre modules (aucun besoin), tri paramétrable de la liste (non demandé).

## 5. Modèle de données et cycle de vie

```mermaid
erDiagram
    customer ||--o{ orders : passe
    orders ||--|{ order_line : contient
    product ||--o{ order_line : "référencé par"
    customer {
        bigint id PK
        varchar name
        varchar status "STANDARD, PREMIUM, VIP"
    }
    product {
        bigint id PK
        varchar name
        numeric unit_price
        numeric unit_weight_kg
        int stock_quantity "toujours >= 0"
    }
    orders {
        bigint id PK
        bigint customer_id FK
        varchar customer_status "figé à la création"
        varchar status "PENDING, CONFIRMED, CANCELLED"
        varchar shipping_zone
        numeric subtotal
        numeric customer_discount
        numeric volume_discount
        numeric shipping_fee
        numeric total
        varchar cancellation_reason "CUSTOMER_REQUEST, RESERVATION_EXPIRED"
        bigint version
        timestamptz created_at
        timestamptz reservation_expires_at "null si non PENDING"
    }
    order_line {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        int quantity
        numeric unit_price "copié à la création"
        numeric unit_weight_kg "copié à la création"
        numeric line_amount
    }
```

Les prix, poids, montants et le statut du client sont **copiés** dans la commande à sa création : une commande
ne change jamais de montant si le catalogue évolue. Index : commandes d'un client par date décroissante,
index partiel des commandes `PENDING` par échéance (pour le job), unicité `(order_id, product_id)`.

```mermaid
stateDiagram-v2
    [*] --> PENDING : POST /orders (stock réservé)
    PENDING --> CONFIRMED : confirm, avant 15 min
    PENDING --> CANCELLED : cancel, avant 24 h (CUSTOMER_REQUEST, stock rendu)
    PENDING --> CANCELLED : job, après 15 min (RESERVATION_EXPIRED, stock rendu)
    CONFIRMED --> CANCELLED : cancel, avant 24 h (CUSTOMER_REQUEST, stock rendu)
    CANCELLED --> [*]
```

## 6. Concurrence

Une seule règle pour tout le projet : **celui qui lit la commande en premier la verrouille jusqu'à la fin de sa
transaction**, puis les produits sont verrouillés par identifiant croissant.

- **Stock** : décrément conditionnel atomique (`stock = stock - q WHERE stock >= q`), produits traités par id
  croissant : deux commandes concurrentes ne peuvent ni survendre ni s'interbloquer.
- **Confirmation et annulation** : la commande est lue avec un verrou (`FOR NO KEY UPDATE`). La requête concurrente
  attend, relit l'état à jour et reçoit le refus métier exact (`INVALID_ORDER_STATUS`, `RESERVATION_EXPIRED`).
- **Job d'expiration** : une transaction par commande, relecture `FOR NO KEY UPDATE SKIP LOCKED` : il ne prend
  jamais une commande verrouillée par une requête en cours, et deux instances de l'application ne traitent jamais
  la même commande. Une panne de base interrompt le passage ; le suivant reprend.
- **`@Version`** reste en filet de sécurité (409 `CONCURRENT_MODIFICATION`) : aucun chemin connu ne le déclenche.

Chacun de ces cas a un test déterministe (transactions entrelacées dans un ordre imposé) et un test de rafale.

## 7. Qualité

- **460 tests** : unitaires (calcul des prix, transitions d'`Order`), API avec PostgreSQL réel (Testcontainers),
  concurrence, nombre de requêtes SQL par route (absence de N+1), frontières Modulith, contrat OpenAPI, métriques,
  et un test dédié qui garantit que les deux règles cachées du sujet ne sont pas appliquées.
- **Couverture** : 97 % des lignes, 84 % des branches. Le build échoue sous 90 % des lignes ou 80 % des branches.
- **CI** GitHub Actions sur chaque PR et sur `develop` et `main` : build, tests, seuil de couverture, rapports publiés ;
  Dependabot propose chaque semaine les mises à jour des dépendances.
- **Observabilité** : `/actuator/health`, `/actuator/info` (version du build) et `/actuator/prometheus`, avec des
  métriques métier (commandes expirées par le job, durée d'un passage du job, conflits de version).
- **TDD** : chaque comportement a d'abord eu son test en échec, tracé dans le journal des agents.
- **Recette** : chaque fonctionnalité a été vérifiée en boîte noire par HTTP ([`docs/recette/`](docs/recette/)),
  et la collection Postman est rejouée à chaque fonctionnalité. Avant la livraison, une recette de non-régression
  de toute la v1 ([`docs/recette/recette-v1.md`](docs/recette/recette-v1.md)) : 183 cas, sans anomalie. Pour la
  rejouer sur l'application lancée en profil `dev` sur le port 8081, sans dépendance :
  `python3 docs/recette/scripts/recette-v1.py` et `node docs/recette/scripts/postman-runner.mjs`.
- **Audit de simplicité** en fin de développement ([`docs/audit-simplification.md`](docs/audit-simplification.md)) :
  environ 1 300 lignes nettes retirées (doublons de tests, abstractions inutiles) sans changer le comportement.

## 8. Limites connues et évolutions

Limites connues, assumées :
- Une commande qui échouerait à chaque passage du job serait réessayée indéfiniment ; avec 100 commandes ou plus
  dans ce cas, elles occuperaient tout le lot.
- Une panne de base au milieu d'un passage du job produit au plus 2 lignes `ERROR`.
- Il n'y a pas de délai maximal d'attente du verrou d'une commande : une transaction anormalement longue ferait
  attendre les requêtes concurrentes sur la même commande.
- Le plancher « total jamais négatif » est inatteignable avec les règles visibles ; il est conservé par prudence.
- Les données de démonstration ont été déplacées dans `db/dev` (profil `dev` seulement) : une base de production qui
  les aurait déjà reçues échouerait à la validation Flyway. Aucun environnement de ce type n'existe.
- Les garde-fous des agents (hook et permissions) arrêtent les erreurs et les oublis, pas un contournement délibéré : une commande construite indirectement (variable, script Python, motif de fichier) n'est pas reconnue. Seul Dan détient les droits d'écriture sur le dépôt distant.
- L'API n'est pas sécurisée (v1.0.0) : les routes et `/actuator/prometheus` sont accessibles sans authentification.

Évolutions possibles, non réalisées par choix de périmètre :
- Sécurisation de l'API par JWT, avec un rôle administrateur pour gérer les produits (prévue comme v2.0.0).
- Livraison continue : publication automatique de l'image Docker à la fusion vers `main`.
- Tri paramétrable de la liste des commandes (seul le tri par date décroissante est proposé).
- Exploitation : logs structurés avec un identifiant de corrélation, délai maximal d'attente des verrous
  (`lock_timeout`), index sur `order_line.product_id` (nouvelle migration).
- Code : un objet du domaine en entrée d'`OrderService` à la place du DTO web, des classes de test d'API plus courtes.

## 9. Démarche : un projet piloté avec une équipe d'agents IA

Le projet a été réalisé par une équipe d'agents IA, **pilotée par le candidat**, qui a validé chaque
étape, arbitré chaque revue et pris toutes les décisions.

| Agent | Rôle |
|---|---|
| `po` | Écrit la story et ses critères d'acceptation chiffrés ; pose les questions ouvertes |
| `dev` | Implémente en TDD, avec la trace des tests rouges puis verts |
| `reviewer` | Relit le code selon une grille en 12 points validée par le candidat, sans rien modifier |
| `testeur` | Fait la recette en boîte noire, par HTTP, à partir des critères d'acceptation |
| `expert-recruteur` | Évalue le projet fini comme un recruteur, note sur 10 et recommandations |

L'outillage des agents s'appuie sur les cinq notions de l'outil IA :

| Notion | Rôle | Dans ce projet |
|---|---|---|
| `CLAUDE.md` | Règles du projet, chargées à chaque session | Stack, conventions, architecture, sources de vérité, règles du workflow |
| Subagents | Rôles spécialisés, chacun avec son contexte et ses outils limités | `po`, `dev`, `reviewer`, `testeur`, `expert-recruteur` (`.claude/agents/`) |
| MCP | Outils branchés sur des services externes | Jira (tickets `CTT-n`), Confluence (documentation) |
| Hooks et permissions | Garde-fous imposés par l'outil lui-même, pas par la bonne volonté du modèle | `.claude/settings.json` (règles `deny`) et le hook `.claude/hooks/guard.py` refusent aux agents les commandes qui commitent, poussent, fusionnent ou réécrivent l'historique, et la lecture du PDF du sujet ; garde-fou contre les erreurs et les oublis, pas contre un contournement délibéré ; testé dans la CI |
| Skill | Savoir-faire packagé, chargé seulement quand la tâche s'y prête | `/nouvelle-story` (`.claude/skills/nouvelle-story/SKILL.md`) : le workflow complet d'une fonctionnalité |

Cycle de chaque fonctionnalité (skill `/nouvelle-story`) : story → validation → développement → revue → arbitrage → corrections → recette →
validation → commit (seul le candidat commite et pousse). Suivi dans Jira (projet `CTT`), une branche et une PR par
fonctionnalité (`develop` pour l'intégration, `main` pour les livraisons).

Le candidat a régulièrement **remis en cause les propositions de l'IA**, par exemple :
- la liste des commandes sans pagination : un raccourci de l'IA, corrigé en liste paginée en base ;
- la confirmation tardive qui annulait la commande et rendait le stock au prix d'une mécanique transactionnelle
  complexe : simplifiée en un refus sans écriture, le job s'en chargeant (environ 250 lignes retirées) ;
- le verrouillage optimiste proposé par l'IA : remplacé par la règle « le premier qui lit verrouille » ;
- l'échéance conservée sur une commande annulée, un risque que l'IA proposait de documenter plutôt que de le
  corriger, des façades entre modules, la branche `develop` absente du flux initial…

En fin de projet, un agent `expert-recruteur` a évalué le projet comme le ferait un recruteur
([`docs/evaluation-expert.md`](docs/evaluation-expert.md)) ; le candidat a choisi de corriger **toutes** ses
recommandations avant la livraison. Une deuxième évaluation, juste avant la v1.0.0, constate les 9 recommandations
traitées (note de 8,0 à 9,1 sur 10) ; ses derniers points ont été corrigés avant la livraison.

Toutes ces discussions et décisions sont tracées dans le [journal des agents](docs/journal-agents.md)
(partie 2 : propositions et décisions ; partie 3 : remises en cause des choix de l'IA).

| Document | Contenu |
|---|---|
| [`docs/decisions.md`](docs/decisions.md) | Décisions en vigueur : règles métier, API, concurrence, choix techniques, limites |
| [`docs/historique-decisions.md`](docs/historique-decisions.md) | Historique complet des décisions et de leurs révisions |
| [`docs/stories/`](docs/stories/) | Stories et critères d'acceptation |
| [`docs/recette/`](docs/recette/) | Rapports de recette |
| [`docs/journal-agents.md`](docs/journal-agents.md) | Interventions des agents et décisions du candidat |
| [`docs/audit-simplification.md`](docs/audit-simplification.md) | Audit de simplicité de fin de projet |
| [`docs/evaluation-expert.md`](docs/evaluation-expert.md) | Évaluation du projet par l'agent expert-recruteur |
| [`CHANGELOG.md`](CHANGELOG.md) | Notes de version (v1.0.0) |
| [`docs/conversation/`](docs/conversation/README.md) | Historique complet des conversations avec les agents (export masqué) |
| [`CLAUDE.md`](CLAUDE.md), [`.claude/agents/`](.claude/agents/) | Règles du projet et définition des agents |
