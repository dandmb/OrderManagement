# po : Story PO CTT-16 liste client (2026-12-15)


---

**Agent principal** · 2026-12-15 17:59 UTC

Rédige la story CTT-16 — « F3b : liste des commandes d'un client (GET /customers/{id}/orders) ». Répertoire : <projet>. Livrable : docs/stories/CTT-16-liste-commandes-client.md.

Sources : docs/decisions.md (A12, C5, C10, C11, C12, C13, codes d'erreur), docs/stories/CTT-15-consultation-commande.md (même contrat de commande, même traitement des identifiants d'URL), CLAUDE.md. Ne lis pas le PDF.

Story courte (une dizaine de critères au plus). À couvrir :
- client avec plusieurs commandes : 200, uniquement ses commandes (isolation : celles d'un autre client n'apparaissent jamais), triées par date de création décroissante (A12) ; propose un critère de départage déterministe pour deux commandes créées au même instant (horloge contrôlée) ;
- client connu sans commande : 200 et liste vide ;
- client inconnu (dans l'URL) : 404 `CUSTOMER_NOT_FOUND` (propriété `customerId`, par analogie avec C13) ;
- identifiant d'URL invalide (non numérique, ≤ 0, hors BIGINT) : 400 `VALIDATION_ERROR` comme C13 ;
- chaque élément de la liste respecte le contrat C10 tel qu'enregistré (même corps que GET /orders/{id}) ;
- pas de N+1 : nombre de requêtes SQL borné et identique quel que soit le nombre de commandes et de lignes (ex. 1 commande d'une ligne contre 10 commandes de plusieurs lignes) ;
- pas de pagination (A12).
Pose en question ouverte argumentée : forme de la réponse (tableau JSON brut ou objet enveloppe), et liste complète (lignes incluses, C10) ou résumé sans lignes.
Données de test : commandes créées via POST /orders, clients et produits insérés par le test (C9).
Hors périmètre : pagination, filtres (statut, dates), confirmation, expiration, annulation, sécurité.

Termine par « ## Rapport au lead ».


**Agent** · 2026-12-15 17:59 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-15 17:59 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-15-consultation-commande.md


**Agent** · 2026-12-15 17:59 UTC

> *Outil `Read`* : <projet>/docs/sujet-regles-visibles.md


**Agent** · 2026-12-15 18:00 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-16-liste-commandes-client.md


**Agent** · 2026-12-15 18:00 UTC

La story CTT-16 est écrite dans `<projet>/docs/stories/CTT-16-liste-commandes-client.md`. Elle compte 9 critères d'acceptation et 6 questions ouvertes.

## Rapport au lead

- **Critères (CA1 à CA9)** :
  - CA1 : tri par date décroissante et isolation entre clients, avec une horloge déplacée en arrière pour que l'ordre ne coïncide ni avec l'id croissant ni avec l'id décroissant.
  - CA2 : départage à date identique.
  - CA3 : liste vide.
  - CA4 : contrat C10 identique à `GET /orders/{id}`.
  - CA5 : 404 `CUSTOMER_NOT_FOUND`.
  - CA6 : 400 `VALIDATION_ERROR` pour un identifiant invalide.
  - CA7 : format `ProblemDetail` et 405.
  - CA8 : pas de N+1, avec 1 commande d'une ligne contre 10 commandes de 3 lignes.
  - CA9 : pas de pagination, avec 21 commandes (soit plus que les 20 de la page par défaut de Spring Data).
- **Q1 : forme de la réponse.** Je recommande le tableau JSON brut. La pagination est exclue par A12 et le tableau est plus simple. En contrepartie, ajouter la pagination plus tard casserait le contrat, ce que l'enveloppe éviterait.
- **Q2 : lignes incluses ou résumé.** Je recommande la liste complète, parce que C10 est le seul contrat de commande défini. Le coût SQL reste borné.
- **Q3 : départage.** Ma proposition est l'`id` décroissant. A12 ne le prévoit pas, donc elle est à valider. L'index `orders(customer_id, created_at DESC)` ne couvre pas l'`id`. Si le dev veut l'étendre, ce sera une nouvelle migration.
- **Q4 : borne SQL.** CA8 impose le même nombre de requêtes dans les deux cas et propose au plus 3. Il faut la fixer avec le dev.
- **Q5 : analogie avec CTT-15.** J'ai repris par analogie pour la route client : 400 pour 0, négatif ou hors BIGINT, champ `id` dans `errors[]`, propriété `customerId`. C13 ne le fixe que pour `/orders/{id}`.
- **Q6 : statuts.** La liste contient toutes les commandes quel que soit leur statut. Je l'ai posée en question parce que A12 ne prévoit aucun filtre. On ne peut pas le tester tant que seul `PENDING` existe.
- **Écrit pour la proposition.** Les critères supposent le tableau brut et les lignes incluses. Ils sont à adapter si Dan tranche autrement.
- **Seuils et délais.** Les seuils 100,00 / 100,01 et 150,00 / 150,01, les délais et le stock exact ne s'appliquent pas à une lecture. Je l'ai motivé en section 5.


**Agent** · 2026-12-15 18:08 UTC

> *Outil `Grep`*


**Agent** · 2026-12-15 18:10 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-16-liste-commandes-client.md


**Agent** · 2026-12-15 18:10 UTC

J'ai mis la story à jour pour la pagination dans `<projet>/docs/stories/CTT-16-liste-commandes-client.md` (révision 2). Elle compte maintenant 11 critères (CA1 à CA11) et reste courte.

## Rapport au lead

- **Section 3, « Décisions de pagination proposées » (P1 à P7).** Elle reprend vos propositions : `page` et `size`, tri fixe, enveloppe, page vide au-delà de la dernière, 400 sur paramètres invalides, priorité 400 → 400 → 404, SQL ≤ 4. Elle est à valider par Dan. `decisions.md` ne contient pas encore de décision C14, donc A12 renvoie vers un point qui n'existe pas. Je l'ai signalé dans la story.
- **Critères modifiés.**
  - CA1 : le tri piégé est conservé et vérifié sur deux pages avec `size=2`.
  - CA2 : le départage par `id` décroissant est testé quand la frontière de page tombe entre deux commandes de même date.
  - CA3 et CA4 : ils utilisent l'enveloppe.
  - CA8 : le 404 vaut quelle que soit la page.
  - CA9 : 400 sur l'identifiant d'URL, et 400 prioritaire sur le 404 quand `size` est invalide.
  - CA10 : format des erreurs, plus le 405 sur un `POST`.
  - CA11 : SQL ≤ 4 pour 1 commande contre 10 commandes de 3 lignes, avec une clause `LIMIT` dans la requête de page et aucun avertissement Hibernate de pagination en mémoire.
- **Critères ajoutés.**
  - CA5 : 21 commandes, soit 20 sur la page 0 et 1 sur la page 1, totaux 21/2.
  - CA6 : `size` à 1, 21 et 100, plus les pages au-delà de la dernière.
  - CA7 : 400 sur `page` ou `size` invalides, avec le champ en cause.
  - L'ancien critère « sans pagination » est supprimé.
- **Anciennes questions.** Q1 est marquée remplacée par l'enveloppe. Q2, Q3, Q5 et Q6 sont tranchées. Q4 devient P7.
- **Questions restantes.**
  - Q7 : quand plusieurs erreurs se cumulent, `errors` liste-t-il toutes les erreurs ou seulement la première ?
  - Q8 : `page` hors `int`, paramètre vide ou répété, paramètres inconnus comme `sort`. Je propose qu'ils soient ignorés, sans les tester.
  - Q9 : `page` et `size` de la réponse reflètent-ils les valeurs demandées, même sur une page vide ?
