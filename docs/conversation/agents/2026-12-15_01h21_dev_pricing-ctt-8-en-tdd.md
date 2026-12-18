# dev : Pricing CTT-8 en TDD (2026-12-15)


---

**Agent principal** · 2026-12-15 01:21 UTC

Story CTT-8 — calcul des remises et des frais de port. Branche active : feature/CTT-8-remises-frais-port (ne change pas de branche, ne commite pas). Répertoire : <projet>.
Story validée par le lead : docs/stories/CTT-8-remises-frais-port.md (sections 3, 4 et 8 en particulier). Lis aussi CLAUDE.md et docs/decisions.md (A2, A3, A4, A7, A7b, A7c, architecture).
JDK 21 : /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home (le JDK par défaut est 17). Docker est démarré.

## Périmètre
Domaine pur, Kotlin sans Spring ni JPA, dans le paquet com.carbookr.ordermanagement.order.pricing (module `order`, sous-paquet `pricing`). Rien d'autre : pas d'entité, pas de contrôleur, pas de service Spring, pas de migration (c'est CTT-9).
Éléments attendus (noms indicatifs, garde-les simples) :
- les enums CustomerStatus (STANDARD, PREMIUM, VIP) et ShippingZone (FRANCE, EUROPE, WORLD) si nécessaires au calcul. Attention à l'architecture : CustomerStatus appartient conceptuellement au module `customer`. Pour ce ticket, ne crée PAS le module customer : choisis la solution la plus simple qui ne crée pas de dépendance interdite, et explique ton choix dans le rapport (le lead tranchera, et CTT-9 pourra l'ajuster) ;
- une ligne d'entrée de calcul (quantité, prix unitaire, poids unitaire) ;
- un résultat PriceBreakdown (subtotal, customerDiscount, volumeDiscount, shippingFee, total), montants BigDecimal à 2 décimales, remises positives ;
- le calcul des remises, le calcul des frais de port, et l'assemblage en un point d'entrée unique. Pas d'interface ni de stratégie tant qu'une seule implémentation existe ; constantes nommées pour taux et seuils ; `when` exhaustif sur les enums.
- garde `max(0, total)` commentée comme invariant (A7b).

## Tests (TDD obligatoire)
- Tests unitaires purs (sans contexte Spring), paramétrés (@ParameterizedTest + @CsvSource ou @MethodSource) construits DIRECTEMENT à partir du tableau de la section 4 de la story (les 32 lignes), plus le test d'invariant CA30 (total ≥ 0 et total = AC − RV + port sur un jeu statut × zone × poids × montants).
- Tests séparés et lisibles pour les remises et pour les frais de port si cela clarifie les cas limites.
- Comparaisons de montants : vérifie aussi l'échelle (2 décimales), pas seulement la valeur (compareTo) — A7c exige 2 décimales.
- Garde dans ton rapport une trace rouge → vert par comportement (remise client, remise volume, port FRANCE, livraison offerte, port EUROPE/WORLD, arrondi, plusieurs lignes, invariant).

## Fin
`./gradlew clean build` vert (les 14 tests existants doivent rester verts, y compris ModularityTest).
Termine par « ## Rapport au lead » : fichiers créés, traces TDD, choix non couverts par la story (notamment l'emplacement de CustomerStatus), nombre de tests et résultat du build.


**Agent** · 2026-12-15 01:21 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-8-remises-frais-port.md


**Agent** · 2026-12-15 01:21 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-15 01:21 UTC

> *Outil `Bash`* : List source files and build config


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Bash`* : Read existing test style


**Agent** · 2026-12-15 01:22 UTC

Je commence par le comportement « remise client » : test d'abord.


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/DiscountsTest.kt


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/CustomerStatus.kt


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/Discounts.kt


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Bash`* : Run pricing tests (expect red)


**Agent** · 2026-12-15 01:22 UTC

Rouge (NotImplementedError). Code minimal : taux par statut, mise à l'échelle exacte (pas encore d'arrondi).


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/Discounts.kt


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Bash`* : Run pricing tests (expect green)


**Agent** · 2026-12-15 01:22 UTC

Vert. Comportement suivant : remise volume (seuil strict > 100 sur le montant après remise client).


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/DiscountsTest.kt


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/Discounts.kt


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Bash`* : Run pricing tests (expect red)


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/Discounts.kt


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/Discounts.kt


**Agent** · 2026-12-15 01:22 UTC

> *Outil `Bash`* : Run pricing tests (expect green)


**Agent** · 2026-12-15 01:23 UTC

