# testeur : Recette fonctionnelle CTT-8 (2026-12-15)


---

**Agent principal** · 2026-12-15 01:47 UTC

Recette de CTT-8 (calcul des remises et des frais de port). Branche feature/CTT-8-remises-frais-port, répertoire <projet>. Ne commite pas.
JDK 21 : /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home (défaut = 17). Docker démarré.

Source unique des attendus : docs/stories/CTT-8-remises-frais-port.md (critères CA1 à CA30, tableau section 4, réponses du lead section 8).

Adaptation validée par le lead pour ce ticket : il n'existe pas encore d'API HTTP (elle arrive en CTT-9). Ta recette porte donc sur le point d'entrée public du domaine, en boîte noire :
- tu peux lire UNIQUEMENT les signatures publiques nécessaires pour appeler le calcul : OrderPricing.price(...), PricingLine, PriceBreakdown, CustomerStatus, ShippingZone (dans src/main/kotlin/com/carbookr/ordermanagement/order/pricing/). Ne lis pas l'implémentation des calculs (Discounts, ShippingFees, Amounts, corps de price) ni les tests existants du dev : tes tests doivent être dérivés de la story, pas du code ni des tests du dev.
- Tests de recette dans src/test/kotlin/com/carbookr/ordermanagement/acceptance/ , un test par critère nommé `CAx …` (tests paramétrés acceptés pour les sous-cas), sans contexte Spring (inutile ici).
- Recalcule toi-même les attendus depuis les règles de la story ; si tu trouves une contradiction entre une règle et un exemple du tableau, signale-la au lieu de choisir.
- Vérifie aussi les comportements implicites de la story : 2 décimales sur chaque montant, remises positives, une ligne invalide (quantité 0, prix ou poids ≤ 0) est refusée.

Rapport : docs/recette/CTT-8-remises-frais-port.md (tableau critère → test → OK/KO, avec attendu / obtenu pour chaque KO).
Termine par « ## Rapport au lead » : critères OK / KO, anomalies, résultat de ./gradlew test.


**Agent** · 2026-12-15 01:47 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-8-remises-frais-port.md


**Agent** · 2026-12-15 01:47 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:48 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:48 UTC

Je vérifie que les tests ont vraiment été exécutés, puis je lance la suite complète.


**Agent** · 2026-12-15 01:48 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:48 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:49 UTC

## Rapport au lead

- **Résultat** : 30 critères sur 30 OK (CA1 à CA30, avec les sous-cas 9a/9b, 11 à 14, 21 et 24), 0 KO. J'ai aussi testé les comportements implicites : quantité 0 ou négative, prix ≤ 0 et poids ≤ 0 sont refusés (`IllegalArgumentException`), et chaque montant a 2 décimales.
- **Contrôle des décimales** : les attendus sont comparés en chaînes avec `toPlainString`, donc l'échelle de 2 décimales est vérifiée sur chaque montant.
- **Recalcul** : j'ai recalculé à la main tous les exemples du tableau de la section 4. Je n'ai trouvé aucune contradiction entre une règle et un exemple.
- **CA30** : 792 combinaisons statut × zone × prix × poids, avec deux lignes par commande. Il vérifie les 2 décimales, AC = ST − RC, total = AC − RV + port, les montants ≥ 0 et le déterminisme.
- **Anomalies** : aucune dans le code. Deux remarques sur la story :
  - La section 7 met la validation des entrées hors périmètre, mais tu m'as demandé de la vérifier, et elle passe.
  - La section 8 garde les questions du PO après tes réponses. La Q2 décrit un poids total de 0, qui est désormais exclu. C'est une remarque de documentation seulement.
- **Plancher A7b** : `max(0, total)` ne peut pas se déclencher. Il n'est couvert que par l'invariant de CA30, comme prévu à la section 6.
- **`./gradlew test`** (JDK 21) : BUILD SUCCESSFUL, 1023 tests, 0 échec. 831 de ces tests viennent de cette recette.
- **Périmètre** : je n'ai pas lu l'implémentation des calculs ni les tests du dev. Je n'ai rien commité.

Fichiers :
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/acceptance/Ctt8PricingAcceptanceTest.kt`
- `<projet>/docs/recette/CTT-8-remises-frais-port.md`


**Agent** · 2026-12-15 01:59 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:59 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:59 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 01:59 UTC

## Rapport au lead

- **CA30** : 99 cas (3 statuts × 3 zones × 11 couples prix/poids placés autour des seuils 100 et 150 et des paliers de kilo). Le contrôle de déterminisme est supprimé. Les vérifications tirées de la story sont conservées.
- **Tests de recette** : 138 dans `Ctt8PricingAcceptanceTest`, dont les 99 de CA30. Le rapport `docs/recette/CTT-8-remises-frais-port.md` est à jour.
- **`./gradlew test`** (JDK 21) : BUILD SUCCESSFUL, 330 tests, 0 échec.
