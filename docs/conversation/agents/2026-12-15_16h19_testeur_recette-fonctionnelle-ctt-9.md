# testeur : Recette fonctionnelle CTT-9 (2026-12-15)


---

**Agent principal** · 2026-12-15 16:19 UTC

Recette de CTT-9 (création de commande, POST /orders). Branche feature/CTT-9-creation-commande, répertoire <projet>. Ne commite pas.
JDK 21 : /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home (défaut = 17). Docker démarré.

Source des attendus : docs/stories/CTT-9-creation-commande.md (CA1 à CA23 ; réponses du lead en section 7 : noms JSON avec `shippingFee`, Location absolu, dates à la microseconde, propriétés d'erreur, priorité 400 → 422 → 409, messages en anglais, errors[{field,message}]…), et docs/decisions.md (C10, C11, C12).

Règles de boîte noire :
- Passe uniquement par l'API HTTP : `@SpringBootTest` + MockMvc ou client HTTP, avec PostgreSQL via Testcontainers (réutilise la configuration de test partagée existante dans src/test/kotlin/com/carbookr/ordermanagement/support/, ainsi que MutableClock pour l'horloge).
- Données (C9) : la story prévoit que les tests insèrent eux-mêmes clients et produits et lisent les états en base (GET /orders/{id} n'existe pas encore). Pour cela tu peux utiliser l'outillage de test existant (support/TestData.kt) ou du SQL de test (JdbcTemplate). Tu peux lire ces fichiers de support, mais pas src/main ni les autres tests du dev. Nettoie tes données après chaque test (les tests du jeu de départ partagent le conteneur).
- Tests dans src/test/kotlin/com/carbookr/ordermanagement/acceptance/, nommés `CAx …` ; concurrence (CA10 à CA12) avec de vraies requêtes simultanées (barrière de départ commune).
- Garde un volume raisonnable (pas de grilles combinatoires) : un test par critère, variantes paramétrées seulement quand la story les liste.
- Si un critère est ambigu ou contradictoire avec une décision, signale-le au lieu de choisir.

Rapport : docs/recette/CTT-9-creation-commande.md (tableau critère → test → OK/KO, attendu / obtenu pour chaque KO).
Termine par « ## Rapport au lead » : critères OK / KO, anomalies, durée et résultat de ./gradlew test.


**Agent** · 2026-12-15 16:19 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-9-creation-commande.md


**Agent** · 2026-12-15 16:19 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 16:19 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 16:19 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 16:19 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 16:21 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 16:21 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 16:22 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 16:22 UTC

## Rapport au lead

- **Critères :** 23 OK, 0 KO (CA1 à CA23). J'ai ajouté 2 tests hors critères numérotés : la priorité 400 → 422 → 409 (C11) et 7 entrées mal formées donnant 400 (Q8, C11, C12). Les deux passent.
- **Anomalies :** aucune. Je n'ai relevé aucune ambiguïté ni contradiction avec les décisions.
- **Concurrence :** CA10 (5 tours), CA11 (3 tours) et CA12 (10 tours) passent avec de vraies requêtes simultanées. Il n'y a ni 5xx, ni interblocage, ni stock négatif.
- **Limites de la recette :**
  - Je teste via MockMvc, donc `Location` est vérifiée absolue et terminée par `/orders/{id}`. Le comportement derrière un proxy (`forward-headers-strategy`) n'est pas couvert.
  - Les cas 405/415, 500 `INTERNAL_ERROR` et `MANDATORY` sur `StockService.reserve` (C12) ne sont pas testables en boîte noire sans toucher au code.
- **`./gradlew test` :** BUILD SUCCESSFUL en environ 20 s avec `--rerun-tasks` (JDK 21). Les 431 tests passent, 0 échec, 0 ignoré, dont 31 dans la classe de recette.
- **Git :** aucun commit.

Fichiers (tous sous `<projet>`) :
- `src/test/kotlin/com/carbookr/ordermanagement/acceptance/Ctt9CreateOrderAcceptanceTest.kt`
- `docs/recette/CTT-9-creation-commande.md`
