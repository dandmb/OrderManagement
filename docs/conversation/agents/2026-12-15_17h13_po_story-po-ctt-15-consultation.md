# po : Story PO CTT-15 consultation (2026-12-15)


---

**Agent principal** · 2026-12-15 17:13 UTC

Rédige la story CTT-15 — « F3a : consultation d'une commande (GET /orders/{id}) ». Répertoire : <projet>. Livrable : docs/stories/CTT-15-consultation-commande.md.

Sources : docs/decisions.md (C2, C3, C4, C10, C11, C12, codes d'erreur dont le tableau des erreurs du framework), docs/stories/CTT-9-creation-commande.md (contrat de réponse déjà livré par la création), CLAUDE.md. Ne lis pas le PDF.

Story volontairement petite : garde-la courte (une dizaine de critères au plus).
À couvrir :
- commande existante : 200, corps identique au contrat C10 et identique à la réponse renvoyée à la création (mêmes montants, statut client, lignes par productId croissant, dates à la microseconde) ;
- montants et statut client lus tels qu'enregistrés, jamais recalculés (C3, C4) : la commande consultée ne change pas si le prix catalogue ou le statut du client change après la création ;
- commande inexistante : 404 `ORDER_NOT_FOUND` (propose une propriété `orderId`, cohérente avec C11) ;
- identifiant invalide dans l'URL : non numérique (`/orders/abc`) → 400 `VALIDATION_ERROR` (tableau framework) ; 0 ou négatif : à toi de proposer (404 ou 400) en question ouverte argumentée ;
- performance : la consultation d'une commande à plusieurs lignes se fait sans N+1 (critère testable : nombre de requêtes SQL borné, indépendant du nombre de lignes) ;
- format des erreurs : ProblemDetail avec code.
Les données de test sont créées via l'API de création (POST /orders) ou insérées par le test (C9).
Hors périmètre : liste d'un client (CTT-16), confirmation, expiration, annulation, sécurité (pas de contrôle de propriétaire en v1).
Toute ambiguïté non tranchée va dans « Questions ouvertes ».

Termine par « ## Rapport au lead ».


**Agent** · 2026-12-15 17:13 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-15 17:13 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-9-creation-commande.md


**Agent** · 2026-12-15 17:13 UTC

> *Outil `Glob`*


**Agent** · 2026-12-15 17:15 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-15-consultation-commande.md


**Agent** · 2026-12-15 17:15 UTC

Story CTT-15 écrite dans `<projet>/docs/stories/CTT-15-consultation-commande.md`. Je n'ai lu aucune autre source que celles autorisées (pas le PDF) et je n'ai pas écrit de code.

## Rapport au lead

- **Fichier :** `docs/stories/CTT-15-consultation-commande.md`, à valider par Dan.
- **Critères :** 10 (CA1 à CA10).
  - CA1 : 200 avec un corps identique à celui du POST. Les lignes sont triées par `productId` croissant et les dates tronquées à la microseconde (`.123456789` donne `.123456`).
  - CA2 et CA3 : le statut client, les prix, les poids et les montants sont relus tels qu'enregistrés. Le calcul montre ce qu'un recalcul donnerait (45,00 et 32,00).
  - CA4 : les 2 décimales sont conservées aux seuils 100,00 et 100,01 (totaux 100,00 et 97,01).
  - CA5 : 404 `ORDER_NOT_FOUND` avec la propriété `orderId`.
  - CA6 : 400 `VALIDATION_ERROR` pour un identifiant non numérique.
  - CA7 : 400 pour un identifiant 0 ou négatif, sous réserve de Q1.
  - CA8 : pas de N+1, avec 1 ligne contre 20 lignes (total 190,00).
  - CA9 : format `ProblemDetail` avec `code`.
  - CA10 : 404 `NOT_FOUND` (route inconnue) et 405 `METHOD_NOT_ALLOWED`.
- **Questions ouvertes (6) :**
  - Q1 : pour un identifiant 0 ou négatif, je recommande 400. C11 classe déjà « identifiant ≤ 0 » en `VALIDATION_ERROR`, et la réponse 404 est discutée en contre-argument dans le fichier.
  - Q2 : identifiant numérique hors `BIGINT`.
  - Q3 : noms `orderId` et du champ d'erreur pour l'identifiant d'URL.
  - Q4 : le contrat C10 n'expose pas `cancellationReason`, donc un GET sur une commande annulée ne dit pas pourquoi.
  - Q5 : une réservation échue avant le passage du job est lue `PENDING`, comme enregistrée.
  - Q6 : la borne exacte du nombre de requêtes SQL. CA8 exige un nombre égal pour 1 et 20 lignes et propose ≤ 2.
- **Limites non applicables :** je n'ai pas écrit de critère pour 150,00 / 150,01, les délais 14 min 59 s / 15 min et 23 h 59 / 24 h, ni le stock exact. La lecture ne dépend ni de l'horloge ni du stock. Le fichier le justifie et renvoie à CTT-9 CA23.
