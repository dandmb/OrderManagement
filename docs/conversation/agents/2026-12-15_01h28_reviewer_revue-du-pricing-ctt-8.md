# reviewer : Revue du pricing CTT-8 (2026-12-15)


---

**Agent principal** · 2026-12-15 01:28 UTC

Revue de CTT-8 (calcul des remises et des frais de port), branche feature/CTT-8-remises-frais-port, répertoire <projet>.
Fichiers à relire (non suivis, lis-les directement) : src/main/kotlin/com/carbookr/ordermanagement/order/pricing/*.kt et src/test/kotlin/com/carbookr/ordermanagement/order/pricing/*.kt. Référence : docs/stories/CTT-8-remises-frais-port.md (story validée, avec réponses du lead en section 8) et docs/decisions.md (A2, A3, A4, A7, A7b, A7c, architecture).
Le lead a déjà vérifié : build vert (1166 tests) et les 32 montants du tableau de la story recalculés indépendamment. Ne relance le build que si nécessaire.

Périmètre : domaine pur Kotlin, pas d'API, d'entité ni de persistance (CTT-9). Ne le reproche pas.

Applique ta grille, en particulier : exactitude des règles (ordre des remises, seuils stricts, seuil livraison sur le brut, kilo entamé, remises jamais sur le port, arrondi HALF_UP et échelle 2), lisibilité et simplicité (KISS/YAGNI, nommage, constantes), idiomes Kotlin, qualité des tests (couverture des critères, lisibilité, pertinence d'un test d'invariant à 1080 cas : utile ou bruit ?).

Le dev soumet 4 points ; donne une recommandation courte pour chacun :
1. CustomerStatus placé dans order.pricing pour ce ticket, avec proposition de le déplacer à la racine du module customer en CTT-9 ;
2. montant « après remise client » absent de PriceBreakdown (recalculé dans les tests) ;
3. classes simples plutôt que data class pour PricingLine et PriceBreakdown (la règle du projet réserve data class aux DTO) ;
4. `object` sans état pour Discounts, ShippingFees, OrderPricing.


**Agent** · 2026-12-15 01:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:28 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:29 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:29 UTC

# Revue CTT-8 : remises et frais de port (domaine pur)

Je n'ai pas relancé le build. J'ai relu les 8 fichiers `main` et les 4 fichiers de test dans `<projet>/src/{main,test}/kotlin/com/carbookr/ordermanagement/order/pricing/`. J'ai aussi relu la story et `decisions.md`.

## 1. Conformité et exactitude des règles

Je n'ai trouvé aucun écart avec la story ni avec `decisions.md`.

- **Ordre des remises :** remise client sur le sous-total, puis seuil de la remise volume sur le montant arrondi après remise client (`subtotal - customerDiscount`). C'est conforme à A2 et A7.
- **Seuils stricts :** `> 100` et `> 150` s'écrivent avec l'opérateur Kotlin `>`, qui appelle `compareTo` sur un `BigDecimal`. Il n'y a donc pas de piège d'échelle.
- **Livraison offerte :** le seuil de 150 € porte sur le sous-total brut (`OrderPricing.kt:13` passe `subtotal`, pas le net). Les remises ne touchent jamais le port.
- **Kilo entamé :** `setScale(0, CEILING)` convient. En France, `1,001 kg` donne `⌈0,001⌉ = 1` et `2,001 kg` donne 2.
- **Arrondi :** HALF_UP à l'échelle 2 partout. Les `ZERO` sont normalisés par `roundToCents` ou par `ZERO_AMOUNT`, et les tests `isEqualTo(BigDecimal("x.00"))` vérifient l'échelle.
- **Règles du PDF :** aucune règle cachée n'est présente (ni 20 % au-delà de 150 €, ni réservation de 30 min pour les VIP).
- **Garde A7b :** `max(0, …)` est présent et commenté comme invariant inatteignable.
- **Tableau de la story :** les 32 lignes sont dans `OrderPricingTest`.
- **Cohérence avec V1 :** `unit_price > 0` et `unit_weight_kg > 0` existent dans `V1__create_customer_and_product.sql`. L'hypothèse « poids total > 0 » de A7c tient donc.

## 2. Remarques

**[Mineur] `PricingLine.kt` / `OrderPricing.kt:8-9` : le calcul d'une ligne est fait hors de la ligne (Tell, don't ask).**
- `BigDecimal(it.quantity)` est répété deux fois dans `OrderPricing`, qui va chercher `quantity`, `unitPrice` et `unitWeightKg` pour calculer à la place de la ligne.
- Suggestion : ajouter `val amount get() = unitPrice * quantity.toBigDecimal()` et `val weightKg get() = …` dans `PricingLine`. `price()` devient `lines.sumOf { it.amount }` et `lines.sumOf { it.weightKg }`.

**[Mineur] `ShippingFees.kt:19` : le paramètre `subtotal` cache le piège de A3.**
- Un futur appelant peut passer le sous-total net sans que rien ne l'arrête, et le commentaire KDoc ne se voit pas à l'appel.
- Suggestion : renommer en `grossSubtotal`.

**[Mineur] `ShippingFees.kt`, `Discounts.kt` et `OrderPricing.kt` : opérateurs mélangés.**
- Le code utilise `.multiply(...)` à côté de `+`, `-` et `>`.
- Suggestion : utiliser `*` partout (`times`). C'est plus lisible et plus idiomatique en Kotlin.

**[Mineur] `PricingLine` : aucun fail fast sur les invariants du domaine.**
- Scénario : un `PricingLine(quantity = -1, …)` ou un poids négatif donne un port négatif. Le plancher `max(0, total)` masque alors l'erreur au lieu de la révéler.
- Suggestion : `init { require(quantity >= 1); require(unitPrice.signum() > 0); require(unitWeightKg.signum() > 0) }`. Ce sont 3 lignes, alignées sur les contraintes V1 et A11. Cela ne fait pas double emploi avec la validation HTTP de CTT-9, qui reste la première ligne de défense. À arbitrer par le lead : l'alternative est de laisser la validation à CTT-9, comme prévu par la story.

**[Mineur] `Money.kt` : le nom du fichier ne correspond pas à son contenu.**
- Il ne contient aucun type `Money`, seulement `ZERO_AMOUNT` et `roundToCents`.
- Suggestion : renommer en `Amounts.kt`. C'est un détail.

**[Mineur] `PriceBreakdownInvariantTest.kt` : test de CA30 à faible valeur pour 1080 cas.**
- La formule `total = AC − RV + port` est la copie de celle de l'implémentation, donc elle est tautologique.
- `AC = ST − RC` est vérifié avec une valeur calculée à partir du test lui-même.
- Le contrôle « déterministe » appelle deux fois une fonction pure sans état. Il ne peut pas échouer.
- `total ≥ 0` ne prouve rien tant que le plancher existe, car il masque tout négatif.
- Ce qui reste utile : l'échelle 2 et les montants ≥ 0 sur toutes les combinaisons. Un oracle plus parlant serait de vérifier des bornes indépendantes de l'implémentation : `RC ≤ 10 % ST`, `RV ≤ 5 % AC`, port identique pour 2 statuts différents (« remises jamais sur le port »), et port FRANCE = 0 si `ST > 150`.
- Le coût est de 1080 lignes dans le rapport JUnit pour un gain faible. Réduire la grille à 100 cas au plus, ou faire une seule boucle avec messages.
- Mélange de `assertThat` durs dans `allSatisfy` à l'intérieur de `assertSoftly` (lignes 36-37) : les messages d'échec seront moins clairs.
- Le test n'est pas faux, il est surtout bruyant. Mon avis : le conserver en version réduite, avec les bornes indépendantes ci-dessus à la place des tautologies.

**[Mineur] Recouvrement des tests.**
- `DiscountsTest` et `ShippingFeesTest` répètent plusieurs valeurs du tableau de `OrderPricingTest`, avec les mêmes CA en commentaire.
- C'est acceptable, car ce sont des tests unitaires par composant. Les doublons les plus évidents peuvent être retirés ; ce n'est pas bloquant.

**Sur l'extensibilité (O).**
- Les `when` sur `CustomerStatus` et `ShippingZone` sont exhaustifs, donc ajouter une valeur casse la compilation. C'est le bon compromis pour ce périmètre.
- Porter le taux dans l'enum serait de la sur-ingénierie ici, car cela mêlerait une règle métier au type du statut.

## 3. Les 4 points du dev

1. **`CustomerStatus` dans `order.pricing`, à déplacer vers `customer` en CTT-9.**
   - D'accord pour le déplacement, mais avec une précision. `order` peut dépendre de `customer`, jamais l'inverse. Le domaine de calcul peut donc importer `customer.CustomerStatus` s'il est à la racine du module.
   - Un `CustomerStatus` dans `order.pricing` obligerait `customer` à dépendre de `order`, ce que la grille interdit, ou à dupliquer l'enum. Le déplacement est donc nécessaire pour CTT-9, pas facultatif.
   - Recommandation : le dire explicitement dans le journal pour qu'il ne soit pas oublié. Rien à changer maintenant.
   - Piège pour CTT-9 : la contrainte `ck_customer_status` de la base est alignée sur les trois valeurs. L'enum de `customer` doit rester identique.

2. **Montant « après remise client » absent de `PriceBreakdown`.**
   - Je recommande de ne pas l'ajouter, par YAGNI. C'est une valeur dérivée (`subtotal − customerDiscount`), que le JSON de CTT-9 ne réclame pas.
   - La story liste « montant après remise client » en sortie, mais le résumé des CA et la remarque Q1 (JSON) ne l'exigent pas. À confirmer par le lead.
   - S'il doit apparaître dans l'API, ajouter une propriété calculée `val afterCustomerDiscount get() = subtotal - customerDiscount` plutôt qu'un champ stocké.

3. **Classes simples plutôt que `data class` pour `PricingLine` et `PriceBreakdown`.**
   - Je suis d'accord avec le dev, car la règle du projet réserve `data class` aux DTO.
   - Contrepartie à accepter : sans `equals` ni `toString`, les messages d'échec sont opaques et on ne peut pas comparer deux `PriceBreakdown` d'un seul coup. L'actuel test champ par champ contourne cela sans souci.
   - Si le lead juge cette contrepartie gênante, il vaut mieux écrire `equals` / `toString` explicitement que de contourner la règle. Je ne vois pas de besoin avéré aujourd'hui.

4. **`object` sans état pour `Discounts`, `ShippingFees` et `OrderPricing`.**
   - Je suis d'accord : c'est le plus simple, sans état, thread-safe et sûr en multi-instance. Une interface ou un bean serait de la sur-ingénierie.
   - Le prix à payer est que `OrderService` appellera `OrderPricing.price(...)` en statique, donc non substituable dans ses tests. Comme le calcul est pur, on teste avec les vraies valeurs, sans mock. C'est acceptable.
   - À rouvrir seulement si un second algorithme de tarification apparaît.

## Rapport au lead

- **Remarques :** 0 bloquant, 0 important, 7 mineures. Les règles sont exactes et les 32 montants du tableau sont couverts.
- **Les 3 plus importantes :**
  1. `PriceBreakdownInvariantTest` : 1080 cas, mais la formule du total est tautologique et le contrôle de déterminisme ne peut pas échouer. Réduire la grille et la remplacer par des bornes indépendantes (`RC ≤ 10 % ST`, port insensible au statut).
  2. `PricingLine` sans `require` : une quantité ou un poids négatif est masqué par le plancher `max(0, …)`. Fail fast à arbitrer, car la story renvoie la validation à CTT-9.
  3. Tell, don't ask : mettre le montant et le poids d'une ligne dans `PricingLine`. Renommer `subtotal` en `grossSubtotal` dans `ShippingFees`.
- **Points du dev :**
  1. Déplacer `CustomerStatus` vers `customer` en CTT-9 (nécessaire pour le sens des dépendances).
  2. Ne pas ajouter le montant après remise client (YAGNI), sauf si l'API le demande.
  3. Garder les classes simples.
  4. Garder les `object`.
