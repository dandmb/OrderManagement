# Recette CTT-15 — consultation d'une commande (GET /orders/{id})

Branche `feature/CTT-15-consultation-commande`. Source des attendus : story CTT-15 (CA1 à CA10, réponses du lead section 7) et `docs/decisions.md` (C10 à C13).
Tests : tests d'acceptation fusionnés dans les tests du dev (CTT-22, 2026-12-16) : `GetOrderApiTest` couvre CA1 à CA10 (CA4, seuils 100,00 / 100,01, y a été reporté ; CA9, absence de trace technique, est vérifié par `assertProblem` ; CA8 compte les requêtes avec `SqlStatementRecorder`). Les noms de tests du tableau ci-dessous sont historiques.

| Critère | Test | Résultat |
|---|---|---|
| CA1 200, corps identique au POST (ordre des lignes, troncature microseconde) | `CA1 commande existante 200 corps identique au POST` | OK |
| CA2 statut client figé (C4) | `CA2 statut client lu tel qu'enregistre` | OK |
| CA3 prix, poids, montants figés (C3, A8) | `CA3 prix poids et montants lus tels qu'enregistres` | OK |
| CA4 2 décimales aux seuils 100,00 / 100,01 | `CA4 format a la lecture 2 decimales aux seuils 100,00 et 100,01` | OK |
| CA5 404 `ORDER_NOT_FOUND` (+ `orderId`, `detail`) | `CA5 commande inexistante 404 ORDER_NOT_FOUND` | OK |
| CA6 identifiant non numérique (`abc`, `1.5`, `1e3`) : 400, champ `id` | `CA6 identifiant non numerique 400 VALIDATION_ERROR` | OK |
| CA7 identifiant 0, -1 (Q1) et hors BIGINT (Q2) : 400, champ `id` | `CA7 identifiant 0 negatif ou hors BIGINT 400 VALIDATION_ERROR` | OK |
| CA8 pas de N+1 : SQL identique pour 1 et 20 lignes, ≤ 2 | `CA8 pas de N+1, requetes SQL identiques pour 1 et 20 lignes et au plus 2` | OK |
| CA9 `ProblemDetail` + `code`, sans fuite technique | `CA9 erreurs ProblemDetail avec code sans trace technique` | OK |
| CA10 404 `NOT_FOUND` route inconnue, 405 `METHOD_NOT_ALLOWED`, commande inchangée | `CA10 route inconnue 404 NOT_FOUND et methode non supportee 405` | OK |

Bilan : 10 OK, 0 KO.

## Remarques
- CA7 : le test couvre aussi l'identifiant hors BIGINT (Q2, tranché par le lead : 400, champ `id`), absent du texte du CA7.
- CA8 : mesure par les statistiques Hibernate (`prepareStatementCount`), activées par propriété de test dans cette seule classe, après un GET d'échauffement. Limite : seules les instructions passant par Hibernate sont comptées (pas de SQL JDBC direct). Le test vérifie que le compteur est > 0.
- CA9 : la fuite technique est vérifiée par absence de `Exception`, `com.carbookr`, `org.springframework`, trace de pile et `SELECT` dans le corps.
- Le critère CA5 vérifie `orderId` et un `detail` citant l'identifiant, conformément à Q3.
