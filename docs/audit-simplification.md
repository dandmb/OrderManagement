# Audit de simplicité des fonctionnalités antérieures à la simplification

Demande de Dan (2026-12-16) : relire chaque fonctionnalité codée avant la simplification de CTT-10, pour trouver les incohérences et le code en trop, et la rendre aussi simple que les dernières fonctionnalités (CTT-10 révisée, CTT-11, CTT-17 à CTT-19).

Trois audits ont été faits par le reviewer, en lecture seule. Le modèle de référence était `Order.confirm` / `Order.cancel` et `OrderService.confirmOrder` / `cancelOrder`.

## Constat général

- Le code métier ancien est **globalement sain**. Le cœur du calcul des prix est déjà au niveau de référence.
- Le surplus se trouve surtout dans **les tests**. Les tests d'acceptation écrits pour CTT-8, CTT-9 et CTT-15 répètent les tests du dev, alors que les stories suivantes n'en ont plus : c'est une incohérence de méthode.
- On trouve aussi **trois abstractions inutiles** : la double copie de la requête de création (`NewOrder` et son mapper), le binding manuel de la liste (`DataBinder`) et deux mécanismes de comptage SQL dans les tests.
- Au total : environ **900 lignes retirables**, dont 150 de code de production.

## Constats retenus par l'IA (avant arbitrage de Dan)

### Socle et calcul des prix (CTT-7, CTT-8)

| # | Constat | Proposition | Gain |
|---|---|---|---|
| S1 | `Ctt8PricingAcceptanceTest` répète `OrderPricingTest` cas par cas | Supprimer ; reporter son seul cas propre (entrées `50` et `0.5`) dans le tableau d'`OrderPricingTest` | ~220 l. |
| S2 | `PriceBreakdownInvariantTest` vérifie surtout ce que d'autres tests garantissent déjà | Ne garder que « montants ≥ 0, 2 décimales, plafonds de remise » | ~40 l. |
| S3 | `ApiExceptionHandler` construit la même réponse d'erreur à 4 endroits, et trie les erreurs à 2 endroits | Une fonction `problem(...)` unique ; tri dans `validationError` ; `if` au lieu d'un `when` à une branche ; KDoc courts | ~20 l. |
| S4 | Tests sans valeur ajoutée : `MutableClockTest`, deux tests CA28/CA29 en double, test « Flyway a tout appliqué » (garanti par le démarrage) | Supprimer ; fusionner les tests d'arrondi dans les tableaux existants | ~80 l. |
| S5 | `springdoc` activé explicitement en `dev` (valeurs par défaut) ; KDoc trop longs | Retirer, resserrer | ~10 l. |

### Création de commande (CTT-9)

| # | Constat | Proposition | Gain |
|---|---|---|---|
| C1 | `NewOrder` et `CreateOrderRequestMapper` recopient la requête, alors que le service renvoie déjà un DTO | Supprimer les deux fichiers ; le service reçoit `CreateOrderRequest` | ~30 l., 2 fichiers |
| C2 | L'ordre anti-interblocage (produits par id croissant) est garanti par `release` lui-même, mais par l'appelant pour `reserve` | `reserve(quantities: Map)` symétrique de `release`, tri interne | invariant à un seul endroit |
| C3 | `Ctt9CreateOrderAcceptanceTest` (599 l.) répète `CreateOrderApiTest` et `CreateOrderConcurrencyTest` | Supprimer ; vérifier que chaque cas a son test dev | ~350 l. |
| C4 | `CustomerSnapshot` ne sert qu'à transporter un statut ; `ProductSnapshot.name` n'est jamais lu | `CustomerService.findStatus(id)` ; retirer `name` | ~10 l., 1 fichier |
| C5 | Détails : recherche des produits inconnus, `flushAutomatically` non justifié sur `decrementStock`, KDoc de `Order` chargés de numéros de décision, constantes publiques, tests unitaires en double | Simplifier une à une | ~40 l. |

### Consultation et liste (CTT-15, CTT-16)

| # | Constat | Proposition | Gain |
|---|---|---|---|
| L1 | La liste lit ses paramètres avec un `DataBinder` construit à la main, une valeur de repli artificielle et un validateur injecté | Lecture des trois paramètres en texte, puis validation manuelle courte qui cumule les erreurs (`CustomerOrdersQuery.parse`) ; suppression du gestionnaire `BindException` ajouté pour CTT-16 | ~40 l. |
| L2 | Deux mécanismes de comptage SQL dans les tests (`SqlStatementRecorder` et statistiques Hibernate) | Tout passer par `SqlStatementRecorder` | ~15 l. |
| L3 | **Trou de test** : le paramètre répété (`?size=1&size=2` → 400, C14) n'est pas testé | Ajouter le cas | +2 l. |
| L4 | `Ctt15GetOrderAcceptanceTest` répète `GetOrderApiTest` | Supprimer ; reporter son seul cas propre | ~150 l. |
| L5 | KDoc « as stored at creation » faux depuis la confirmation et l'annulation ; double `map` ; boucles de test inutiles | Corriger | ~10 l. |

### Transverse

| # | Constat | Proposition |
|---|---|---|
| T1 | `assertProblem` et `postOrder` copiés dans 6 à 8 classes de test | Un fichier `support/ApiTestSupport.kt` |

## Écarts de comportement signalés

1. **L1** : l'analyse actuelle accepte `0x10` ou ` 5 ` comme nombres. La lecture manuelle les refuserait (400). Aucune règle ni aucun test ne couvre ces formes.
2. **Validateur de doublons (C5, proposition du reviewer)** : alléger le validateur ferait disparaître les identifiants en double du message d'erreur. L'IA **ne le recommande pas**, car ce serait un changement de contrat pour un gain de 12 lignes.
3. **`REPEATABLE_READ` de la liste** : le reviewer le juge retirable. L'IA **ne le recommande pas** : c'est un choix validé par Dan en CTT-16 (une ligne, un comptage toujours juste).

## Décisions de Dan (2026-12-16)

- Recommandations de l'IA validées : suppression des tests d'acceptation de CTT-8, CTT-9 et CTT-15 (cas propres reportés dans les tests du dev, traçabilité par les rapports de recette) ; refus des nombres hexadécimaux ou entourés d'espaces accepté (L1) ; validateur de doublons et `REPEATABLE_READ` conservés.
- Découpage validé : CTT-20 (socle et prix), CTT-21 (création), CTT-22 (consultation et liste), traités l'un après l'autre. Cet audit sert de story à chaque ticket ; critère commun : comportement et contrat inchangés, build et collection Postman verts.
