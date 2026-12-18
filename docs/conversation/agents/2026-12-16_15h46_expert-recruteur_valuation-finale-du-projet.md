# expert-recruteur : Évaluation finale du projet (2026-12-16)


---

**Agent principal** · 2026-12-16 15:46 UTC

Évalue le projet de gestion de commandes Carbookr selon ta définition (grille de 10 critères, note sur 10, recommandations). Le projet est sur la branche courante, à jour de `develop` (seule différence : le retrait d'une mention d'outil dans le README). Docker et la base PostgreSQL locale sont disponibles ; JDK 21 : `JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home`. Le port 8080 peut être occupé par une application du candidat : si tu lances l'application, utilise `--server.port=8081` et arrête-la à la fin (`pkill -f "order-management-0.0.1-SNAPSHOT.jar --server.port=8081"`). La documentation est aussi publiée sur Confluence, mais le dépôt fait foi.

Rappels : ne modifie aucun fichier du projet, n'écris que `docs/evaluation-expert.md` ; ne lis pas le PDF du sujet ; appuie chaque affirmation sur un fichier et une ligne, ou un résultat obtenu ; n'invente rien. Sois exigeant et juste, comme un vrai recruteur senior : ne sois pas complaisant. Dans le rapport, parle du « candidat » sans nommer d'outil d'IA. Termine par ## Rapport au lead (10 lignes max).


**Agent** · 2026-12-16 15:46 UTC

Je commence par explorer le dépôt.


**Agent** · 2026-12-16 15:46 UTC

> *Outil `Bash`* : List tracked files, history and diff


**Agent** · 2026-12-16 15:46 UTC

> *Outil `Read`* : <projet>/docs/sujet-regles-visibles.md


**Agent** · 2026-12-16 15:46 UTC

> *Outil `Read`* : <projet>/docs/decisions.md


**Agent** · 2026-12-16 15:46 UTC

> *Outil `Read`* : <projet>/README.md


**Agent** · 2026-12-16 15:46 UTC

Je lis le code source principal.


**Agent** · 2026-12-16 15:46 UTC

> *Outil `Bash`* : Print all main source files with line numbers


**Agent** · 2026-12-16 15:47 UTC

> *Outil `Read`* : <transcripts>


**Agent** · 2026-12-16 15:47 UTC

> *Outil `Bash`* : Show build, CI, Docker and config files


**Agent** · 2026-12-16 15:47 UTC

> *Outil `Bash`* : Count lines of code, tests and docs


**Agent** · 2026-12-16 15:47 UTC

Je lance le build en arrière-plan pendant la lecture des tests.


**Agent** · 2026-12-16 15:47 UTC

> *Outil `Bash`* : Run full Gradle build with tests in background


**Agent** · 2026-12-16 15:47 UTC

> *Outil `Read`* : <projet>/docs/journal-agents.md


**Agent** · 2026-12-16 15:47 UTC

> *Outil `Bash`* : Show agent definitions and simplification audit


**Agent** · 2026-12-16 15:47 UTC

> *Outil `Bash`* : Show build result, test counts and coverage


**Agent** · 2026-12-16 15:47 UTC

Le build était à jour (pas de réexécution). Je force la réexécution des tests.


**Agent** · 2026-12-16 15:47 UTC

> *Outil `Bash`* : Rerun full build and tests forcibly in background


**Agent** · 2026-12-16 15:47 UTC

> *Outil `Bash`* : Read test support and selected tests


**Agent** · 2026-12-16 15:48 UTC

> *Outil `Bash`* : Search for hidden rules, direct time calls and sleeps


**Agent** · 2026-12-16 15:48 UTC

> *Outil `Bash`* : Look for hidden-rule guard tests and lock wait mechanics


**Agent** · 2026-12-16 15:48 UTC

> *Outil `Bash`* : Read VIP creation test and confirm concurrency test


**Agent** · 2026-12-16 15:48 UTC

Je lance l'application sur le port 8081 pour quelques sondages en boîte noire.


**Agent** · 2026-12-16 15:48 UTC

> *Outil `Bash`* : Check database container and built jars


**Agent** · 2026-12-16 15:48 UTC

> *Outil `Bash`* : List running containers and env files


**Agent** · 2026-12-16 15:48 UTC

Le build forcé tourne encore ; j'attends sa fin avant de lancer le jar.


**Agent** · 2026-12-16 15:48 UTC

