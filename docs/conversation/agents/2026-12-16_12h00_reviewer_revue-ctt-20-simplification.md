# reviewer : Revue CTT-20 simplification (2026-12-16)


---

**Agent principal** · 2026-12-16 12:00 UTC

Revue COURTE de CTT-20 (simplification du socle et du calcul des prix) sur la branche feature/CTT-20-simplification-socle-prix, non commitée (`git diff develop` + fichiers non suivis ; ignore docs/journal-agents.md et docs/audit-simplification.md, écrits par le lead). Spécification : docs/audit-simplification.md (S1-S5, T1, « Décisions de Dan »). Règle : comportement et contrat inchangés. Build revérifié : 456 tests (600 avant), 0 échec ; Postman 24/24. Ne modifie rien.

Vérifie surtout :
1. **Aucune couverture perdue** : pour chaque test supprimé (Ctt8PricingAcceptanceTest entier, MutableClockTest, CA28/CA29 d'OrderPricingTest, test Flyway, contrôles retirés de PriceBreakdownInvariantTest, tableaux fusionnés de DiscountsTest), le test qui le couvre encore existe-t-il vraiment ? Signale tout cas réellement perdu.
2. `ApiExceptionHandler` : la fonction unique `problem(...)` produit exactement les mêmes réponses (statut, `code`, `detail`, propriétés, `errors` triées) ; passage à `ResponseEntity<Any>` sans effet sur le JSON ni sur OpenAPI ; `InvalidField` sérialisé `field`/`message`.
3. `ApiTestSupport` : les helpers partagés n'affaiblissent aucune assertion ; pas de couplage gênant.
4. Retrait de `-Xemit-jvm-type-annotations` et du bloc springdoc dev : sans effet (Swagger toujours servi en dev, désactivé en prod) ?
5. Est-ce vraiment plus simple ? Tout résidu ou nouvelle complexité.

Classe : bloquante / importante / mineure, fichier:ligne. ## Rapport au lead (6 lignes max).


**Agent** · 2026-12-16 12:00 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 12:00 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 12:00 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 12:00 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 12:00 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 12:03 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 12:03 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 12:03 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 12:05 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 12:05 UTC

Je n'ai trouvé aucun point bloquant ni important. La revue s'appuie sur la lecture du diff et du code. Je n'ai pas relancé le build : je m'appuie sur vos 456 tests verts et sur Postman 24/24.

## 1. Couverture perdue : aucune
- **`Ctt8PricingAcceptanceTest`**
  - Les 32 lignes du tableau de la story sont dans `OrderPricingTest.storySummaryTable`. J'ai compté 33 `arguments(`, soit 32 + « 1 unscaled », qui reprend le cas `50` / `0.5`. Les CA28 et CA29 y sont aussi, avec leurs commentaires.
  - Les cas « Implicite » (quantité, prix, poids refusés) sont dans `PricingLineTest`. Les messages d'erreur y sont même vérifiés.
  - Les CA11 à CA24 sont dans `ShippingFeesTest` et dans le tableau.
  - CA30 reste dans `PriceBreakdownInvariantTest`, avec 99 cas.
- **CA28 et CA29 d'`OrderPricingTest`** : ils sont devenus des lignes du tableau, et `ShippingFeesTest` les référence aussi (poids 2.900 et 1.200). Le test sur `PricingLine` (`amount` et `weightKg`) multiplie par la quantité.
- **`DiscountsTest`** : les tableaux fusionnés gardent toutes les lignes. Les valeurs attendues sont des `BigDecimal` avec échelle, donc les 2 décimales restent contrôlées.
- **`MutableClockTest`** : l'horloge est exercée par tous les tests de réservation, qui l'avancent. Aucun cas propre n'est perdu.
- **Test Flyway** : `ddl-auto=validate` et le seed vérifié dans `ApplicationIntegrationTest` couvrent le démarrage.
- **`PriceBreakdownInvariantTest`** :
  - « Frais de port indépendants du statut » est désormais garanti par la signature de `ShippingFees.shippingFee(zone, subtotal, weight)`, qui n'a pas de paramètre de statut.
  - « Gratuit en France au-dessus de 150 » reste couvert par `ShippingFeesTest` et le tableau (CA16, CA17).

## 2. `ApiExceptionHandler` : réponses identiques
- `problem(...)` produit le même `ProblemDetail`, avec `code` posé avant les autres propriétés. Le statut vient de `ResponseEntity.status(status)`.
- L'ordre des propriétés de `errors` ne change pas.
- Le tri est maintenant fait une seule fois, dans `validationError`. Il s'applique donc aussi à `handleTypeMismatch` et à `handleHttpMessageNotReadable`, mais ces deux cas n'ont qu'une erreur : pas d'effet.
- `ResponseEntity<Any>` : le convertisseur se base sur le type réel du corps, donc le JSON est inchangé. `validationError` renvoyait déjà `ResponseEntity<Any>`.
- OpenAPI : ces handlers n'ont pas de documentation de réponse propre.
- `InvalidField` sérialise bien `field` et `message`. Aucune autre référence à l'ancien `FieldError` imbriqué.
- Dans `invalidValueMessage`, la branche `null` est absorbée par le `else` : même résultat.
- `codeOf` est équivalent.

## 3. `ApiTestSupport` : aucune assertion affaiblie
- `assertProblem` est l'union des 6 anciennes copies : `Location` absent, `title` non vide, et les mots interdits `tools.jackson`, `java.lang`, `SQL`. Elle est plus stricte que chacune.
- **[Mineur] `ApiTestSupport.kt:28`** — `postOrder(customerId, vararg)` assertionne un 201 et partage son nom avec `postOrder(body)`, qui ne le fait pas. Un futur test qui voudrait un échec avec la forme `(customerId, lines)` aurait un 201 forcé sans le voir. Suggestion : renommer la version qui assertionne, par exemple `postOrderCreated`.
- **[Mineur]** Les fonctions d'extension sont globales dans le paquet `support`, avec des noms génériques : `body`, `json`, `createOrder` sur `MockMvc` et sur `MockMvcTester`. Pas de conflit aujourd'hui. Les tests lisent clairement.

## 4. Retraits de configuration : sans effet
- **`-Xemit-jvm-type-annotations`** : aucune annotation de type (`List<@Valid ...>`, `Map<..., @X ...>`) dans `src`. Seuls des `@field:` et des `@Param` sur paramètres sont utilisés.
- **Bloc springdoc de `application-dev.yaml`** : les valeurs sont celles par défaut, soit activé. `application-prod.yaml` désactive toujours `api-docs` et `swagger-ui`. Le profil par défaut est `dev`. Pas de changement.

## 5. Plus simple ?
Oui, et la simplification est cohérente.
- **[Mineur] `docs/recette/CTT-8-remises-frais-port.md:12 et suivantes`** : l'en-tête a été corrigé, mais le tableau cite encore les anciens noms de tests (`CA1 STANDARD aucune remise`…) et la phrase « vérifiés en chaînes (`toPlainString`) ». Ces noms et cette méthode n'existent plus : les tests comparent désormais des `BigDecimal` avec échelle, via les lignes du tableau d'`OrderPricingTest`. Suggestion : remplacer la colonne « Test » par « `OrderPricingTest`, ligne CAn », ou ajouter une note disant que les noms sont historiques.
- **[Mineur] `PriceBreakdownInvariantTest`** : la formule `total = après remise client − remise volume + port` n'est plus vérifiée que sur les 33 lignes du tableau, plus sur les 99 combinaisons. Cela suit l'arbitrage S2 et c'est acceptable. Aucune action requise.

## Rapport au lead
- Remarques : 0 bloquante, 0 importante, 3 mineures.
- Aucune couverture perdue. Les 32 critères de CTT-8 + « 1 unscaled », `PricingLineTest` et `ShippingFeesTest` couvrent tout ce qui a été supprimé.
- `ApiExceptionHandler` : réponses équivalentes (statut, `code`, `detail`, `errors` triées, sérialisation `field`/`message`).
- `ApiTestSupport` n'affaiblit rien : c'est l'union, donc plus strict. Le retrait du flag Kotlin et du bloc springdoc dev est sans effet.
- Les 3 remarques mineures, par ordre : tableau de la recette CTT-8 avec des noms de tests périmés, `postOrder` qui assertionne sans le dire dans son nom, extensions globales génériques.
