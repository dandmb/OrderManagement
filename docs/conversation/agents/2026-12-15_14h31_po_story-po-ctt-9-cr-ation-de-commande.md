# po : Story PO CTT-9 création de commande (2026-12-15)


---

**Agent principal** · 2026-12-15 14:31 UTC

Rédige la story CTT-9 — « F2 : création de commande (POST /orders) ». Répertoire : <projet>. Livrable : docs/stories/CTT-9-creation-commande.md.

Sources : docs/decisions.md (en particulier A1, A5, A6, A8, A11, A13, C1 à C9, codes d'erreur, calcul du montant), docs/sujet-regles-visibles.md, docs/stories/CTT-8-remises-frais-port.md (le calcul du montant est déjà livré : réutilise-le comme acquis, ne redétaille pas ses 30 cas ; 2 ou 3 exemples de bout en bout suffisent pour vérifier que l'API renvoie le bon détail). Ne lis pas le PDF.

Périmètre : POST /orders uniquement (création, réservation du stock, réponse, erreurs). Hors périmètre, à lister comme tel : GET /orders/{id} (CTT-15), liste d'un client (CTT-16), confirmation (CTT-10), expiration automatique (CTT-17), annulation (CTT-11), sécurité.

Critères à couvrir au minimum :
- création nominale : 201, en-tête Location, corps conforme à C2 (statut PENDING, statut client copié, détail du montant, createdAt, reservationExpiresAt = createdAt + 15 min exactement, horloge contrôlée) ;
- montants et statut client figés à la création (C3, C4) : formule le critère de façon testable dans cette story (ex. le corps renvoyé par la création reflète le prix catalogue au moment de la création) ;
- stock : décrémenté de la quantité commandée ; stock exactement suffisant (OK, stock à 0) ; stock insuffisant d'une unité (409 INSUFFICIENT_STOCK avec produit, quantité demandée, disponible) ; commande à plusieurs lignes dont une seule est insuffisante → rien n'est réservé (stock des autres lignes inchangé) ;
- concurrence (C8) : demandes simultanées sur les dernières unités → une seule réussit, stock jamais négatif ;
- validation (A11, 400 VALIDATION_ERROR) : aucune ligne, quantité 0 ou négative, produit en double, zone absente ou invalide, customerId absent ;
- références inconnues : produit inconnu → 422 UNKNOWN_PRODUCT ; client inconnu → 422 UNKNOWN_CUSTOMER (C5) ;
- format des erreurs : ProblemDetail avec un champ `code`, message clair, pas de trace technique ;
- montants à 2 décimales et remises positives dans le JSON (A7c).
Rappelle C9 : chaque critère précise ses propres données (produits créés pour le test, avec prix, poids et stock), sans dépendre du jeu de départ.
Donne pour chaque critère le JSON de requête et les éléments attendus de la réponse (statut HTTP, champs clés).
Toute ambiguïté non tranchée va dans « Questions ouvertes ».

Termine par « ## Rapport au lead ».


**Agent** · 2026-12-15 14:31 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-15 14:31 UTC

> *Outil `Read`* : <projet>/docs/sujet-regles-visibles.md


**Agent** · 2026-12-15 14:31 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-8-remises-frais-port.md


**Agent** · 2026-12-15 14:31 UTC

> *Outil `Glob`*


**Agent** · 2026-12-15 14:34 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-9-creation-commande.md


**Agent** · 2026-12-15 14:34 UTC

## Rapport au lead

- Fichier produit : `<projet>/docs/stories/CTT-9-creation-commande.md`. Je n'ai écrit aucun code et je n'ai pas lu le PDF.
- Il compte 23 critères (CA1 à CA23). Chacun a ses propres données (C9) et son JSON de requête. Les montants sont calculés à la main, avec le détail du calcul.
- Les CA21 à CA23 sont les 3 exemples de bout en bout, sans reprendre les 30 cas de CTT-8. Ils vérifient le format (2 décimales, remises positives), 100,00/100,01, 1,000/1,001 kg et 150,00/150,01.
- La création couvre la réponse C2 (CA1), le `Location` (CA2), l'échéance à 900 s (CA3), le statut client et le prix copiés à la création (CA4, CA5). Le stock est couvert par CA6 à CA9, avec le stock exact et l'absence de réservation partielle.
- La concurrence (C8) est couverte par CA10 à CA12 : la dernière unité, plusieurs unités par requête, et deux commandes à lignes inversées pour vérifier l'absence d'interblocage.
- Validation et références : CA13 à CA17 pour les 400, CA18 et CA19 pour les 422, CA20 pour le format `ProblemDetail`.
- **Correction d'une mention de CTT-8** : sa section 5 renvoyait les délais 14:59/15:00 et 23:59/24:00 à CTT-9. Dans CTT-9, seul le délai exact de 15 min est testable (CA3). Les autres relèvent de CTT-10, CTT-17 et CTT-11, et la story le dit.
- Comme `GET /orders/{id}` n'existe pas encore (CTT-15), les états avant/après sont lus en base côté test.
- 13 questions ouvertes. Les principales : les noms des champs JSON (Q1), les propriétés de l'erreur `INSUFFICIENT_STOCK` (Q4), la priorité entre plusieurs erreurs (Q6), le JSON mal formé (Q8) et la sérialisation des montants (Q12). Les autres portent sur `Location`, les dates, les bornes, l'ordre des lignes, la langue des messages, les fixtures et l'idempotence.
