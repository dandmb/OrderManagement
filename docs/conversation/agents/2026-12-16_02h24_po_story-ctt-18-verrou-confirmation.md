# po : Story CTT-18 verrou confirmation (2026-12-16)


---

**Agent principal** · 2026-12-16 02:24 UTC

Écris la story CTT-18 « Verrouillage pessimiste de la confirmation » dans docs/stories/CTT-18-verrou-confirmation.md, format de docs/stories/CTT-11-annulation-commande.md mais **courte** (le lead veut simple : 5 à 6 critères au plus). Sources : docs/decisions.md (A13, C15b, C18, **C19** = cadrage validé), docs/stories/CTT-10-confirmation-commande.md (CA13, Q15) et docs/stories/CTT-17-expiration-reservations.md (CA8). Ne lis pas le PDF.

Critères Given/When/Then datés et chiffrés (stock exact), centrés sur la concurrence, avec ordre forcé (transactions entrelacées) pour être déterministes : deux confirmations simultanées → 200 puis 409 INVALID_ORDER_STATUS (`detail` exact, `currentStatus` CONFIRMED), aucune CONCURRENT_MODIFICATION ; une transaction tient le verrou, la confirmation attend puis voit l'état modifié ; job premier → confirmation 409 RESERVATION_EXPIRED (`detail` exact) et stock rendu une fois ; confirmation première → le job saute la commande et la retrouve CONFIRMED ; comportement non concurrent inchangé (régression CTT-10) ; coût SQL d'une confirmation réussie = 3 requêtes (lecture verrouillée sans jointure, lignes, UPDATE) avec le verrou `FOR NO KEY UPDATE` visible dans le SQL. Hors périmètre : annulation (CTT-19). Questions ouvertes seulement si vraie ambiguïté. ## Rapport au lead (6 lignes max).


**Agent** · 2026-12-16 02:24 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-16 02:24 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-11-annulation-commande.md


**Agent** · 2026-12-16 02:24 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-10-confirmation-commande.md


**Agent** · 2026-12-16 02:24 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-17-expiration-reservations.md


**Agent** · 2026-12-16 02:25 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-18-verrou-confirmation.md


**Agent** · 2026-12-16 02:25 UTC

La story CTT-18 est écrite : `<projet>/docs/stories/CTT-18-verrou-confirmation.md`. Je n'ai pas écrit de code et je n'ai pas lu le PDF.

## Rapport au lead

- **Critères :** 6 (CA1 à CA6). CA1 est la double confirmation, 200 puis 409 `INVALID_ORDER_STATUS`. CA2 est le verrou tenu, puis l'état modifié vu. CA3 est le job premier, 409 `RESERVATION_EXPIRED`, stock rendu une fois. CA4 est la confirmation première, le job saute la commande. CA5 est la régression CTT-10. CA6 est le coût SQL.
- **Remplacements :** CA1 à CA4 remplacent CA13 de CTT-10 et CA8 de CTT-17, sans tolérance d'entrelacement. L'ordre est forcé par des transactions entrelacées. Les stocks, les versions (`v + 1`) et les montants sont calculés à la main dans chaque critère.
- **Concurrence :** aucun critère ne renvoie `CONCURRENT_MODIFICATION`, et les `detail` sont les messages exacts de CTT-10 et CTT-17.
- **Coût SQL :** CA6 vérifie 3 requêtes exactement. Ce sont la lecture de la commande seule, sans jointure et avec `for no key update` dans le SQL, puis les lignes, puis l'UPDATE. Le test se fait avec 2 lignes (total 101,75).
- **Seuils :** les seuils 100 et 150, les poids et la limite de 24 h sont déclarés non applicables, avec le motif. L'annulation est hors périmètre (CTT-19). Les bornes 14 min 59,999999 s et 15 min pile sont couvertes (CA3, CA4, CA5).
- **Questions ouvertes :** aucune. Le coût SQL d'un refus n'est pas fixé par C19, donc je ne l'ai pas assertionné.