Vert. Comportement suivant : arrondi HALF_UP au centime (cas demi-centime de CA5, CA6, CA26, CA27, CA28).


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/DiscountsTest.kt


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Bash`* : Run pricing tests (expect red on rounding)


**Agent** · 2026-12-15 01:23 UTC

Rouge (`ArithmeticException: Rounding necessary`). J'ajoute l'arrondi HALF_UP centralisé.


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/Money.kt


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/Discounts.kt


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Bash`* : Run pricing tests (expect green)


**Agent** · 2026-12-15 01:23 UTC

Vert. Comportement suivant : port FRANCE selon le poids.


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingFeesTest.kt


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingZone.kt


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingFees.kt


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Bash`* : Run pricing tests (expect red)


**Agent** · 2026-12-15 01:23 UTC

Rouge. Implémentation FRANCE seule (EUROPE/WORLD restent `TODO()` jusqu'à leur test).


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingFees.kt


**Agent** · 2026-12-15 01:23 UTC

> *Outil `Bash`* : Run pricing tests (expect green)


**Agent** · 2026-12-15 01:24 UTC

Vert. Comportement suivant : livraison offerte en France si sous-total brut > 150.


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingFeesTest.kt


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Bash`* : Run pricing tests (expect red)


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Bash`* : Show assertion failure message


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingFees.kt


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingFees.kt


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Bash`* : Run pricing tests (expect green)


**Agent** · 2026-12-15 01:24 UTC

