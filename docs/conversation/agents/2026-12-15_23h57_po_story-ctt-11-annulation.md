# po : Story CTT-11 annulation (2026-12-15)


---

**Agent principal** · 2026-12-15 23:57 UTC

Écris la story CTT-11 « Annulation de commande » dans docs/stories/CTT-11-annulation-commande.md, même format que docs/stories/CTT-10-confirmation-commande.md. Sources : docs/decisions.md (A5, A6, A10, A13, C10, C13, C15b, **C16** = cadrage validé par le lead), docs/sujet-regles-visibles.md. Ne lis pas le PDF. Le lead veut une story simple et lisible : pas de critère superflu.

Critères Given/When/Then avec horloge contrôlée et exemples datés et chiffrés (stock exact avant/après), couvrant au minimum : annulation d'une PENDING (200, CANCELLED/CUSTOMER_REQUEST, échéance conservée, stock rendu exactement, plusieurs produits) ; annulation d'une CONFIRMED (stock rendu, échéance null) ; limite 24 h (23 h 59 min 59,999999 s → 200 ; 24 h pile → 409 CANCELLATION_WINDOW_EXPIRED, rien écrit, stock inchangé) ; PENDING à réservation échue non traitée (L4) ; déjà CANCELLED (CUSTOMER_REQUEST ou RESERVATION_EXPIRED) → 409 INVALID_ORDER_STATUS, rien écrit, même au-delà de 24 h (statut avant fenêtre) ; messages `detail` exacts (C16-L6) et propriétés `orderId` (+ `currentStatus`) ; erreurs d'URL 400/404, 405 ; CA8 de CTT-10 rejoué de bout en bout (annuler puis confirmer → 409 INVALID_ORDER_STATUS avec le message de confirmation) ; concurrence : deux annulations simultanées (une 200, l'autre 409, stock rendu une fois), annulation et confirmation simultanées (états finaux cohérents). Contrat C10 inchangé hormis les valeurs.

Questions ouvertes éventuelles numérotées Q16, Q17… avec ta recommandation (seulement si une vraie ambiguïté subsiste). Termine par ## Rapport au lead (8 lignes max).


**Agent** · 2026-12-15 23:57 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-15 23:57 UTC

> *Outil `Read`* : <projet>/docs/sujet-regles-visibles.md


**Agent** · 2026-12-15 23:57 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-10-confirmation-commande.md


**Agent** · 2026-12-15 23:58 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-11-annulation-commande.md


**Agent** · 2026-12-15 23:58 UTC

J'ai écrit la story CTT-11 : `<projet>/docs/stories/CTT-11-annulation-commande.md`. Elle suit le format de CTT-10 et ne contient aucun code.

## Rapport au lead

- **Critères** : 9 critères (CA1 à CA9), avec le stock exact avant et après et le détail de chaque calcul.
- **Couverture** :
  - annulation d'une PENDING avec deux produits ;
  - annulation d'une CONFIRMED ;
  - fenêtre de 24 h : 23 h 59 min 59,999999 s donne 200, 24 h pile donne 409, y compris pour une CONFIRMED ;
  - PENDING à réservation échue non traitée (L4) ;
  - déjà CANCELLED, avec le statut vérifié avant la fenêtre ;
  - erreurs d'URL (400, 404) et 405 ;
  - CA8 de CTT-10 rejoué par l'API ;
  - deux annulations simultanées, puis annulation et confirmation simultanées.
- **Messages** : les `detail` exacts de C16-L6 et les propriétés `orderId` et `currentStatus` sont vérifiés. Le format ProblemDetail est une convention commune à tous les critères d'erreur, sans critère dédié.
- **Cas déjà CANCELLED / RESERVATION_EXPIRED** : je le produis par une donnée de test en base, car le job relève de CTT-17.
- **Seuils 100 / 150 et poids** : je les ai déclarés non applicables, avec le motif.
- **Questions ouvertes** : aucune. C16 et les Q11 à Q13 de CTT-10 tranchent les points ambigus.
- **Concurrence** : CA9 accepte deux états finaux cohérents. Une annulation qui arrive après une confirmation réussie est légitime et donne 200.
