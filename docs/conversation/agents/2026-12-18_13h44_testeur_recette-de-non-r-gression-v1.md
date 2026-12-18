# testeur : Recette de non-régression v1 (2026-12-18)


---

**Agent principal** · 2026-12-18 13:44 UTC

Recette finale de non-régression de la v1, avant livraison. Code : `develop` à jour (f7a4598), sur la branche `feature/CTT-26-recette-finale`. Ne commite rien, ne change pas de branche, ne modifie pas le code applicatif. Ne lis pas le PDF du sujet (un hook le refuse) ; les sources sont `docs/sujet-regles-visibles.md`, `docs/decisions.md` et les stories `docs/stories/*.md`. Attention : le hook refuse aussi les commandes Bash dont le texte contient une commande git d'écriture ; écris tes fichiers avec Write/Edit.

1. **Lance l'application toi-même en boîte noire** comme le prévoit ta fiche (port 8081, profil dev, base PostgreSQL du compose déjà démarrée ; JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home). Arrête-la à la fin.
2. **Écris un script de non-régression unique et rejouable** `docs/recette/scripts/recette-v1.py` (Python 3, bibliothèque standard seulement, URL de base en paramètre avec 8081 par défaut, code de sortie ≠ 0 si un cas échoue, une ligne PASS/FAIL par cas). Il couvre **toutes les stories validées** (CTT-8 remises et frais de port, CTT-9 création, CTT-10 confirmation, CTT-11 annulation, CTT-15 consultation, CTT-16 liste paginée, CTT-17 expiration des réservations, CTT-18/19 verrous) : cas nominaux, erreurs (statut HTTP + `code` du ProblemDetail), lecture stricte des identifiants (`0x1`, `%201`, hors Long → 400), et les deux **règles cachées non implémentées** (pas de remise de 20 % au-delà de 150 € ; un VIP garde 15 min de réservation). Pour l'expiration, ne recule que les dates de tes propres commandes, comme le prévoit ta fiche. La concurrence (CTT-18/19) : au minimum deux requêtes simultanées sur la même commande, un seul succès.
3. Vérifie aussi `/actuator/health`, `/actuator/info` (version), `/actuator/prometheus` (présence des 3 métriques métier) et `/v3/api-docs`.
4. **Rejoue la collection Postman** `docs/postman/order-management.postman_collection.json` contre 8081 si un moyen sans dépendance existe (sinon signale-le, l'agent principal la rejouera).
5. Rapport `docs/recette/recette-v1.md` : tableau story → cas → résultat, anomalies éventuelles avec reproduction, commande pour rejouer le script.
6. Dans les rapports existants `docs/recette/CTT-*.md` qui citent un script dans un dossier temporaire, ajoute une note en tête : « Script d'origine non conservé ; la non-régression est couverte par `docs/recette/scripts/recette-v1.py` (recette v1, 2026-12-18). »

## Rapport au lead (10 lignes max) : nombre de cas, PASS/FAIL, anomalies, fichiers écrits.


**Agent** · 2026-12-18 13:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:44 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-18 13:44 UTC

> *Outil `Read`* : <projet>/docs/sujet-regles-visibles.md


**Agent** · 2026-12-18 13:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:44 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-8-remises-frais-port.md


**Agent** · 2026-12-18 13:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:44 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:45 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:45 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:46 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:46 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:46 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:48 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:51 UTC

> *Outil `Write`* : <projet>/docs/recette/scripts/recette-v1.py


**Agent** · 2026-12-18 13:51 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:52 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:53 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:54 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:55 UTC

> *Outil `Write`* : <projet>/docs/recette/scripts/postman-runner.mjs


**Agent** · 2026-12-18 13:55 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:55 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:55 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:55 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:56 UTC

> *Outil `Write`* : <projet>/docs/recette/recette-v1.md


**Agent** · 2026-12-18 13:56 UTC

> *Outil `Bash`*


**Agent** · 2026-12-18 13:56 UTC

## Rapport au lead

- **Cas du script** : 183 cas, 182 PASS, 0 FAIL, 1 SKIP. Le SKIP est CTT-16 CA3 (client sans commande). Les 3 clients de démonstration ont déjà des commandes et aucune route ne permet d'en créer, donc le cas ne s'exécute que sur une base neuve. Le script tourne en 50 s environ, rejoué deux fois avec le même résultat. Une copie avec 3 attendus volontairement faux a donné 3 FAIL et le code de sortie 1.
- **Postman** : newman n'est pas installé, j'ai donc écrit `postman-runner.mjs`, un lanceur Node sans dépendance qui émule `pm` pour les scripts de la collection. Résultat : 33 assertions sur 30 requêtes, 33 PASS (1 FAIL sur une copie volontairement faussée). L'agent principal n'a pas besoin de la rejouer.
- **Autres vérifications** :
  - Actuator : health UP, version 0.0.1-SNAPSHOT dans info, 3 métriques métier dans prometheus.
  - OpenAPI : `/v3/api-docs` expose 5 routes avec leurs codes de succès et d'erreur.
  - Règles cachées : pas de remise de 20 % au-delà de 150 €, et un VIP garde 15 min de réservation (annulé par le job à 16 min).
  - Identifiants : les 12 formats invalides donnent 400 « must be an integer » sur les 4 routes, `0` et `-1` donnent « must be greater than 0 », `%2B<id>` est accepté.
- **Anomalies du code** : aucune.
- **Préparation de données** : commandes créées par l'API. Seule écriture en base : reculer `created_at` et `reservation_expires_at` de mes propres commandes. Les stocks sont lus en base, et un verrou de ligne `FOR NO KEY UPDATE` est tenu quelques secondes pour les cas CTT-18/19 CA2.
- **Fuite de stock voulue** : le cas de la fenêtre de 24 h laisse une commande confirmée trop vieille pour être annulée, soit 1 unité du produit 1 par exécution. Le stock est passé de 142 à 139 pendant cette recette (2 exécutions du script, plus 1 d'une copie faussée). `docker compose down -v && docker compose up -d` remet les données de départ.
- **Risque de course** : les cas qui laissent une commande `PENDING` échue sans la traiter peuvent être pris de vitesse par le job d'expiration (toutes les 60 s). Le script détecte la situation et recrée la commande, jusqu'à 3 tentatives. Cela ne s'est pas produit pendant ces exécutions.
- **Notes en tête** : ajoutées aux rapports CTT-10, 11, 17, 18 et 19. CTT-8, 9, 15 et 16 ne citent aucun script temporaire et restent inchangés.
- **Fin de session** : application arrêtée (8081 libéré). Aucun commit, code applicatif intact.

Fichiers (tous dans `<projet>/docs/recette/`) :
- `scripts/recette-v1.py`
- `scripts/postman-runner.mjs`
- `recette-v1.md`
- `CTT-10-confirmation-commande.md`, `CTT-11-annulation-commande.md`, `CTT-17-expiration-reservations.md`, `CTT-18-verrou-confirmation.md`, `CTT-19-verrou-annulation.md` (note de tête seulement)