Vert. Comportement suivant : port EUROPE / WORLD (kilo entamé, jamais offert).


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingFeesTest.kt


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Bash`* : Run pricing tests (expect red)


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingFees.kt


**Agent** · 2026-12-15 01:24 UTC

> *Outil `Bash`* : Run pricing tests (expect green)


**Agent** · 2026-12-15 01:25 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/PricingLine.kt


**Agent** · 2026-12-15 01:25 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/PriceBreakdown.kt


**Agent** · 2026-12-15 01:25 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricing.kt


**Agent** · 2026-12-15 01:25 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricingTest.kt


**Agent** · 2026-12-15 01:25 UTC

> *Outil `Bash`* : Run pricing tests (expect red)


**Agent** · 2026-12-15 01:25 UTC

Rouge (34 échecs : 32 lignes du tableau + CA28 + CA29). Implémentation de l'assemblage.


**Agent** · 2026-12-15 01:25 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricing.kt


**Agent** · 2026-12-15 01:25 UTC

> *Outil `Bash`* : Run pricing tests (expect green)


**Agent** · 2026-12-15 01:25 UTC

Vert. Dernier comportement : invariant CA30 sur un jeu statut × zone × poids × montants × quantités.


**Agent** · 2026-12-15 01:26 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/PriceBreakdownInvariantTest.kt


**Agent** · 2026-12-15 01:26 UTC

> *Outil `Bash`* : Run pricing tests including invariant


**Agent** · 2026-12-15 01:26 UTC

L'invariant passe directement, car il a été écrit après le code. Pour prouver qu'il discrimine bien, je fais une mutation temporaire (port soustrait au lieu d'être ajouté).


**Agent** · 2026-12-15 01:26 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricing.kt


**Agent** · 2026-12-15 01:26 UTC

> *Outil `Bash`* : Run invariant test against mutant (expect red)


**Agent** · 2026-12-15 01:26 UTC

Rouge sur le mutant (828/1080 échecs ; on voit même le plancher `max(0, …)` se déclencher, « but was: 0.00 »). Je restaure le code.


**Agent** · 2026-12-15 01:26 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricing.kt


**Agent** · 2026-12-15 01:26 UTC

> *Outil `Bash`* : Run full clean build and summarize test counts


**Agent** · 2026-12-15 01:27 UTC

> *Outil `Bash`* : Show working tree status


**Agent** · 2026-12-15 01:27 UTC

## Rapport au lead

**Résultat** : le calcul des remises et des frais de port est en place, en Kotlin pur sans Spring ni JPA, dans `order.pricing`. `./gradlew clean build` passe en 20 s : 1 166 tests, tous verts. Les 14 tests existants restent verts, y compris `ModularityTest`. Rien n'a été commité.

**Fichiers créés** dans `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/` :
- `CustomerStatus.kt`, `ShippingZone.kt` (les deux enums) ;
- `PricingLine.kt` (ligne d'entrée) et `PriceBreakdown.kt` (résultat) ;
- `Money.kt` (arrondi au centime HALF_UP et zéro à 2 décimales) ;
- `Discounts.kt` (remises) et `ShippingFees.kt` (frais de port) ;
- `OrderPricing.kt` : point d'entrée unique `price(status, zone, lines)`, avec la garde `max(0, total)` commentée comme invariant.

**Tests** dans `.../src/test/kotlin/com/carbookr/ordermanagement/order/pricing/` :
- `DiscountsTest` : 17 tests ;
- `ShippingFeesTest` : 21 tests ;
- `OrderPricingTest` : 34 tests (les 32 lignes du tableau de la section 4, plus CA28 et CA29 à part) ;
- `PriceBreakdownInvariantTest` (CA30) : 1 080 combinaisons de statut, zone, quantité, prix et poids.

Les comparaisons de montants utilisent `isEqualTo(BigDecimal("x.xx"))`, qui vérifie la valeur et le nombre de décimales.

**Traces rouge → vert** (un passage au rouge par comportement, chacun suivi du vert) :

| Comportement | Rouge | Vert |
|---|---|---|
| Remise client | 4/4 en échec (NotImplementedError) | 4/4 |
| Remise volume | « 10 tests completed, 6 failed » | tous verts |
| Arrondi | 7 en échec : `ArithmeticException` à `DiscountsTest.kt:50/60` (l'étape précédente faisait `setScale(2)` sans mode d'arrondi) | `roundToCents()` HALF_UP |
| Port FRANCE | 8/8 en échec | 8/8 |
| Livraison offerte | « expected: 0.00 but was: 2.00 », 3 en échec | tous verts |
| Port EUROPE/WORLD | 8/8 en échec | 8/8 |
| Assemblage + plusieurs lignes (CA28, CA29) | « 72 tests completed, 34 failed » | tous verts |

Pour l'invariant CA30, le test était vert dès sa première exécution, car je l'ai écrit après le code. Je n'ai donc pas de vrai rouge pour ce comportement. Pour vérifier qu'il détecte bien une erreur, j'ai inversé temporairement le signe du port dans le code : 828 cas sur 1 080 ont échoué (« [total = AC - RV + shipping] expected: 2.01 but was: 0.00 »). On y voit même le plancher `max(0, …)` se déclencher. J'ai ensuite rétabli le code.

**Points à valider par toi** :
1. **Emplacement de `CustomerStatus`** : je l'ai mis dans `order.pricing`. C'est la solution la plus simple qui ne crée ni le module `customer` ni aucune dépendance interdite. Limite : `customer` ne pourra pas réutiliser ce type, puisqu'il n'a pas le droit de dépendre de `order`. Pour CTT-9, je propose de le déplacer à la racine de `customer`, ce qu'autorise l'Option A (`order` → `customer`), et `pricing` l'importera. `ShippingZone` reste dans `order`, ce qui est cohérent avec A1.
2. **Montant après remise client** : la section 1 de la story le cite comme sortie, mais ta liste de champs ne l'inclut pas. Je ne l'ai pas ajouté à `PriceBreakdown` ; les tests le recalculent (sous-total − remise client). À trancher pour le JSON de CTT-9.
3. **Classes simples plutôt que `data class`** pour `PricingLine` et `PriceBreakdown`, car la règle réserve les `data class` aux DTO. Conséquence : pas d'égalité par valeur entre deux résultats.
4. **`object` sans état** pour `Discounts`, `ShippingFees` et `OrderPricing` : ce sont des fonctions pures, sans interface. CTT-9 pourra les appeler directement.


**Agent** · 2026-12-15 01:43 UTC

Je commence par le point 2 (TDD) : tests de validation de `PricingLine` d'abord.


**Agent** · 2026-12-15 01:43 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/PricingLineTest.kt


**Agent** · 2026-12-15 01:43 UTC

> *Outil `Bash`* : Run PricingLine validation tests (expect red)


**Agent** · 2026-12-15 01:43 UTC

Rouge (« Expecting code to raise a throwable », 6/6). Implémentation du `require` dans `init`, avec passage en `data class` (point 7).


**Agent** · 2026-12-15 01:43 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/PricingLine.kt


**Agent** · 2026-12-15 01:43 UTC

> *Outil `Bash`* : Run pricing tests (expect green)


**Agent** · 2026-12-15 01:43 UTC

Vert. Point 3 : test d'abord pour `amount` et `weightKg`.


**Agent** · 2026-12-15 01:43 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/PricingLineTest.kt


**Agent** · 2026-12-15 01:43 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/PricingLineTest.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/PricingLine.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Bash`* : Run PricingLine tests (expect red)


**Agent** · 2026-12-15 01:44 UTC

