# po : Story CTT-17 expiration (2026-12-16)


---

**Agent principal** · 2026-12-16 00:53 UTC

Écris la story CTT-17 « Expiration automatique des réservations » dans docs/stories/CTT-17-expiration-reservations.md, même format que docs/stories/CTT-11-annulation-commande.md. Sources : docs/decisions.md (A5, A6, A9, A13, C15, C15b, C16, C16b, **C17** = cadrage validé par le lead), docs/sujet-regles-visibles.md. Ne lis pas le PDF. Le lead veut une story simple et lisible, sans critère superflu.

Le job n'expose pas d'API : les critères se formulent en « Given données + horloge contrôlée, When un passage du job est exécuté, Then état en base / via GET et stock exact ». Couvre au minimum : commande PENDING expirée (15 min pile et au-delà) → CANCELLED/RESERVATION_EXPIRED, échéance null, stock rendu exactement (plusieurs produits) ; 14 min 59,999999 s → non touchée ; CONFIRMED et CANCELLED jamais touchées ; lot limité à 100 par passage (101 expirées → 100 puis 1 au passage suivant, plus anciennes d'abord) ; passage sans commande expirée → rien, pas de log ; erreur sur une commande n'empêche pas les autres ; après expiration, confirmer → 409 RESERVATION_EXPIRED (message avec l'heure createdAt + 15 min) et annuler → 409 INVALID_ORDER_STATUS ; concurrence : deux passages simultanés (chaque commande expirée une fois, stock rendu une fois), job contre confirmation et job contre annulation (un seul gagnant, stock cohérent, pas d'interblocage) ; job désactivé en test et délai réglable (critère technique bref). Questions ouvertes numérotées Q18… seulement s'il reste une vraie ambiguïté, avec recommandation. ## Rapport au lead (8 lignes max).


**Agent** · 2026-12-16 00:53 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-16 00:53 UTC

> *Outil `Read`* : <projet>/docs/sujet-regles-visibles.md


**Agent** · 2026-12-16 00:53 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-11-annulation-commande.md


**Agent** · 2026-12-16 00:53 UTC

> *Outil `Grep`*


**Agent** · 2026-12-16 00:53 UTC

> *Outil `Grep`*


**Agent** · 2026-12-16 00:55 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-17-expiration-reservations.md


**Agent** · 2026-12-16 00:55 UTC

J'ai écrit la story CTT-17 dans `<projet>/docs/stories/CTT-17-expiration-reservations.md`, au même format que CTT-11. Rien n'a été exécuté.

## Rapport au lead
- La story compte 10 critères (CA1 à CA10) :
  - CA1 : expiration multi-produits avec stock rendu exactement.
  - CA2 : frontière 14 min 59,999999 s / 15 min pile, avec la vérification du log.
  - CA3 : les commandes CONFIRMED et CANCELLED ne sont jamais touchées.
  - CA4 : lot de 100, puis la 101e au passage suivant.
  - CA5 : une erreur sur une commande n'empêche pas les autres.
  - CA6 : après expiration, confirmer donne 409 `RESERVATION_EXPIRED` et annuler donne 409 `INVALID_ORDER_STATUS`.
  - CA7 : deux passages simultanés.
  - CA8 : job contre confirmation.
  - CA9 : job contre annulation.
  - CA10 : job désactivé en test et délai réglable.
- Chaque critère détaille ses montants et ses stocks avant et après. Les seuils 100/150, les poids 1,000/1,001 kg et le délai 24 h sont déclarés non applicables, avec le motif.
- **Concurrence job contre API (CA8, CA9) :** je l'ai formulée en deux transactions entrelacées déterministes. L'horloge est unique : à 15 min pile, la confirmation est déjà refusée, donc on ne peut pas simuler les deux au même instant. CA9 ajoute une variante avec de vrais threads, sur deux produits, pour couvrir l'ordre des verrous.
- **Messages d'erreur :** le texte de `RESERVATION_EXPIRED` vient de CTT-10, celui de `INVALID_ORDER_STATUS` de CTT-11. Pour la commande déjà annulée par le job, l'heure du message est calculée depuis `createdAt` + 15 min (C16b).
- **Q18 :** le niveau du log d'erreur n'est pas précisé par C17. Je recommande `ERROR`, avec l'identifiant de la commande et la cause.
- **Q19 :** une commande qui échoue toujours serait réessayée à chaque passage. Si 100 commandes ou plus étaient dans ce cas, elles occuperaient tout le lot et bloqueraient les suivantes. Je recommande de ne pas le traiter en V1 et de le signaler dans le README.
- Aucune règle inventée.
