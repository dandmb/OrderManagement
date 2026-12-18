# po : Story CTT-10 confirmation (2026-12-15)


---

**Agent principal** · 2026-12-15 20:44 UTC

Écris la story CTT-10 « Confirmation de commande » dans docs/stories/CTT-10-confirmation-commande.md, même format que docs/stories/CTT-15-consultation-commande.md et CTT-16-liste-commandes-client.md. Sources : docs/decisions.md (A5, A6, A9, A10, A13, C10, C11, C13, **C15** qui fixe le cadrage validé par le lead), docs/sujet-regles-visibles.md. Ne lis pas le PDF.

Critères d'acceptation testables (Given/When/Then) avec horloge contrôlée et exemples datés, couvrant au minimum : confirmation nominale (200, statut CONFIRMED, `reservationExpiresAt` null, stock inchangé, `cancellationReason` null) ; limite des 15 min (14 min 59,999999 s → 200 ; 15 min pile → 409) ; confirmation après expiration (409 RESERVATION_EXPIRED, commande CANCELLED/RESERVATION_EXPIRED persistée et visible par GET, stock de chaque produit rendu exactement) ; relance sur une commande expirée → même 409, stock non rendu deux fois ; commande déjà CONFIRMED → 409 INVALID_ORDER_STATUS avec le statut ; erreurs d'URL (400, 404) ; 405 sur GET ; contrat C10 étendu sur GET /orders/{id} et la liste ; concurrence (deux confirmations simultanées : une 200, une 409 CONCURRENT_MODIFICATION, stock cohérent). Le cas « annulée par le client » ne peut pas être produit avant CTT-11 : indique-le et prévois le critère pour CTT-11 ou via données de test.

Liste les questions ouvertes éventuelles (numérotées Q10, Q11…) avec ta recommandation. Termine par ## Rapport au lead (10 lignes max).


**Agent** · 2026-12-15 20:44 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-15 20:44 UTC

> *Outil `Read`* : <projet>/docs/sujet-regles-visibles.md


**Agent** · 2026-12-15 20:44 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-15-consultation-commande.md


**Agent** · 2026-12-15 20:44 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-16-liste-commandes-client.md


**Agent** · 2026-12-15 20:46 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-10-confirmation-commande.md


**Agent** · 2026-12-15 20:46 UTC

La story CTT-10 est écrite dans `<projet>/docs/stories/CTT-10-confirmation-commande.md`. Il s'agit seulement de la rédaction : je n'ai écrit aucun code et rien n'a été exécuté.

## Rapport au lead

- **Critères** : 15 critères d'acceptation (CA1 à CA15), avec horloge contrôlée, montants calculés à la main et détail du calcul.
- **Confirmation et délais** : couvre la confirmation nominale (stock inchangé), 14 min 59,999999 s → 200, 15 min pile et 15 min + 1 µs → 409 `RESERVATION_EXPIRED`, avec annulation enregistrée et stock rendu.
- **Expiration et relance** : couvre la confirmation après expiration avec deux produits et un stock exact à 0, puis la relance (stock non rendu deux fois).
- **Statuts, erreurs, contrat** : couvre `INVALID_ORDER_STATUS` pour une commande déjà confirmée, les erreurs d'URL (400, 404), le 405, le format des erreurs et le contrat C10 étendu sur POST, GET et liste.
- **Concurrence** : trois cas : deux confirmations de la même commande, deux confirmations d'une commande expirée, et deux commandes expirées qui partagent des produits.
- **Cas non produisibles par l'API** : « annulée par le client » (CA8) dépend de CTT-11, et « annulée par le job » (CA6) de CTT-17. Je les couvre par des données de test insérées en base, et CA8 devra être rejoué de bout en bout dans CTT-11.
- **Questions ouvertes** : six, avec recommandation, sans qu'aucune règle soit tranchée.
  - Q10 : précision du comparatif à 15 min (valeur stockée à la microseconde, ou valeur d'origine à la nanoseconde).
  - Q11 : `reservationExpiresAt` après annulation. Je recommande de conserver la valeur enregistrée ; CA4 ne l'asserte pas.
  - Q12 : noms des propriétés d'erreur (`orderId`, `currentStatus`).
  - Q13 : `null` explicite dans le JSON.
  - Q14 : corps de requête ignoré.
  - Q15 : au niveau HTTP, CA13 à CA15 acceptent plusieurs codes 409 selon l'entrelacement des threads.
- **Non applicables** : seuils 100 / 150, poids et délai 23 h 59 / 24 h, avec le motif indiqué dans la story.
