# Recette CTT-9 : création de commande (POST /orders)

Source des attendus : `docs/stories/CTT-9-creation-commande.md` (CA1 à CA23, réponses du lead en section 7) et `docs/decisions.md` (C10, C11, C12).
Tests : tests d'acceptation fusionnés dans les tests du dev (CTT-21, 2026-12-16) : `CreateOrderApiTest` (CA1 à CA9, CA13 à CA21, priorité 400 → 422 → 409, entrées mal formées), `CreateOrderConcurrencyTest` (CA10 à CA12), `OrderPricingTest` (seuils CA22, CA23). Les noms de tests des tableaux ci-dessous sont historiques.
Méthode : boîte noire. `@SpringBootTest` + MockMvc + PostgreSQL (Testcontainers), `MutableClock` pour l'horloge. Données insérées et états relus en base via `TestData` (nettoyage après chaque test). Concurrence : vraies requêtes simultanées (threads + barrière de départ commune ; CA10 x5 répétitions, CA11 x3, CA12 x10, données neuves à chaque tour). Les montants sont contrôlés sur le texte brut du JSON (2 décimales).

| Critère | Test | Résultat |
|---|---|---|
| CA1 | `CA1 creation nominale 201 corps conforme` | OK |
| CA2 | `CA2 Location, persistance identique et identifiants distincts` | OK |
| CA3 | `CA3 reservationExpiresAt egal createdAt plus 900 secondes` | OK |
| CA4 | `CA4 statut client copie a la creation` | OK |
| CA5 | `CA5 prix et poids du catalogue copies a la creation` | OK |
| CA6 | `CA6 stock decremente ligne par ligne` | OK |
| CA7 | `CA7 stock exactement suffisant puis refus` | OK |
| CA8 | `CA8 stock insuffisant d'une unite 409` | OK |
| CA9 | `CA9 plusieurs lignes dont une insuffisante rien n'est reserve` | OK |
| CA10 | `CA10 derniere unite 5 requetes simultanees une seule reussit` | OK |
| CA11 | `CA11 plusieurs unites par requete stock jamais negatif` | OK |
| CA12 | `CA12 deux commandes a lignes en ordre inverse sans interblocage` | OK |
| CA13 | `CA13 aucune ligne` (vide, absent, null) | OK |
| CA14 | `CA14 quantite invalide` (0, -1, absente, sans productId) | OK |
| CA15 | `CA15 produit en double` | OK |
| CA16 | `CA16 zone absente ou invalide` (absente, MARS, "", null, "france") | OK |
| CA17 | `CA17 customerId absent est une erreur 400 et non 422` (absent, null) | OK |
| CA18 | `CA18 produit inconnu 422 rien reserve` | OK |
| CA19 | `CA19 client inconnu 422` | OK |
| CA20 | `CA20 ProblemDetail avec code et sans trace technique` (400, 409, 422) | OK |
| CA21 | `CA21 format 2 decimales et remises positives` | OK |
| CA22 | `CA22 seuils 100,00 et 100,01 poids 1,000 et 1,001` | OK |
| CA23 | `CA23 livraison offerte seuil 150,00 et 150,01` | OK |

Bilan : 23 critères OK, 0 KO.

## Compléments hors critères numérotés (décisions C11 / C12)

| Sujet | Test | Résultat |
|---|---|---|
| Priorité 400 → 422 → 409 (Q6, C11) | `EXTRA priorite 400 avant 422 avant 409` | OK |
| JSON mal formé, type erroné (chaîne, décimal), identifiant <= 0, élément `null` dans `lines` : 400 `VALIDATION_ERROR` (Q8, C11, C12) | `EXTRA entrees mal formees 400 VALIDATION_ERROR` (7 cas) | OK |

## Points d'attention (aucun KO)

- CA13 à CA17 : le test exige que le champ cité figure dans le corps (`detail` ou `errors[].field`) et que `errors` soit une liste non vide (Q10). Cette lecture est volontairement large, la story n'imposant pas que `detail` seul nomme le champ.
- CA2 : `Location` vérifiée absolue (commence par `http`) et terminée par `/orders/{id}` ; sous MockMvc l'hôte est `localhost`, le comportement derrière proxy (`forward-headers-strategy` en prod, C12) n'est pas couvert.
- CA20 : l'absence de détail technique est vérifiée sur les chaînes `Exception`, `com.carbookr`, `org.springframework`, `stackTrace`, `SELECT `, `UPDATE `.
- Non couvert (hors story) : 405/415 avec `code`, 500 `INTERNAL_ERROR`, `StockService.reserve` en `MANDATORY` (C12) : non testables en boîte noire HTTP sans modification du code.
- Aucune ambiguïté ni contradiction avec les décisions relevée.
