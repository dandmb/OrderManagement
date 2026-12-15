# CTT-8 — F1 : calcul des remises et des frais de port

Statut : à valider par Dan. Branche : `feature/CTT-8-remises-frais-port`.
Sources : `docs/decisions.md` (A2, A3, A4, A7, A7b, bloc « Calcul du montant »), `docs/sujet-regles-visibles.md`.

## 1. User story

En tant que **service de commandes Carbookr**,
je veux **calculer le détail du montant d'une commande (sous-total, remise client, remise volume, frais de port, total)** à partir du statut du client, des lignes et de la zone de livraison,
afin de **facturer un montant juste, reproductible et identique pour toutes les commandes**, sans dépendre de l'API ni de la base.

Nature : calcul de domaine pur (Kotlin, sans Spring ni JPA, sans horloge). Entrées : statut client (`STANDARD` / `PREMIUM` / `VIP`), zone (`FRANCE` / `EUROPE` / `WORLD`), lignes (quantité, prix unitaire, poids unitaire). Sortie : sous-total, remise client, montant après remise client, remise volume, frais de port, total.

## 2. Règles applicables

| Réf. | Règle appliquée dans cette story |
|---|---|
| A2 | Cumul successif : remise client (STANDARD 0 %, PREMIUM 5 %, VIP 10 %) sur le sous-total, puis 5 % sur le montant après remise client si celui-ci est **strictement supérieur à 100 €**. Les remises ne portent jamais sur le port. |
| A3 | Livraison offerte (FRANCE uniquement) si le **sous-total brut** (Σ quantité × prix, avant toute remise) est **strictement supérieur à 150 €**. |
| A4 | Poids total = Σ quantité × poids unitaire. Tout kilo entamé est facturé. FRANCE : poids > 1 kg → `2 × ⌈poids − 1⌉`, sinon 0. EUROPE : `5 + 3 × ⌈poids⌉`. MONDE (`WORLD`) : `15 + 5 × ⌈poids⌉`. |
| A7 | Chaque montant du détail (sous-total, remise client, remise volume, port, total) est arrondi au centime, `HALF_UP`. Les seuils sont évalués sur le montant arrondi de l'étape précédente. Prix en entrée : 2 décimales max. |
| A7b | Plancher `max(0, total)`. Avec les règles visibles, ce cas est impossible (voir section 6). |
| CLAUDE.md | `BigDecimal` à 2 décimales, `RoundingMode.HALF_UP`, comparaisons avec `compareTo`. Aucun `Double`/`Float`. Domaine indépendant de Spring/JPA. |

Formules de référence :
```
sousTotal    = Σ quantité × prixUnitaire
remiseClient = arrondi(sousTotal × taux)            taux : STANDARD 0 %, PREMIUM 5 %, VIP 10 %
apresClient  = sousTotal − remiseClient
remiseVolume = apresClient > 100 ? arrondi(apresClient × 5 %) : 0
port         = f(zone, ⌈poids total⌉) ; 0 si FRANCE et sousTotal > 150
total        = max(0, apresClient − remiseVolume + port)
```
Convention de présentation (voir Q1) : les remises sont affichées comme des montants positifs retranchés.

## 3. Critères d'acceptation

Convention : sauf mention contraire, une seule ligne de quantité 1. « Port » = frais de port. Tous les montants en euros.
Calcul détaillé : sous-total (ST) → remise client (RC) → après client (AC) → remise volume (RV) → après remises → port → total.

### 3.1 Remises par statut client (sans remise volume)

**CA1 — STANDARD, aucune remise**
- Given un client STANDARD, zone FRANCE, une ligne 1 × 50,00 € de 0,500 kg
- When le montant est calculé
- Then ST = 50,00 ; RC = 50,00 × 0 % = 0,00 ; AC = 50,00 ; RV = 0,00 (50,00 ≤ 100) ; port = 0,00 (0,500 kg ≤ 1 kg) ; total = 50,00 − 0,00 + 0,00 = **50,00**

**CA2 — PREMIUM : 5 %**
- Given un client PREMIUM, zone FRANCE, une ligne 1 × 80,00 € de 0,500 kg
- When le montant est calculé
- Then ST = 80,00 ; RC = 80,00 × 5 % = 4,00 ; AC = 76,00 ; RV = 0,00 ; port = 0,00 ; total = **76,00**

