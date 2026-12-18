# reviewer : Audit simplicité socle et prix (2026-12-16)


---

**Agent principal** · 2026-12-16 03:15 UTC

Audit de SIMPLICITÉ (lecture seule, ne modifie rien) sur la branche develop à jour, périmètre : le socle (CTT-7) et le calcul des prix (CTT-8). Fichiers : build.gradle.kts, docker-compose.yml, application*.yaml, Application.kt, le module `shared` (BusinessException, ApiExceptionHandler), `order/pricing/*`, `customer/CustomerStatus.kt`, et leurs tests (support/*, tests de pricing, ModularityTest).

Contexte : le lead Dan a fait simplifier les dernières fonctionnalités (confirmation CTT-10 après révision C15b, annulation CTT-11, verrous CTT-18/19). Modèle de simplicité à prendre comme référence : `Order.confirm` / `Order.cancel` et `OrderService.confirmOrder` / `cancelOrder` (quelques lignes lisibles, gardes successives, exceptions métier centralisées). Objectif de Dan : trouver dans le code PLUS ANCIEN les incohérences, le code en trop, les abstractions inutiles, les commentaires/KDoc obsolètes ou trop longs, les tests redondants ou sur-ingéniérés, et proposer comment le rendre aussi simple que les dernières fonctionnalités. Sources de règles : docs/decisions.md, docs/sujet-regles-visibles.md, CLAUDE.md (ne lis pas le PDF). Toute simplification doit garder le comportement et le contrat ; signale toute proposition qui changerait un comportement.

Pour chaque constat : fichier:ligne, catégorie (incohérence / code en trop / complexité inutile / doc obsolète / test redondant), gravité (importante / mineure), proposition concrète (extrait avant → après si court), gain (lignes retirées approx.), risque. Classe par gravité. Évite le style pur. Termine par ## Rapport au lead (10 lignes max) avec le total estimé de lignes retirables.


**Agent** · 2026-12-16 03:15 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:15 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:17 UTC

# Audit de simplicité : socle (CTT-7) et calcul des prix (CTT-8)

J'ai lu tous les fichiers du périmètre. Je n'ai rien modifié ni exécuté. Le noyau de pricing (`Discounts`, `ShippingFees`, `OrderPricing`, `PricingLine`, `PriceBreakdown`, `Amounts`) est déjà au niveau de `Order.confirm` : court, sans abstraction superflue. Le code en trop se trouve surtout dans les tests, puis dans `ApiExceptionHandler`.

Chemins de base :
- Main : `<projet>/src/main/kotlin/com/carbookr/ordermanagement`
- Test : `<projet>/src/test/kotlin/com/carbookr/ordermanagement`

## Importantes

**1. `acceptance/Ctt8PricingAcceptanceTest.kt` (226 lignes) — test redondant**
- Chaque cas CA1 à CA29 est déjà dans `OrderPricingTest.storySummaryTable`, ligne pour ligne (mêmes valeurs).
- Les cas de rejet (quantité, prix, poids) sont dans `PricingLineTest`. Les seuils et arrondis sont dans `DiscountsTest` et `ShippingFeesTest`.
- Son CA30 (lignes 156-171) est plus faible que `PriceBreakdownInvariantTest` : il recopie la formule du total, alors que l'autre test l'évite expressément.
- Seul comportement non couvert ailleurs : « montants à 2 décimales avec entrées `50` et `0.5` » (lignes 202-205).
- Proposition : supprimer le fichier et ajouter une ligne au tableau de `OrderPricingTest` : `arguments("29b", STANDARD, FRANCE, listOf(line(1, "50", "0.5")), "50.00", "0.00", "50.00", "0.00", "0.00", "50.00")`.
- Gain : environ 222 lignes.
- Risque : `docs/recette/CTT-8-remises-frais-port.md` (ligne 5) cite ce fichier comme trace de recette. C'est l'écriture indépendante du testeur, donc la redondance est voulue. Il faut mettre à jour le doc, et Dan doit trancher.

**2. `order/pricing/PriceBreakdownInvariantTest.kt` (84 lignes, 99 cas) — complexité inutile**
- Ce test est de type propriété, avec une matrice 3×3×11. Presque tout est déjà garanti ailleurs :
  - Échelle à 2 décimales : `OrderPricingTest`, car `PriceBreakdown.equals` compare l'échelle.
  - Plafonds de remise : `DiscountsTest`.
  - Port gratuit en France au-delà de 150 : `ShippingFeesTest`.
  - « Port indépendant du statut » : trivial, puisque `shippingFee` ne reçoit pas le statut.
  - « Total jamais négatif » : inatteignable avec les règles visibles (déjà dit dans `OrderPricing`).
- Proposition : retirer les blocs lignes 42-51 (port et statut, gratuité) et ne garder que « montants ≥ 0 et 2 décimales » et les plafonds, ce qui donne environ 45 lignes. Ou supprimer le fichier si Dan juge que CA30 est couvert par la structure.
- Gain : 35 à 84 lignes.
- Risque : CA30 perd sa trace dédiée. Il y a donc un arbitrage avec la proposition 1, car l'un des deux CA30 doit rester.

**3. `ApiExceptionHandler.kt` — duplication de construction de `ProblemDetail`**
- Quatre endroits répètent « `forStatusAndDetail` + `setProperty(CODE)` + `ResponseEntity.status(...).body` » (lignes 32-35, 47-52, 108-110, 156-159).
- `handleBusinessException` est le seul cas avec propriétés en plus.
- Avant → après :
  ```kotlin
  private fun problem(status: HttpStatus, code: String, detail: String?, properties: Map<String, Any> = emptyMap()) =
      ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail).also {
          it.setProperty(CODE, code); properties.forEach(it::setProperty) })
  ```
  Les quatre handlers deviennent 1 ou 2 lignes. `validationError` passe `mapOf("errors" to errors)`, et le type de retour `ResponseEntity<Any>` impose un petit cast ou un générique.
- Gain : environ 10 lignes, et un seul endroit pour la forme de l'erreur.
- Risque : faible. Les 5 tests de `ApiExceptionHandlerTest` et les tests d'API couvrent le contrat.

## Mineures

**4. `ApiExceptionHandler.kt:67 et :91` — tri dupliqué**
- Le `.sortedWith(compareBy(FieldError::field, FieldError::message))` est copié deux fois. Proposition : le faire une seule fois dans `validationError(errors)`, via `errors.sortedWith(...)`.
- Gain : 2 lignes et 1 duplication. Comportement identique : les cas à un seul élément ne changent pas.
- Risque : nul.

**5. `ApiExceptionHandler.kt:129-132` — `when` à une seule condition**
- `when { cond -> A; else -> B }` s'écrit mieux en `if`. Avant → après : `if (statusCode.value() == 400) "VALIDATION_ERROR" else HttpStatus.resolve(...)?.name ?: ...`.
- Gain : 2 lignes.
- Risque : nul.

**6. `ApiExceptionHandler.kt:28 et :13` — alias d'import**
- Le `import ... FieldError as SpringFieldError` n'existe que pour éviter un conflit de nom avec le `data class FieldError` interne. Proposition : renommer le nôtre `InvalidField`. Le JSON expose `field` et `message`, jamais le nom de la classe.
- Gain : 1 ligne et plus de lisibilité.
- Risque : nul.

**7. `ApiExceptionHandler.kt:167-172` — branche `null` fusionnable**
- `targetType == null -> "has an invalid value"` répète le `else`. Proposition : `targetType?.isEnum == true` pour l'enum, et `targetType in INTEGER_TYPES` fonctionne avec `null`.
- Gain : 1 ligne.
- Risque : nul. Comportement identique.

**8. `ApiExceptionHandler.kt:38-43` — KDoc trop long**
- Le KDoc fait 5 lignes pour un filet de sécurité. Proposition : « Safety net: confirmation, cancellation and the expiry job lock the order (C20-W4), so no known path produces this conflict. Message assumes Order is the only `@Version` entity. »
- Gain : 2 lignes.
- Risque : nul.

**9. `support/MutableClockTest.kt` (44 lignes) — test redondant**
- Ce test vérifie un helper de test (`MutableClock`), déjà exercé par une dizaine de tests Spring et de concurrence. Les quatre tests sont triviaux (getter, `plus`, setter, UTC).
- Proposition : supprimer le fichier.
- Gain : 44 lignes.
- Risque : quasi nul. Garder au plus `withZone` si Dan veut tracer la levée d'exception.

**10. `order/pricing/OrderPricingTest.kt:50-70` — test redondant**
- Les deux `@Test` CA28 et CA29 réexpriment les lignes `"28"` et `"29"` du tableau, avec les mêmes valeurs (97.50, 4.00, 96.62 ; 60.00, 2.00, 62.00). Seuls les commentaires « pourquoi » apportent quelque chose.
- Proposition : supprimer les deux tests et reporter leurs commentaires sur les lignes du tableau.
- Gain : environ 20 lignes.
- Risque : nul.

**11. `order/pricing/DiscountsTest.kt:43-62` et `OrderPricingTest` — test redondant**
- Les 7 cas d'arrondi (CA26/27/5/6/9b, plus 4.88 et 150.01) sont déjà dans le tableau du story : CA26, CA27, CA28 (4.88), CA16 (150.01), CA5/6/9b.
- Proposition : fusionner les tests d'arrondi dans les deux méthodes paramétrées existantes et retirer deux méthodes.
- Gain : environ 12 lignes.
- Risque : très faible.

**12. `ApplicationIntegrationTest.kt:35-41` — test redondant**
- « Flyway has applied every known migration » est déjà garanti : le contexte Spring ne démarre pas si une migration échoue (`ddl-auto: validate` et Flyway s'exécutent au démarrage). Les tests de seed ensuite prouvent aussi que V1 et V2 ont tourné.
- Proposition : supprimer ce test et ses imports (`Flyway`, `MigrationState`, le champ).
- Gain : environ 10 lignes.
- Risque : faible.

**13. `ApplicationIntegrationTest.kt:43-64` — trois tests fusionnables**
- Les tests « 3 clients », « 5 produits » et « produit 5 stock 2 » valident des données seed. Proposition : un seul test ou deux, ce qui est cosmétique.
- Gain : environ 8 lignes.
- Risque : nul.

**14. `application-dev.yaml:8-12` — configuration en trop**
- `springdoc.api-docs.enabled: true` et `swagger-ui.enabled: true` sont les valeurs par défaut de springdoc. Seul le profil `prod` a besoin du `false`.
- Proposition : retirer le bloc `springdoc` du profil dev.
- Gain : 5 lignes.
- Risque : nul. `ApplicationIntegrationTest.openapi documentation is served` le prouvera.

**15. `support/TestcontainersConfiguration.kt:9-15` et `shared/BusinessException.kt:5-8` — KDoc trop long**
- Le KDoc de `TestcontainersConfiguration` fait 7 lignes pour dire « conteneur singleton partagé, non arrêté par le contexte ». Il tient en 2 lignes.
- Même chose pour `BusinessException` : « Lives at the root of shared so every module can extend it without seeing the error handler » est utile, mais le `(C11)` et la description de `properties` sont redondants avec la signature.
- Gain : environ 6 lignes au total.
- Risque : nul.

**16. `order/pricing/OrderPricing.kt:16-17` — commentaire à resserrer**
- Le plancher à zéro est requis par A7b, donc il reste. Proposition : un commentaire d'une ligne : `// A7b: floor, unreachable with the visible rules.`
- Gain : 1 ligne.
- Risque : nul.

**17. `PricingLineTest.kt:20-42` — assertions de message trop précises**
- Les trois tests paramétrés comparent `withMessage("quantity must be >= 1, was $quantity")` mot pour mot. Ce message n'est pas un contrat d'API : `PricingLine` est interne et ne voit jamais le client.
- Proposition : `isThrownBy { ... }` seul, sans `withMessage`. Les messages restent utiles au debug mais ne doivent pas casser un test.
- Gain : 0 ligne, mais moins de fragilité. À arbitrer par Dan.
- Risque : nul.

**18. `docker-compose.yml:4-6` et `:21-22` — répétition**
- Le texte `:?set X in .env (see .env.example)` est répété 5 fois. Proposition : `${POSTGRES_DB:?missing, see .env.example}`.
- Gain : aucune ligne, seulement du bruit visuel. Ignorable.

## Ce qui est déjà simple (rien à toucher)

- `Discounts`, `ShippingFees`, `OrderPricing`, `PricingLine`, `PriceBreakdown`, `Amounts`, `ShippingZone`, `CustomerStatus`. Les `when` sont exhaustifs, les constantes nommées et les KDoc courts.
- `ClockConfig`, `Application.kt`, `ModularityTest`, `ProdProfileIntegrationTest`, `ApiExceptionHandlerTest`.
- `build.gradle.kts`. Je n'ai pas pu vérifier sans compiler que `-Xemit-jvm-type-annotations` est nécessaire (il ne l'est probablement pas, mais ne le retirez qu'après un `./gradlew build`).

## Propositions qui changeraient un comportement

Aucune des propositions ci-dessus ne change le comportement ni le contrat.

## Rapport au lead

- 18 constats : 3 importantes, 15 mineures. Aucun ne change un comportement ni le contrat.
- Le noyau du pricing est déjà au niveau de référence. Le surplus est dans les tests (environ 85 % du gain) et dans `ApiExceptionHandler`.
- Les trois plus importantes : (1) supprimer `Ctt8PricingAcceptanceTest.kt` (environ 222 lignes) et reporter son seul cas utile dans `OrderPricingTest` ; (2) resserrer ou supprimer `PriceBreakdownInvariantTest.kt` (35 à 84 lignes) ; (3) factoriser la construction de `ProblemDetail` dans `ApiExceptionHandler` (environ 10 lignes et un seul endroit pour la forme de l'erreur).
- Total estimé de lignes retirables : environ 390 (tests environ 330, `main` et config environ 60), et environ 340 sans supprimer l'invariant.
- Point de décision pour Dan : la suppression du test d'acceptation du testeur demande de mettre à jour `docs/recette/CTT-8-remises-frais-port.md`. CA30 doit garder une seule trace.
- Après les modifications : lancer `./gradlew build` (Docker requis) avant de commiter.
