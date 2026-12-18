# po : Story CTT-19 verrou annulation (2026-12-16)


---

**Agent principal** · 2026-12-16 02:51 UTC

Écris la story CTT-19 « Verrouillage pessimiste de l'annulation » dans docs/stories/CTT-19-verrou-annulation.md, sur le modèle **court** de docs/stories/CTT-18-verrou-confirmation.md (6 critères au plus). Sources : docs/decisions.md (C16, C16b, C18, C19, **C20** = cadrage validé), docs/stories/CTT-11-annulation-commande.md (CA8, CA9) et docs/stories/CTT-17-expiration-reservations.md (CA9). Ne lis pas le PDF.

Critères Given/When/Then datés et chiffrés (stock exact, version), en ordre forcé (transactions entrelacées) pour être déterministes : deux annulations → 200 puis 409 INVALID_ORDER_STATUS (`detail` exact, `currentStatus` CANCELLED), stock rendu une fois ; confirmation première puis annulation → l'annulation attend puis annule (200, stock rendu) ; annulation première puis confirmation → 409 INVALID_ORDER_STATUS (message de confirmation) ; job premier → annulation 409 INVALID_ORDER_STATUS, stock rendu une fois ; annulation première → le job saute la commande ; coût SQL d'une annulation réussie = 3 + n avec `for no key update` visible et l'UPDATE de la commande en dernier ; filet `@Version` : une écriture périmée reste refusée (critère technique bref). Non-régression CTT-11 mentionnée. Hors périmètre : tout le reste. ## Rapport au lead (5 lignes max).


**Agent** · 2026-12-16 02:51 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-18-verrou-confirmation.md


**Agent** · 2026-12-16 02:51 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-16 02:51 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-11-annulation-commande.md


**Agent** · 2026-12-16 02:51 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-17-expiration-reservations.md


**Agent** · 2026-12-16 02:52 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-19-verrou-annulation.md


**Agent** · 2026-12-16 02:52 UTC

J'ai écrit la story CTT-19 dans `<projet>/docs/stories/CTT-19-verrou-annulation.md`. Rien n'a été relancé ni testé, et je ne l'ai pas relue après écriture.

## Rapport au lead

- **Fichier :** `docs/stories/CTT-19-verrou-annulation.md`, 6 critères (CA1 à CA6) sur le modèle court de CTT-18.
- **Critères :**
  - CA1 : deux annulations, 200 puis 409 `INVALID_ORDER_STATUS`.
  - CA2 : confirmation première, l'annulation attend puis fait 200.
  - CA3 : annulation première, la confirmation reçoit 409 avec le message de confirmation.
  - CA4 : job contre annulation, avec (a) job premier et (b) annulation première.
  - CA5 : coût SQL 3 + n, soit 5 requêtes pour 2 produits et 4 pour 1, avec `for no key update` et l'UPDATE de la commande en dernier.
  - CA6 : un test minimal prouve que `@Version` refuse une écriture périmée.
- **Plafond de 6 :** j'ai fusionné « job premier » et « annulation première » dans CA4, comme le fait CTT-17 CA9. La non-régression CTT-11 (CA1 à CA7 inchangés) est dans la section 5.
- **Questions ouvertes :** aucune. Le coût SQL d'un refus et le résultat HTTP d'une écriture périmée ne sont pas fixés par C20, donc je ne les ai pas assertionnés. Je n'ai inventé aucune règle et n'ai écrit aucun code.
