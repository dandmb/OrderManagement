# reviewer : Revue CTT-22 simplification (2026-12-16)


---

**Agent principal** · 2026-12-16 14:40 UTC

Revue COURTE de CTT-22 (simplification de la consultation et de la liste) sur la branche feature/CTT-22-simplification-consultation-liste, non commitée (`git diff develop` + fichiers non suivis ; ignore docs/journal-agents.md et .claude/agents/expert-recruteur.md, écrits par le lead pour un autre ticket). Spécification : docs/audit-simplification.md (L1-L5, « Décisions de Dan ») et C14 de docs/decisions.md. Seul écart accepté : nombres hexadécimaux ou entourés d'espaces refusés. Build revérifié : 432 tests (435 avant), 0 échec ; Postman 24/24 ; sondé : cumul id+page+size, paramètre répété → 400, `?id=` ignoré. Ne modifie rien.

Vérifie surtout :
1. Contrat C14 intact : messages exacts, ordre des erreurs, priorités (URL → paramètres → 404), `?id=` et en-têtes ignorés, paramètre vide → défaut, hors `Int` → « must be an integer ». Écarts annoncés par le dev : `page=` fait d'espaces → 400 (avant : défaut), `id` refuse hex/espaces, `+5` accepté : cohérents avec la décision ?
2. `ValidationException` dans `shared` et son gestionnaire : simple, cohérent avec `validationError`, frontière Modulith ; suppression de `handleBindException`/`fieldErrorMessage` sans régression pour le POST (`@Valid`) ni CTT-15.
3. `CustomerOrdersQuery.parse` : lisible ? La fonction privée nommée `check` masque `kotlin.check` : gênant ? Le double test de nullité est-il la forme la plus simple ?
4. Aucune couverture perdue par la suppression de `Ctt15GetOrderAcceptanceTest` et des sous-cas retirés ; comptage SQL unifié correct.
5. Résidus (imports, KDoc, OpenAPI).

Classe : bloquante / importante / mineure, fichier:ligne. ## Rapport au lead (6 lignes max).


**Agent** · 2026-12-16 14:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 14:40 UTC

Je n'ai trouvé aucun point bloquant ni important. Les 4 remarques sont mineures. Je n'ai rien modifié et je n'ai pas relancé le build. Je me suis appuyé sur vos résultats (432 tests, Postman 24/24).

**1. Contrat C14.** Le contrat est intact.
- Les messages exacts, l'ordre des erreurs (id, page, size) et le cumul sont respectés.
- La priorité URL → paramètres → 404 vient du fait que `parse` s'exécute avant le service.
- `?id=` et les en-têtes sont ignorés, car `id` n'est lu que via `@PathVariable`.
- Un paramètre vide prend la valeur par défaut.
- Un paramètre répété arrive sous la forme `1,2`, donc « must be an integer ».
- Une valeur hors `Int` donne bien « must be an integer ».
- Les trois écarts annoncés sont cohérents avec L1 (hexadécimal et espaces refusés) et C14. `+5` est accepté par `toLongOrNull`, comme avant avec `Long.valueOf`.
- Le seul vrai changement de comportement est `page=%20`, qui passe de la valeur par défaut à 400. Il est couvert par un test.

**2. `ValidationException` et son gestionnaire.**
- La classe est à la racine de `shared`, au même endroit que `BusinessException`, donc la frontière Modulith est respectée.
- Elle passe par `validationError`, comme les autres erreurs de validation.
- Le POST n'est pas touché. `MethodArgumentNotValidException` ne porte que des erreurs de contraintes (`@RequestBody`), donc la branche `TypeMismatch` supprimée était inutile. `invalidValueMessage` reste utilisé ailleurs dans le gestionnaire.
- Aucun `BindException`, `DataBinder` ni `LocalValidatorFactoryBean` ne subsiste dans `src/`.

**3. `CustomerOrdersQuery.parse`.**
- La fonction est lisible. Le double test de nullité est assumé par le commentaire. C'est la forme la plus simple possible sans `!!`.
- [Mineure] `CustomerOrdersQuery.kt:~28` — la fonction privée `check` masque `kotlin.check`. Le risque est faible, car elle est privée et dans un `companion`. Un nom comme `validate` ou `errorOf` évite toute confusion.
- [Mineure] `CustomerOrdersQuery.kt:~11` — `data class` public avec un constructeur primaire qui accepte n'importe quelle valeur. Un appel direct contourne les bornes. Rendre le constructeur `private` suffirait, sans gain réel ici : à signaler seulement.

**4. Couverture.**
- Tous les cas de `Ctt15GetOrderAcceptanceTest` ont un équivalent dans `GetOrderApiTest`. CA4 (seuils 100,00 / 100,01) y a été reporté. CA9 est couvert par `assertProblem`.
- Le test des en-têtes ne fait plus qu'un seul cas (`Page=1`, `Size=abc`). Cela suffit, car la liste bouclée ne prouvait rien de plus.
- Dans le test de priorité, le cas « id invalide avec size=0 » est retiré. Le cumul id + page + size reste testé aux lignes 359-369.
- Le comptage SQL unifié est correct. Le recorder statique fonctionne parce que le job d'expiration est désactivé dans les tests.
- [Mineure] `CustomerOrdersApiTest.kt` — `page=+5` n'est pas testé, alors que c'est un écart annoncé. `page=%20` seul est testé. Un cas `page=+5` fixerait le comportement. À noter qu'en URL brute, `+` vaut une espace, ce qui peut surprendre.

**5. Résidus.**
- Aucun import mort dans les fichiers modifiés. Les KDoc « as stored » sont corrigés et le double `map` est supprimé.
- [Mineure] `docs/decisions.md` (C14) ne mentionne pas le refus de l'hexadécimal et des espaces (L1). Une phrase suffirait pour que la décision de Dan soit tracée.
- Les décisions du journal, lignes 110 et 154, parlent de « gestionnaire `BindException` conservé ». Elles restent cohérentes comme historique.

## Rapport au lead
- 0 bloquante, 0 importante, 4 mineures.
- Le contrat C14 est conforme : messages, ordre, priorités et valeurs par défaut sont intacts.
- Aucune couverture perdue, et pas de régression pour le POST ni pour CTT-15.
- 1. Mentionner dans C14 le refus de l'hexadécimal et des espaces (L1).
- 2. Ajouter un test `page=+5`.
- 3. Renommer `check`, qui masque `kotlin.check`.