> *Outil `Bash`* : Read scheduling test and a recette report


**Agent** · 2026-12-16 15:48 UTC

> *Outil `Bash`* : Show branches, tags and Postman collection structure


**Agent** · 2026-12-16 15:49 UTC

> *Outil `Bash`* : Check forced build result and coverage


**Agent** · 2026-12-16 15:49 UTC

Build vérifié : 433 tests, 0 échec. Je lance maintenant le jar sur 8081.


**Agent** · 2026-12-16 15:49 UTC

> *Outil `Bash`* : Start the app on port 8081 and wait for health


**Agent** · 2026-12-16 15:50 UTC

> *Outil `Bash`* : Probe API behaviour on edge cases


**Agent** · 2026-12-16 15:50 UTC

> *Outil `Bash`* : Inspect OpenAPI document and actuator endpoints


**Agent** · 2026-12-16 15:50 UTC

> *Outil `Bash`* : Probe list, confirm and cancel endpoints


**Agent** · 2026-12-16 15:51 UTC

J'arrête l'application avant de rédiger le rapport.


**Agent** · 2026-12-16 15:51 UTC

> *Outil `Bash`* : Stop the app and confirm working tree unchanged


**Agent** · 2026-12-16 15:52 UTC

> *Outil `Write`* : <projet>/docs/evaluation-expert.md


**Agent** · 2026-12-16 15:53 UTC

J'ai écrit le rapport : **note globale de 8,0 / 10**. C'est un projet solide, avec quelques faiblesses visibles sur la façade de l'API.

**Ce que j'ai vérifié moi-même**
- **Build** : j'ai relancé tous les tests avec `--rerun-tasks`. Résultat : 433 tests, aucun échec. Couverture : 96,6 % des lignes et 84,1 % des branches, avec un seuil bloquant à 90 % / 80 %.
- **Règles cachées** : elles ne sont pas implémentées. Dans le code, il n'existe aucun taux de 20 % (`Discounts.kt:9-13`) et la réservation est de 15 min pour tous les statuts (`Order.kt:137-138`). Sur l'application, une commande VIP de 189,90 € donne un total de 162,36 € et une réservation de 15 min. Le candidat les a bien gérées : signalées dans le README, PDF exclu du dépôt et interdit aux agents.

**Notes par critère**

| Critère | Note |
|---|---|
| Conformité | 9 |
| Architecture | 8 |
| Code | 8 |
| Domaine | 8 |
| API REST | 7 |
| Persistance | 8 |
| Concurrence | 9 |
| Tests | 8 |
| Industrialisation | 6 |
| Démarche | 8 |

**Défauts constatés sur l'application (port 8081)**
- **OpenAPI incomplet** : la création y est documentée en `200` au lieu de `201`, et aucune réponse d'erreur n'est décrite.
- **Validation incohérente entre routes** : `GET /orders/0x1` et `GET /orders/%201` renvoient 200 (commande 1), alors que `GET /customers/0x1/orders` renvoie 400.
- **README inexact** : il promet que toutes les erreurs de validation sont listées d'un coup (`README.md:74`). Or `{"shippingZone":"france","lines":[]}` ne remonte que l'erreur de zone.

**Autres points relevés**
- **Point fort majeur, la concurrence** : une seule règle de verrouillage, `SKIP LOCKED` pour le job, et des tests d'entrelacement déterministes.
- **Faiblesses** :
  - les exceptions métier portent un `HttpStatus`, qui se retrouve dans l'entité `Order` et le module `catalog` ;
  - ni image Docker ni métriques (`/actuator/metrics` renvoie 404) ;
  - documentation lourde, en partie périmée, et scripts de recette non versionnés.
- **Priorités recommandées** :
  1. Effort faible : compléter l'OpenAPI, harmoniser la validation des URL, corriger le README, ajouter un test qui garde les règles cachées.
  2. Effort moyen : sortir le statut HTTP des exceptions, ajouter Docker et des métriques.

**Non vérifié** : je n'ai pas relu chaque story ni chaque classe de test ligne à ligne, et je n'ai pas rejoué la collection Postman.

Pendant mes essais, j'ai créé une commande (id 1552) dans la base locale, puis je l'ai annulée par l'API, ce qui a rendu son stock. L'application est arrêtée. Je n'ai modifié aucun fichier du projet en dehors du rapport, qui se termine par la section « Rapport au lead ».

Fichier : `<projet>/docs/evaluation-expert.md`
