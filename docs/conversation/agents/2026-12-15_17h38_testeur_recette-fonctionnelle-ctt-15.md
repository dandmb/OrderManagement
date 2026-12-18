# testeur : Recette fonctionnelle CTT-15 (2026-12-15)


---

**Agent principal** · 2026-12-15 17:38 UTC

Recette de CTT-15 (consultation, GET /orders/{id}). Branche feature/CTT-15-consultation-commande, répertoire <projet>. Ne commite pas.
JDK 21 : /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home (défaut = 17). Docker démarré.

Source des attendus : docs/stories/CTT-15-consultation-commande.md (CA1 à CA10, réponses du lead section 7) et docs/decisions.md (C10 à C13, codes d'erreur).
Règles de boîte noire (comme pour CTT-9) : passe uniquement par l'API HTTP (@SpringBootTest + MockMvc, PostgreSQL Testcontainers, configuration de test partagée de src/test/kotlin/com/carbookr/ordermanagement/support/) ; crée les commandes via POST /orders ; pour les données figées (CA2, CA3) tu peux modifier prix ou statut client en base après création avec l'outillage de support (TestData) ou du SQL de test ; ne lis ni src/main ni les tests du dev ; nettoie tes données.
Pour le critère N+1 (CA8) : la story exige un nombre de requêtes SQL ≤ 2 et identique pour 1 et 20 lignes. Si tu ne peux pas le mesurer sans lire le code, tu peux activer les statistiques Hibernate dans ta propre classe de test (propriété de test) ; sinon signale la limite.
Un test par critère, nommé `CAx …`, volume raisonnable. Signale toute ambiguïté au lieu de choisir.
Rapport : docs/recette/CTT-15-consultation-commande.md. Termine par « ## Rapport au lead » : OK / KO, anomalies, résultat de ./gradlew test.


**Agent** · 2026-12-15 17:38 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-15-consultation-commande.md


**Agent** · 2026-12-15 17:38 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:38 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:39 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:39 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:39 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:40 UTC

> *Outil `Edit`* : <projet>/src/test/kotlin/com/carbookr/ordermanagement/acceptance/Ctt15GetOrderAcceptanceTest.kt


**Agent** · 2026-12-15 17:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 17:41 UTC

## Rapport au lead

- **Résultat** : 10 critères OK, 0 KO (CA1 à CA10).
- **`./gradlew test`** : BUILD SUCCESSFUL, 453 tests, 0 échec, 0 ignoré.
- **Anomalies** : aucune sur le code.
- **CA7** : le test couvre aussi l'identifiant hors BIGINT (9223372036854775808). Q2 le tranche en 400 `VALIDATION_ERROR`, mais le texte du CA7 ne le mentionne pas. Le champ d'erreur attendu est `id`.
- **CA8** : les requêtes SQL sont comptées par les statistiques Hibernate (`prepareStatementCount`). Je les ai activées par propriété de test, dans cette seule classe, après un GET d'échauffement. Un SQL JDBC direct ne serait pas compté. Le test vérifie aussi que le compteur est supérieur à 0, pour qu'il ne passe pas à vide. Le résultat est identique pour 1 et 20 lignes et ≤ 2.
- **CA9** : la fuite technique est contrôlée par absence de `Exception`, `com.carbookr`, `org.springframework`, trace de pile et `SELECT` dans le corps. Ce n'est pas une garantie exhaustive.
- **Ambiguïtés** : aucune bloquante. Je n'ai lu ni `src/main` ni les tests du dev. Je n'ai écrit que dans `src/test` et `docs/recette`, sans commit.

Fichiers :
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/acceptance/Ctt15GetOrderAcceptanceTest.kt`
- `<projet>/docs/recette/CTT-15-consultation-commande.md`
