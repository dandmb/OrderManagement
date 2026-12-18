# po : Story PO CTT-8 remises et port (2026-12-15)


---

**Agent principal** · 2026-12-15 01:09 UTC

Rédige la story CTT-8 — « F1 : calcul des remises et des frais de port ». Répertoire : <projet>. Livrable : docs/stories/CTT-8-remises-frais-port.md.

Contexte : cette story couvre UNIQUEMENT le calcul du montant d'une commande (domaine pur, sans API ni base) : à partir du statut client, des lignes (quantité, prix unitaire, poids unitaire) et de la zone de livraison, produire le détail : sous-total, remise client, remise volume, frais de port, total. La création de commande, le stock et l'API sont dans CTT-9 (hors périmètre).

Sources : docs/decisions.md (A2, A2 bis, A3, A4, A7, A7b et le bloc « Calcul du montant »), docs/sujet-regles-visibles.md, CLAUDE.md. Ne lis pas le PDF.

Exigences sur les critères d'acceptation :
- Calcule chaque exemple à la main, étape par étape (sous-total → remise client → après client → remise volume → port → total), arrondis HALF_UP au centime.
- Couvre au minimum :
  * remises : STANDARD / PREMIUM / VIP sans remise volume ; seuil de la remise volume à 100,00 € exactement (pas de remise) et 100,01 € (remise), évalué APRÈS remise client (ex. un VIP dont le sous-total dépasse 100 € mais dont le montant après remise client ne le dépasse pas) ; cumul successif (ex. VIP 200 € → 171 €) ;
  * port FRANCE : poids ≤ 1 kg (0 €), 1,001 kg (2 €), 2,000 kg (2 €), 2,001 kg (4 €) ; livraison offerte si sous-total BRUT > 150 € : 150,00 (port dû) / 150,01 (offert), y compris un cas où le sous-total brut dépasse 150 € mais le montant après remises non (offert quand même) ;
  * port EUROPE et MONDE : poids fractionnaire arrondi au kilo supérieur (ex. 0,2 kg → 1 kg ; 2,5 kg → 3 kg), pas de livraison offerte hors France ;
  * remises jamais appliquées au port ;
  * arrondi : au moins un cas où une remise tombe sur un demi-centime ;
  * poids total = Σ quantité × poids unitaire ; plusieurs lignes ;
  * plancher « jamais négatif » : indique explicitement qu'avec les règles visibles ce cas est impossible (A7b) et propose comment le traiter (sans inventer de cas artificiel).
- Les règles sur la validation des entrées (quantité ≥ 1, etc.) relèvent de CTT-9 : mets-les hors périmètre, sauf si un cas est indispensable au calcul.
- Présente un tableau récapitulatif des exemples chiffrés (entrées → détail attendu) en plus des Given/When/Then, pour que le dev et le testeur l'utilisent directement.
- Toute ambiguïté non tranchée par decisions.md va dans « Questions ouvertes ».

Termine par « ## Rapport au lead ».


**Agent** · 2026-12-15 01:09 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-15 01:09 UTC

> *Outil `Read`* : <projet>/docs/sujet-regles-visibles.md


**Agent** · 2026-12-15 01:09 UTC

> *Outil `Glob`*


**Agent** · 2026-12-15 01:11 UTC

> *Outil `Write`* : <projet>/docs/stories/CTT-8-remises-frais-port.md


**Agent** · 2026-12-15 01:11 UTC

Story CTT-8 rédigée : `<projet>/docs/stories/CTT-8-remises-frais-port.md`

## Rapport au lead
- **Fichier produit :** le chemin ci-dessus. Je n'ai écrit aucun code et je n'ai pas lu le PDF.
- **Critères :** 30 critères d'acceptation (CA1 à CA30). Le tableau récapitulatif compte 34 lignes, car certains critères ont des sous-cas a/b. Chaque montant est calculé à la main, étape par étape.
- **Seuils couverts :**
  - Remise volume : 100,00 (pas de remise) et 100,01 (remise), évalué après remise client. Cas VIP 110,00 → 99,00 : le sous-total dépasse 100 € mais pas le montant après remise client. Cumul VIP 200 → 171.
  - Port FRANCE : 1,000 / 1,001 / 2,000 / 2,001 kg. Livraison offerte à 150,00 (port dû) et 150,01 (offert), avec un cas brut 160 / net 136,80 (offert quand même).
  - Hors France : EUROPE et MONDE, kilo entamé, jamais de livraison offerte.
- **Arrondis et lignes multiples :** trois demi-centimes (0,505 → 0,51 ; 5,005 → 5,01 ; 4,875 → 4,88), plus un cas à plusieurs lignes où Σ quantité × poids unitaire change le port.
- **Plancher A7b :** je démontre en section 6 que le cas est impossible avec les règles visibles. Je propose une garde défensive `max(0, …)` et un test d'invariant (CA30) plutôt qu'un scénario artificiel.
- **Hors périmètre :** la validation des entrées, le stock, les délais (14:59 / 15:00, 23:59 / 24 h) et l'API sont renvoyés à CTT-9. Les deux règles invisibles du PDF sont exclues.
- **Questions ouvertes (5) :**
  - Q1 : signe des remises dans le détail (positif ou négatif).
  - Q2 : poids total égal à 0, où la formule donne 5 € en EUROPE et 15 € en MONDE.
  - Q3 : précision des poids unitaires (3 décimales supposées).
  - Q4 : prix unitaire nul autorisé ou non.
  - Q5 : format des décimales dans le JSON.
- **Suite :** la story attend ta validation avant de passer au dev.
