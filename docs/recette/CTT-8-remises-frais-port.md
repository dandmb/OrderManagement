# Recette CTT-8 : calcul des remises et des frais de port

Source des attendus : `docs/stories/CTT-8-remises-frais-port.md` (CA1 a CA30, section 4, reponses du lead section 8).
Perimetre : boite noire sur `OrderPricing.price(...)` (pas d'API HTTP avant CTT-9, adaptation validee par le lead). Pas de contexte Spring.
Tests : tests d'acceptation fusionnés dans les tests du dev (CTT-20, 2026-12-16). Chaque critère CA1 à CA29 est désormais une ligne du tableau d'`OrderPricingTest` (montants comparés en `BigDecimal` avec leur échelle de 2 décimales), CA30 est couvert par `PriceBreakdownInvariantTest`, les refus par `PricingLineTest`. Les noms de tests du tableau ci-dessous sont historiques.

| Critere | Test | Resultat |
|---|---|---|
| CA1 | `CA1 STANDARD aucune remise` | OK |
| CA2 | `CA2 PREMIUM 5 pourcent` | OK |
| CA3 | `CA3 VIP 10 pourcent` | OK |
| CA4 | `CA4 seuil exact 100,00 pas de remise volume` | OK |
| CA5 | `CA5 100,01 remise volume` | OK |
| CA6 | `CA6 PREMIUM apres remise client 100,00 pile` | OK |
| CA7 | `CA7 PREMIUM apres remise client 100,01` | OK |
| CA8 | `CA8 VIP sous-total > 100 mais apres remise client 99,00` | OK |
| CA9a | `CA9a VIP seuil exact apres remise client` | OK |
| CA9b | `CA9b VIP juste au dessus du seuil` | OK |
| CA10 | `CA10 cumul successif VIP 200 vers 171` | OK |
| CA11 a CA14 | `CA11 a CA14 port FRANCE selon le poids (4 cas parametres)` | OK |
| CA15 | `CA15 brut 150,00 port du` | OK |
| CA16 | `CA16 brut 150,01 port offert` | OK |
| CA17 | `CA17 brut > 150 net < 150 port offert` | OK |
| CA18 | `CA18 brut 150,00 avec remises port du` | OK |
| CA19 | `CA19 EUROPE 0,200 kg` | OK |
| CA20 | `CA20 EUROPE 2,500 kg` | OK |
| CA21 | `CA21 EUROPE 1,000 puis 1,001 kg (2 cas)` | OK |
| CA22 | `CA22 MONDE 0,200 kg` | OK |
| CA23 | `CA23 MONDE 2,500 kg` | OK |
| CA24 | `CA24 pas de livraison offerte hors France (EUROPE, WORLD)` | OK |
| CA25 | `CA25 remises hors port` | OK |
| CA26 | `CA26 demi-centime remise client` | OK |
| CA27 | `CA27 demi-centime remise volume` | OK |
| CA28 | `CA28 poids total deux lignes` | OK |
| CA29 | `CA29 quantite > 1` | OK |
| CA30 | `CA30 invariants (99 combinaisons = 3 statuts x 3 zones x 11 couples prix/poids autour des seuils 100, 150 et des paliers de kilo ; 2 decimales, AC = ST - RC, total = AC - RV + port, montants >= 0)` | OK |
| Implicite | `Implicite : quantite 0 / negative, prix <= 0, poids <= 0 refuses (IllegalArgumentException) ; montants a 2 decimales avec entrees a 0 ou 1 decimale` | OK |

Aucun KO.

## Recalcul independant des attendus de la story
Tous les exemples du tableau (section 4) ont ete recalcules a la main depuis les regles A2, A3, A4, A7 : aucune contradiction entre regle et exemple. Verifications notables : 5,0005 -> 5,00 ; 5,2635 -> 5,26 ; 4,875 -> 4,88 ; 0,505 -> 0,51 ; 5,005 -> 5,01.

## Observations (non bloquantes)
- La story section 7 place la validation des entrees hors perimetre (CTT-9), mais le lead a demande de verifier le refus des lignes invalides : `PricingLine` rejette quantite < 1, prix <= 0, poids <= 0 (OK, coherent avec les reponses Q2 et Q4).
- Le plancher A7b (`max(0, total)`) est inatteignable : seulement couvert par l'invariant CA30, comme prevu section 6.
- Section 8 de la story : les questions telles que posees par le PO restent listees apres les reponses du lead ; Q2 y decrit un poids 0 qui est desormais exclu. Pure remarque documentaire.

## Resultat
`./gradlew test` (JDK 21) : BUILD SUCCESSFUL, 330 tests, 0 echec (dont 138 de cette recette, dont 99 cas pour CA30).