**CA3 — VIP : 10 %**
- Given un client VIP, zone FRANCE, une ligne 1 × 80,00 € de 0,500 kg
- When le montant est calculé
- Then ST = 80,00 ; RC = 80,00 × 10 % = 8,00 ; AC = 72,00 ; RV = 0,00 ; port = 0,00 ; total = **72,00**

### 3.2 Seuil de la remise volume (évalué après remise client)

**CA4 — Seuil exact : 100,00 → pas de remise volume**
- Given un client STANDARD, zone FRANCE, une ligne 1 × 100,00 € de 1,000 kg
- When le montant est calculé
- Then ST = 100,00 ; RC = 0,00 ; AC = 100,00 ; RV = 0,00 (100,00 n'est pas > 100) ; port = 0,00 (1,000 kg ≤ 1 kg) ; total = **100,00**

**CA5 — 100,01 → remise volume**
- Given un client STANDARD, zone FRANCE, une ligne 1 × 100,01 € de 1,000 kg
- When le montant est calculé
- Then ST = 100,01 ; RC = 0,00 ; AC = 100,01 ; RV = 100,01 × 5 % = 5,0005 → **5,00** ; port = 0,00 ; total = 100,01 − 5,00 = **95,01**

**CA6 — Seuil évalué après remise client (PREMIUM, AC = 100,00 pile)**
- Given un client PREMIUM, zone FRANCE, une ligne 1 × 105,26 € de 1,000 kg
- When le montant est calculé
- Then ST = 105,26 ; RC = 105,26 × 5 % = 5,263 → 5,26 ; AC = 100,00 ; RV = 0,00 (100,00 n'est pas > 100) ; port = 0,00 ; total = **100,00**

**CA7 — Seuil évalué après remise client (PREMIUM, AC = 100,01)**
- Given un client PREMIUM, zone FRANCE, une ligne 1 × 105,27 € de 1,000 kg
- When le montant est calculé
- Then ST = 105,27 ; RC = 105,27 × 5 % = 5,2635 → 5,26 ; AC = 100,01 ; RV = 100,01 × 5 % = 5,0005 → 5,00 ; port = 0,00 ; total = 100,01 − 5,00 = **95,01**

**CA8 — VIP dont le sous-total dépasse 100 € mais pas le montant après remise client**
- Given un client VIP, zone FRANCE, une ligne 1 × 110,00 € de 1,000 kg
- When le montant est calculé
- Then ST = 110,00 (> 100) ; RC = 11,00 ; AC = 99,00 ; RV = 0,00 (99,00 ≤ 100, le seuil porte sur AC et non sur ST) ; port = 0,00 ; total = **99,00**

**CA9 — VIP, seuil exact après remise client**
- Given un client VIP, zone FRANCE, une ligne 1 × 111,11 € de 1,000 kg
- When le montant est calculé
- Then ST = 111,11 ; RC = 11,111 → 11,11 ; AC = 100,00 ; RV = 0,00 ; port = 0,00 ; total = **100,00**
- Given la même situation avec une ligne 1 × 111,12 €
- Then ST = 111,12 ; RC = 11,112 → 11,11 ; AC = 100,01 ; RV = 5,0005 → 5,00 ; port = 0,00 ; total = 100,01 − 5,00 = **95,01**

**CA10 — Cumul successif VIP (200 € → 171 €)**
- Given un client VIP, zone FRANCE, une ligne 1 × 200,00 € de 3,000 kg
- When le montant est calculé
- Then ST = 200,00 ; RC = 20,00 ; AC = 180,00 ; RV = 180,00 × 5 % = 9,00 (appliquée sur 180, pas sur 200) ; après remises = 171,00 ; port = 0,00 (ST brut 200 > 150, livraison offerte malgré 3 kg) ; total = **171,00**

### 3.3 Frais de port FRANCE selon le poids (ST ≤ 150, client STANDARD, ligne 1 × 50,00 €)

Pour CA11 à CA14 : ST = 50,00 ; RC = 0,00 ; AC = 50,00 ; RV = 0,00 ; seul le port varie.

**CA11 — 1,000 kg → 0 €** : poids 1,000 non > 1 → port = **0,00** ; total = 50,00 + 0,00 = **50,00**
**CA12 — 1,001 kg → 2 €** : 1,001 > 1 ; ⌈1,001 − 1⌉ = ⌈0,001⌉ = 1 ; port = 2 × 1 = **2,00** ; total = **52,00**
**CA13 — 2,000 kg → 2 €** : ⌈2,000 − 1⌉ = ⌈1,000⌉ = 1 ; port = **2,00** ; total = **52,00**
**CA14 — 2,001 kg → 4 €** : ⌈2,001 − 1⌉ = ⌈1,001⌉ = 2 ; port = 2 × 2 = **4,00** ; total = **54,00**

(Given/When/Then identiques : client STANDARD, zone FRANCE, une ligne 1 × 50,00 € dont le poids unitaire vaut la valeur indiquée ; When le montant est calculé.)

### 3.4 Livraison offerte en France (sous-total brut > 150 €)

**CA15 — Seuil exact : 150,00 → port dû**
- Given un client STANDARD, zone FRANCE, une ligne 1 × 150,00 € de 1,500 kg
- When le montant est calculé
- Then ST = 150,00 (non > 150, port non offert) ; RC = 0,00 ; AC = 150,00 ; RV = 150,00 × 5 % = 7,50 ; après remises = 142,50 ; port = 2 × ⌈1,5 − 1⌉ = 2 × 1 = 2,00 ; total = 142,50 + 2,00 = **144,50**

**CA16 — 150,01 → port offert**
- Given un client STANDARD, zone FRANCE, une ligne 1 × 150,01 € de 1,500 kg
- When le montant est calculé
- Then ST = 150,01 (> 150) ; RC = 0,00 ; AC = 150,01 ; RV = 7,5005 → 7,50 ; après remises = 142,51 ; port = 0,00 (offert) ; total = **142,51**

**CA17 — Brut > 150 mais montant après remises ≤ 150 : port offert quand même**
- Given un client VIP, zone FRANCE, une ligne 1 × 160,00 € de 2,500 kg
- When le montant est calculé
- Then ST = 160,00 (> 150) ; RC = 16,00 ; AC = 144,00 ; RV = 144,00 × 5 % = 7,20 ; après remises = 136,80 (≤ 150) ; port = 0,00 (le seuil porte sur le brut ; sans cela il serait de 2 × ⌈1,5⌉ = 4,00) ; total = **136,80**

**CA18 — Contre-exemple : brut = 150,00 avec remises → port dû**
- Given un client VIP, zone FRANCE, une ligne 1 × 150,00 € de 2,500 kg
- When le montant est calculé
- Then ST = 150,00 (non > 150) ; RC = 15,00 ; AC = 135,00 ; RV = 6,75 ; après remises = 128,25 ; port = 2 × ⌈2,5 − 1⌉ = 2 × ⌈1,5⌉ = 2 × 2 = 4,00 ; total = 128,25 + 4,00 = **132,25**

### 3.5 Frais de port EUROPE et MONDE (client STANDARD, ligne 1 × 50,00 €)

Pour CA19 à CA24 : ST = 50,00 ; RC = 0,00 ; AC = 50,00 ; RV = 0,00.

**CA19 — EUROPE 0,200 kg → 1 kg facturé** : ⌈0,2⌉ = 1 ; port = 5 + 3 × 1 = **8,00** ; total = **58,00**
**CA20 — EUROPE 2,500 kg → 3 kg facturés** : ⌈2,5⌉ = 3 ; port = 5 + 3 × 3 = **14,00** ; total = **64,00**
**CA21 — EUROPE 1,000 kg puis 1,001 kg** : 1,000 → ⌈1⌉ = 1 → port **8,00** → total **58,00** ; 1,001 → ⌈1,001⌉ = 2 → port 5 + 3 × 2 = **11,00** → total **61,00**
**CA22 — MONDE 0,200 kg** : ⌈0,2⌉ = 1 ; port = 15 + 5 × 1 = **20,00** ; total = **70,00**
**CA23 — MONDE 2,500 kg** : ⌈2,5⌉ = 3 ; port = 15 + 5 × 3 = **30,00** ; total = **80,00**

**CA24 — Pas de livraison offerte hors France**
- Given un client STANDARD, zone EUROPE, une ligne 1 × 200,00 € de 0,200 kg
- When le montant est calculé
- Then ST = 200,00 (> 150) ; RC = 0,00 ; AC = 200,00 ; RV = 10,00 ; après remises = 190,00 ; port = 5 + 3 × 1 = 8,00 (non offert) ; total = **198,00**
- Given la même commande en zone WORLD avec 2,500 kg
- Then port = 15 + 5 × 3 = 30,00 (non offert) ; total = 190,00 + 30,00 = **220,00**

### 3.6 Les remises ne portent jamais sur le port

**CA25 — VIP, EUROPE, 2,500 kg**
- Given un client VIP, zone EUROPE, une ligne 1 × 200,00 € de 2,500 kg
- When le montant est calculé
- Then ST = 200,00 ; RC = 20,00 ; AC = 180,00 ; RV = 9,00 ; après remises = 171,00 ; port = 5 + 3 × 3 = **14,00** (identique à CA20, ni réduit par la remise VIP ni par la remise volume) ; total = 171,00 + 14,00 = **185,00**

### 3.7 Arrondis HALF_UP au centime

**CA26 — Remise client sur un demi-centime**
- Given un client PREMIUM, zone FRANCE, une ligne 1 × 10,10 € de 0,500 kg
- When le montant est calculé
- Then ST = 10,10 ; RC = 10,10 × 5 % = 0,505 → **0,51** (HALF_UP, pas 0,50) ; AC = 10,10 − 0,51 = 9,59 ; RV = 0,00 ; port = 0,00 ; total = **9,59**

**CA27 — Remise volume sur un demi-centime**
- Given un client STANDARD, zone FRANCE, une ligne 1 × 100,10 € de 1,000 kg
- When le montant est calculé
- Then ST = 100,10 ; RC = 0,00 ; AC = 100,10 ; RV = 100,10 × 5 % = 5,005 → **5,01** (HALF_UP, pas 5,00) ; port = 0,00 ; total = 100,10 − 5,01 = **95,09**

### 3.8 Plusieurs lignes et poids total

**CA28 — Poids total = Σ quantité × poids unitaire (deux lignes)**
- Given un client PREMIUM, zone FRANCE, deux lignes : A = 2 × 30,00 € à 0,400 kg l'unité ; B = 3 × 12,50 € à 0,700 kg l'unité
- When le montant est calculé
- Then ST = 2 × 30,00 + 3 × 12,50 = 60,00 + 37,50 = 97,50 ; poids total = 2 × 0,400 + 3 × 0,700 = 0,800 + 2,100 = 2,900 kg ; RC = 97,50 × 5 % = 4,875 → 4,88 ; AC = 92,62 ; RV = 0,00 (92,62 ≤ 100) ; port = 2 × ⌈2,9 − 1⌉ = 2 × ⌈1,9⌉ = 2 × 2 = 4,00 (ST 97,50 ≤ 150) ; total = 92,62 + 4,00 = **96,62**
- Note : la somme des poids unitaires (1,100 kg) donnerait un port de 2,00 ; le résultat 96,62 prouve que la quantité multiplie bien le poids.

**CA29 — Quantité > 1 sur une seule ligne**
- Given un client STANDARD, zone FRANCE, une ligne 3 × 20,00 € à 0,400 kg l'unité
- When le montant est calculé
- Then ST = 60,00 ; RC = 0,00 ; AC = 60,00 ; RV = 0,00 ; poids total = 1,200 kg ; port = 2 × ⌈0,2⌉ = 2,00 (alors que 0,400 kg seul donnerait 0) ; total = **62,00**

### 3.9 Cohérence du détail

**CA30 — Invariants du détail**
- Given n'importe quelle combinaison valide (statut × zone × poids × montants) du jeu de tests paramétré
- When le montant est calculé
- Then chaque montant a exactement 2 décimales ; AC = ST − RC ; total = AC − RV + port ; total ≥ 0 ; port ≥ 0 ; RC ≥ 0 ; RV ≥ 0 ; le calcul est pur et déterministe (mêmes entrées → mêmes sorties, aucune dépendance à l'horloge).

## 4. Tableau récapitulatif des exemples

Poids en kg (poids total de la commande). Montants en €.

| CA | Statut | Zone | Lignes (qté × prix) | Poids | ST | RC | AC | RV | Port | Total |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | STANDARD | FRANCE | 1 × 50,00 | 0,500 | 50,00 | 0,00 | 50,00 | 0,00 | 0,00 | 50,00 |
| 2 | PREMIUM | FRANCE | 1 × 80,00 | 0,500 | 80,00 | 4,00 | 76,00 | 0,00 | 0,00 | 76,00 |
| 3 | VIP | FRANCE | 1 × 80,00 | 0,500 | 80,00 | 8,00 | 72,00 | 0,00 | 0,00 | 72,00 |
| 4 | STANDARD | FRANCE | 1 × 100,00 | 1,000 | 100,00 | 0,00 | 100,00 | 0,00 | 0,00 | 100,00 |
| 5 | STANDARD | FRANCE | 1 × 100,01 | 1,000 | 100,01 | 0,00 | 100,01 | 5,00 | 0,00 | 95,01 |
| 6 | PREMIUM | FRANCE | 1 × 105,26 | 1,000 | 105,26 | 5,26 | 100,00 | 0,00 | 0,00 | 100,00 |
| 7 | PREMIUM | FRANCE | 1 × 105,27 | 1,000 | 105,27 | 5,26 | 100,01 | 5,00 | 0,00 | 95,01 |
| 8 | VIP | FRANCE | 1 × 110,00 | 1,000 | 110,00 | 11,00 | 99,00 | 0,00 | 0,00 | 99,00 |
| 9a | VIP | FRANCE | 1 × 111,11 | 1,000 | 111,11 | 11,11 | 100,00 | 0,00 | 0,00 | 100,00 |
| 9b | VIP | FRANCE | 1 × 111,12 | 1,000 | 111,12 | 11,11 | 100,01 | 5,00 | 0,00 | 95,01 |
| 10 | VIP | FRANCE | 1 × 200,00 | 3,000 | 200,00 | 20,00 | 180,00 | 9,00 | 0,00 | 171,00 |
| 11 | STANDARD | FRANCE | 1 × 50,00 | 1,000 | 50,00 | 0,00 | 50,00 | 0,00 | 0,00 | 50,00 |
| 12 | STANDARD | FRANCE | 1 × 50,00 | 1,001 | 50,00 | 0,00 | 50,00 | 0,00 | 2,00 | 52,00 |
| 13 | STANDARD | FRANCE | 1 × 50,00 | 2,000 | 50,00 | 0,00 | 50,00 | 0,00 | 2,00 | 52,00 |
| 14 | STANDARD | FRANCE | 1 × 50,00 | 2,001 | 50,00 | 0,00 | 50,00 | 0,00 | 4,00 | 54,00 |
| 15 | STANDARD | FRANCE | 1 × 150,00 | 1,500 | 150,00 | 0,00 | 150,00 | 7,50 | 2,00 | 144,50 |
| 16 | STANDARD | FRANCE | 1 × 150,01 | 1,500 | 150,01 | 0,00 | 150,01 | 7,50 | 0,00 | 142,51 |
| 17 | VIP | FRANCE | 1 × 160,00 | 2,500 | 160,00 | 16,00 | 144,00 | 7,20 | 0,00 | 136,80 |
| 18 | VIP | FRANCE | 1 × 150,00 | 2,500 | 150,00 | 15,00 | 135,00 | 6,75 | 4,00 | 132,25 |
| 19 | STANDARD | EUROPE | 1 × 50,00 | 0,200 | 50,00 | 0,00 | 50,00 | 0,00 | 8,00 | 58,00 |
| 20 | STANDARD | EUROPE | 1 × 50,00 | 2,500 | 50,00 | 0,00 | 50,00 | 0,00 | 14,00 | 64,00 |
| 21a | STANDARD | EUROPE | 1 × 50,00 | 1,000 | 50,00 | 0,00 | 50,00 | 0,00 | 8,00 | 58,00 |
| 21b | STANDARD | EUROPE | 1 × 50,00 | 1,001 | 50,00 | 0,00 | 50,00 | 0,00 | 11,00 | 61,00 |
| 22 | STANDARD | WORLD | 1 × 50,00 | 0,200 | 50,00 | 0,00 | 50,00 | 0,00 | 20,00 | 70,00 |
| 23 | STANDARD | WORLD | 1 × 50,00 | 2,500 | 50,00 | 0,00 | 50,00 | 0,00 | 30,00 | 80,00 |
| 24a | STANDARD | EUROPE | 1 × 200,00 | 0,200 | 200,00 | 0,00 | 200,00 | 10,00 | 8,00 | 198,00 |
| 24b | STANDARD | WORLD | 1 × 200,00 | 2,500 | 200,00 | 0,00 | 200,00 | 10,00 | 30,00 | 220,00 |
| 25 | VIP | EUROPE | 1 × 200,00 | 2,500 | 200,00 | 20,00 | 180,00 | 9,00 | 14,00 | 185,00 |
| 26 | PREMIUM | FRANCE | 1 × 10,10 | 0,500 | 10,10 | 0,51 | 9,59 | 0,00 | 0,00 | 9,59 |
| 27 | STANDARD | FRANCE | 1 × 100,10 | 1,000 | 100,10 | 0,00 | 100,10 | 5,01 | 0,00 | 95,09 |
| 28 | PREMIUM | FRANCE | 2 × 30,00 (0,400) + 3 × 12,50 (0,700) | 2,900 | 97,50 | 4,88 | 92,62 | 0,00 | 4,00 | 96,62 |
| 29 | STANDARD | FRANCE | 3 × 20,00 (0,400) | 1,200 | 60,00 | 0,00 | 60,00 | 0,00 | 2,00 | 62,00 |

## 5. Cas limites (synthèse)

| Seuil | Valeur juste en dessous / pile | Valeur juste au-dessus | CA |
|---|---|---|---|
| Remise volume (AC > 100) | AC = 100,00 → pas de remise | AC = 100,01 → remise 5 % | 4, 5, 6, 7, 9 |
| Seuil évalué sur AC et non sur ST | ST 110,00 / AC 99,00 → pas de remise | — | 8 |
| Livraison offerte (ST brut > 150) | 150,00 → port dû | 150,01 → offert | 15, 16 |
| Offerte sur le brut, pas sur le net | brut 160,00 / net 136,80 → offert | brut 150,00 / net 128,25 → port dû | 17, 18 |
| Port FRANCE, poids | 1,000 kg → 0 € ; 2,000 kg → 2 € | 1,001 kg → 2 € ; 2,001 kg → 4 € | 11 à 14 |
| Port EUROPE/MONDE, kilo entamé | 0,2 kg → 1 kg ; 1,000 kg → 1 kg | 1,001 kg → 2 kg ; 2,5 kg → 3 kg | 19 à 23 |
| Arrondi demi-centime | 0,505 → 0,51 ; 5,005 → 5,01 ; 4,875 → 4,88 | 5,0005 → 5,00 (3e décimale 0, arrondi vers le bas) | 5, 26, 27, 28 |

Délais (14 min 59 s / 15 min ; 23 h 59 / 24 h) et stock exact : **non applicables à cette story** (pas d'horloge ni de stock dans le calcul). Ils relèvent de CTT-9.

## 6. Plancher « jamais négatif » (A7b)

Avec les règles visibles, le total ne peut pas être négatif : AC = ST − RC avec RC ≤ 10 % de ST, donc AC ≥ 0 ; RV ≤ 5 % de AC, donc AC − RV ≥ 0 ; le port est ≥ 0. Le plancher `max(0, total)` est donc inatteignable. Aucun critère artificiel n'est inventé.

Traitement proposé :
1. Implémenter `max(0, …)` dans le calcul comme garde défensive (A7b), commentée en anglais comme invariant.
2. Couvrir l'invariant par CA30 (jeu paramétré statut × zone × poids × montants : total ≥ 0 et total = AC − RV + port), sans scénario forcé.
3. Mentionner dans le README que le plancher existe mais ne peut pas se déclencher.

## 7. Hors périmètre

- Création de commande, persistance, statuts de commande, API REST, DTO, `ProblemDetail` et codes d'erreur : CTT-9.
- Validation des entrées (au moins une ligne, quantité ≥ 1, produit en double, zone ou client inconnu, prix à 2 décimales max, poids négatif) : A11, CTT-9. Le calcul suppose des entrées déjà valides.
- Stock, réservation de 15 min, expiration, confirmation, annulation et fenêtre de 24 h (A5, A6, A9, A10, A13) : CTT-9 et suivantes.
- Catalogue produits et clients, copie du prix et du poids dans la ligne (A8) ; liste des commandes d'un client (A12).
- Devises autres que l'euro, TVA, promotions autres que celles décrites.
- Les deux règles invisibles du PDF (remise de 20 % au-delà de 150 €, réservation de 30 min pour les VIP) : non implémentées, signalées dans le README uniquement.

## 8. Questions ouvertes — tranchées par le lead (2026-12-15)

- **Q1** → montants de remise **positifs**, retranchés du total (détail et JSON de CTT-9).
- **Q2** → sans objet : `product.unit_weight_kg > 0` (contrainte V1) et quantité ≥ 1, donc poids total > 0.
- **Q3** → poids à **3 décimales** (`NUMERIC(10,3)`).
- **Q4** → prix nul interdit : `product.unit_price > 0` (contrainte V1).
- **Q5** → montants toujours exposés avec **2 décimales** (domaine et JSON).

Questions telles que posées par le PO :

- **Q1** — Représentation des remises dans le détail : montants positifs retranchés (hypothèse de cette story) ou négatifs ? À fixer avant la story API (CTT-9) ; sans impact sur les valeurs absolues ci-dessus.
- **Q2** — Poids total égal à 0 (poids unitaires à 0) : la formule A4 donne EUROPE 5 + 3 × 0 = 5 € et MONDE 15 + 5 × 0 = 15 €, FRANCE 0 €. Est-ce voulu, ou un minimum d'1 kg est-il facturé ? Non couvert par un CA tant que non tranché.
- **Q3** — Précision des poids unitaires : A7 ne fixe que celle des prix. Cette story suppose des poids en `BigDecimal` jusqu'à 3 décimales (g près). À confirmer, ainsi que le rejet éventuel de poids négatifs (CTT-9).
- **Q4** — Sous-total à 0 (prix unitaire à 0 autorisé ?) : le calcul reste défini (total = port), mais l'autorisation d'un prix nul relève de la validation (CTT-9).
- **Q5** — Les montants sont-ils exposés avec toujours 2 décimales (ex. `0.00`) ? Cette story l'exige pour le domaine (CA30) ; à confirmer pour le format JSON de CTT-9.

## Rapport au lead

- Fichier produit : `/Users/bizwa_dan/Documents/carbookr-test-technique/docs/stories/CTT-8-remises-frais-port.md`.
- 30 critères d'acceptation (CA1 à CA30), 36 lignes chiffrées dans le tableau récapitulatif (certains CA ont des sous-cas a/b), tous recalculés à la main.
- Couverts : statuts, seuil 100,00 / 100,01 évalué après remise client (dont VIP 110,00 → 99,00), cumul VIP 200 → 171, port FRANCE 1,000 / 1,001 / 2,000 / 2,001 kg, offert 150,00 / 150,01 sur le brut (dont brut 160 / net 136,80), EUROPE/MONDE au kilo supérieur, remises hors port, demi-centimes (0,505 ; 5,005 ; 4,875), plusieurs lignes.
- A7b : cas impossible démontré en section 6 ; garde défensive `max(0, …)` plus test d'invariant (CA30), sans cas artificiel.
- Délais 14:59 / 15:00, 23:59 / 24 h et stock exact : hors périmètre (CTT-9).
- Questions ouvertes : 5 (Q1 signe des remises, Q2 poids total 0, Q3 précision des poids, Q4 prix nul, Q5 format des décimales).
- Aucune règle invisible du PDF utilisée ; PDF non lu ; aucun code écrit.
