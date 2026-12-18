# testeur : Recette CTT-16 liste paginée (2026-12-15)


---

**Agent principal** · 2026-12-15 20:17 UTC

Recette en boîte noire de CTT-16 : GET /customers/{id}/orders (liste paginée des commandes d'un client). Sources : docs/stories/CTT-16-liste-commandes-client.md (11 critères + réponses Q7-Q9), docs/decisions.md (A12, C10, C11, C14, tableau des codes d'erreur). Ne lis pas le PDF du sujet.

Application : le port 8080 est occupé par une application de Dan, n'y touche pas. Lance le jar frais sur 8081 : `cd <projet> && /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home/bin/java -jar build/libs/order-management-0.0.1-SNAPSHOT.jar --server.port=8081` (en arrière-plan ; le jar est déjà construit, ne relance pas le build), puis arrête-le à la fin avec `pkill -f "order-management-0.0.1-SNAPSHOT.jar --server.port=8081"`. Base PostgreSQL locale déjà démarrée ; le jeu de départ (clients 1 STANDARD, 2 PREMIUM, 3 VIP ; produits 1-5) a déjà des commandes et des stocks modifiés par des essais précédents : crée tes propres commandes via POST /orders pour les cas qui exigent un volume connu (ex. 21 commandes sur deux pages), en tenant compte des stocks restants (lis-les via les réponses ou choisis des produits à stock suffisant).

Vérifie chaque critère par appel HTTP, plus : `?id=` d'un autre client ignoré ; client inexistant + `?id=` existant → 404 ; en-têtes `Page`/`Size` ignorés ; `?sort=foo` ignoré ; cumul des erreurs id + page + size ; paramètres vides → défauts ; hors int → 400 ; page au-delà de la fin → 200 vide ; contrat de chaque commande identique à GET /orders/{id}.

Produis docs/recette/CTT-16-liste-commandes-client.md (même format que docs/recette/CTT-15-*) : tableau critère → requête → attendu → obtenu → OK/KO, et anomalies éventuelles. Termine par ## Rapport au lead (10 lignes max).


**Agent** · 2026-12-15 20:17 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-16-liste-commandes-client.md


**Agent** · 2026-12-15 20:17 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 20:17 UTC

> *Outil `Read`* : <projet>/docs/recette/CTT-15-consultation-commande.md


**Agent** · 2026-12-15 20:17 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 20:18 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 20:18 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 20:18 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 20:18 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 20:20 UTC

> *Outil `Write`* : <dossier temporaire>


**Agent** · 2026-12-15 20:20 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 20:20 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 20:20 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 20:21 UTC

> *Outil `Write`* : <projet>/docs/recette/CTT-16-liste-commandes-client.md


**Agent** · 2026-12-15 20:21 UTC

## Rapport au lead

- Rapport écrit : `<projet>/docs/recette/CTT-16-liste-commandes-client.md`. Script rejouable : `<dossier temporaire>`.
- Résultat : 61 contrôles HTTP sur le jar (port 8081), 61 OK, 0 KO. Les 11 critères et tous les cas complémentaires demandés sont conformes.
- CA11 : 4 requêtes SQL pour 1 commande d'une ligne, et 4 pour 10 commandes de 3 lignes. La page est limitée par `fetch first ? rows only`. Aucun avertissement de pagination en mémoire. Pour compter, j'ai relancé le jar avec `--logging.level.org.hibernate.SQL=DEBUG`.
- Couverture partielle (CA1, CA2, CA4) : le jar utilise l'horloge réelle, donc je n'ai pas pu vérifier les dates précises de CA1. Je n'ai pas non plus pu vérifier le départage à `createdAt` identique ni l'écart de 1 µs de CA2, ni la troncature `.123456789` de CA4. Seuls l'ordre décroissant, l'isolation entre clients, l'absence de doublon entre pages et les 6 décimales ont été vérifiés.
- Je n'ai écrit aucun test dans `src/test/.../acceptance/` : ta consigne demandait des appels HTTP sur le jar. Les trois cas à horloge contrôlée demandent un test `@SpringBootTest` avec `MutableClock`. Veux-tu que je l'écrive ?
- `./gradlew test` : non lancé, car tu as dit de ne pas relancer le build.
- Observation hors critères : `?size=1&size=2` (paramètre répété) renvoie 400 `VALIDATION_ERROR` sur `size`. Q8 ne tranchait pas ce cas, il est à noter dans C14.
- Effets de bord : une cinquantaine de commandes créées sur les clients 1 à 3 (produits 1 à 3), stocks décrémentés. Le jar 8081 est arrêté. Le port 8080 n'a pas été touché.