Rouge. J'applique maintenant les points 3 à 7 dans le code de production.


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/PricingLine.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Bash`* : Rename Money.kt to Amounts.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/PriceBreakdown.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/Discounts.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/Discounts.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Write`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/ShippingFees.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricing.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Read`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricing.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricing.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Edit`* : <projet>/src/main/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricing.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Bash`* : Check no method arithmetic left; run pricing tests


**Agent** · 2026-12-15 01:44 UTC

Vert. Point 7 côté tests : la table compare désormais un `PriceBreakdown` entier, ce qui est plus lisible. La colonne AC est vérifiée à part.


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricingTest.kt


**Agent** · 2026-12-15 01:44 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricingTest.kt


**Agent** · 2026-12-15 01:45 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/OrderPricingTest.kt


**Agent** · 2026-12-15 01:45 UTC

> *Outil `Write`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/PriceBreakdownInvariantTest.kt


**Agent** · 2026-12-15 01:45 UTC

> *Outil `Bash`* : Run pricing tests with new invariant test


**Agent** · 2026-12-15 01:45 UTC

> *Outil `Bash`* : Add half-cent rounding tolerance and rerun


**Agent** · 2026-12-15 01:45 UTC

Vert (99 cas). Je casse volontairement la règle de remise volume (taux passé à 6 %) pour vérifier que la borne échoue.


**Agent** · 2026-12-15 01:45 UTC

> *Outil `Bash`* : Mutate volume rate, run invariant test, restore


**Agent** · 2026-12-15 01:45 UTC

Rouge sur le mutant, avec un message clair, puis restauration. Une seconde mutation, sur la livraison offerte (seuil comparé au montant après remises), pour vérifier la borne « port FRANCE ».


**Agent** · 2026-12-15 01:45 UTC

> *Outil `Bash`* : Mutate free shipping threshold, run invariant test, restore


**Agent** · 2026-12-15 01:46 UTC

Code restauré. Build complet.


**Agent** · 2026-12-15 01:46 UTC

> *Outil `Bash`* : Run clean build and summarize tests


**Agent** · 2026-12-15 01:46 UTC

## Rapport au lead

**Résultat** : les 7 corrections sont appliquées, sans commit. `./gradlew clean build` passe en 22 s avec 192 tests, tous verts (dont `ModularityTest` et les 14 tests existants).

1. **Test d'invariant** (`PriceBreakdownInvariantTest`) : la grille passe à 99 cas (11 lignes × 3 statuts × 3 zones). La recopie de la formule du total et le contrôle de déterminisme sont supprimés. Les cinq bornes demandées sont vérifiées, en `assertThat` simples avec message `as(...)` contenant le détail calculé, sans `assertSoftly`.
   - **Point à valider** : à ma première exécution, les bornes de remise échouaient sur le code déjà validé, alors que le code était juste. L'arrondi HALF_UP peut dépasser le taux exact d'un demi-centime : c'est le cas CA27, 100,10 × 5 % = 5,005 → 5,01. J'ai donc mis « ≤ taux × base + 0,005 » au lieu d'une borne stricte.
   - **Remise volume cassée** (taux passé à 6 %) : 54 cas sur 99 échouent, avec le message « [volume discount is at most 5 % … in PriceBreakdown(subtotal=100.10, …, volumeDiscount=6.01, …)] Expecting actual: 6.01 to be less than or equal to: 5.0100 ». Code rétabli.
   - **Livraison offerte cassée** (seuil doublé) : 6 cas sur 99 échouent, avec le message « shipping is free in France when the subtotal is above 150 in PriceBreakdown(subtotal=150.01, …, shippingFee=4.00, …) ». Code rétabli.
2. **Contrôles de `PricingLine`** : trois `require` dans le bloc `init`, avec des messages explicites, par exemple « quantity must be >= 1, was 0 ».
   - Rouge : « Expecting code to raise a throwable », 6 tests sur 6 en échec. Vert après les `require`.
3. **Tell, don't ask** : `PricingLine` expose `amount` et `weightKg`, et `OrderPricing` les somme.
   - Rouge (NotImplementedError, 1 test en échec), puis vert.
4. `ShippingFees.shippingFee(zone, grossSubtotal, totalWeightKg)` : paramètre renommé.
5. Opérateurs `*`, `+`, `-` partout ; il ne reste aucun `.multiply`, `.add` ou `.subtract` sur des montants. Le plancher A7b s'écrit désormais `maxOf(…, ZERO_AMOUNT)`.
6. `Money.kt` est renommé `Amounts.kt`.
7. `PricingLine` et `PriceBreakdown` sont en `data class`. Le test du tableau compare maintenant un `PriceBreakdown` entier, qui vérifie aussi les 2 décimales ; la colonne AC est vérifiée à part. Je n'ai pas modifié `CLAUDE.md` : il apparaît modifié dans `git status`, avec `.claude/agents/*`, `docs/decisions.md` et `docs/journal-agents.md`, mais ces changements ne viennent pas de moi.

Nouveau fichier : `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/pricing/PricingLineTest.kt` (7 tests).

Répartition des tests :

| Classe de test | Tests |
|---|---|
| `DiscountsTest` | 17 |
| `ShippingFeesTest` | 21 |
| `OrderPricingTest` | 34 |
| `PricingLineTest` | 7 |
| `PriceBreakdownInvariantTest` | 99 |
| Tests existants | 14 |
