# reviewer : Revue du socle CTT-7 (2026-12-15)


---

**Agent principal** · 2026-12-15 00:15 UTC

Revue de CTT-7 (socle technique), branche feature/CTT-7-socle-technique, répertoire <projet>.
Les fichiers sont tous non suivis (pas encore commités) : utilise `git status --short -uall` pour la liste et lis-les directement (git diff ne les montrera pas). Ignore build/ et .gradle/.

Périmètre validé par le lead (pas de story PO) : projet Gradle KTS Boot 4.2.0 / Kotlin / toolchain 21 ; docker-compose PostgreSQL 17 + pgAdmin avec .env ; application.yaml / -dev / -prod (spring.profiles.default: dev, open-in-view false, actuator health+info, Swagger coupé en prod) ; Flyway V1 (customer, product) et V2 (données de départ) ; bean Clock ; tests : Modulith verify, MutableClock, Testcontainers partagé, intégration (contexte, Flyway, seed, health, api-docs) ; CI GitHub Actions.
Hors périmètre (ne pas le reprocher) : gestionnaire ProblemDetail, entités, endpoints métier, Dockerfile, sécurité.

Applique ta grille, en te concentrant sur ce qui s'applique à un socle : configuration (secrets, profils, valeurs par défaut), migrations SQL (types, contraintes, index utiles, cohérence avec docs/decisions.md : montants NUMERIC 2 décimales, poids, stock >= 0), qualité des tests (déterministes, utiles, pas redondants), CI (déclencheurs, cache, Testcontainers), dépendances superflues ou manquantes (YAGNI), lisibilité. Le build a déjà été vérifié vert par le lead : ne le relance que si nécessaire.

Le dev demande aussi un avis sur 4 points ; donne une recommandation courte pour chacun :
1. ids BIGINT identity avec ids fixes dans le seed et séquences recalées (vs UUID) ;
2. tests sous le profil par défaut dev (base remplacée par Testcontainers) ; le comportement « Swagger off en prod » n'est pas testé ;
3. valeurs par défaut des identifiants locaux dans application-dev.yaml, alignées sur .env.example ;
4. compose avec ${VAR:?}, healthcheck Postgres, image pgAdmin figée en 9, produit 5 à stock 2, seul spring-modulith-starter-core conservé.


**Agent** · 2026-12-15 00:15 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 00:15 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 00:17 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 00:17 UTC

## Revue CTT-7 (socle technique)

Je n'ai pas relancé le build. J'ai lu tous les fichiers non suivis ainsi que `docs/decisions.md`. Le socle est globalement conforme et sain. Le schéma respecte les décisions : NUMERIC(10,2), poids en NUMERIC(10,3), CHECK sur stock >= 0, prix > 0 et poids > 0, et statuts contraints. Les profils sont conformes, `open-in-view=false`, `ddl-auto=validate` et le `Clock` UTC sont en place, et `${DB_URL}` sans valeur par défaut fait échouer le démarrage en prod. `gradlew` est exécutable, ce qui est utile pour la CI.

### Remarques

1. [Important] `docker-compose.yml:8-9, 24` — Postgres (5432) et pgAdmin (5050) sont publiés sur toutes les interfaces avec des identifiants triviaux (`order_management/order_management`, `admin/admin`). Scénario : le poste du dev est sur un Wi-Fi partagé, et n'importe qui peut se connecter à la base. Suggestion : `"127.0.0.1:${POSTGRES_PORT:-5432}:5432"` et `"127.0.0.1:${PGADMIN_PORT:-5050}:80"`.

2. [Important] `ApplicationIntegrationTest.kt:38` — `containsExactly("1", "2")` casse à la prochaine migration (V3 `orders`), sans qu'aucun comportement soit en cause. Scénario : chaque story qui ajoute une migration doit corriger ce test. Suggestion : vérifier que toutes les migrations sont en succès (`flyway.info().pending()` vide et aucune en échec), ou que la version courante est supérieure ou égale à 2.

3. [Important] `build.gradle.kts:4` — `kotlin("plugin.jpa")` n'ajoute que le constructeur sans argument. Il n'y a pas de bloc `allOpen` pour `@Entity`, `@MappedSuperclass` et `@Embeddable`. Scénario : à la story des entités, les `@ManyToOne(fetch = LAZY)` ne peuvent pas être proxifiés sur des classes finales. Le LAZY est alors ignoré ou Hibernate émet un avertissement, ce qui ouvre la porte à des N+1 silencieux. Suggestion : ajouter `allOpen { annotation("jakarta.persistence.Entity"); annotation("jakarta.persistence.MappedSuperclass"); annotation("jakarta.persistence.Embeddable") }` maintenant, c'est une configuration de socle.

4. [Mineur] `ci.yml:3-5` — `push` sans filtre de branche plus `pull_request` lance deux fois la CI sur chaque PR. Il n'y a pas non plus de `permissions: contents: read`, de `concurrency` (annulation des runs obsolètes) ni de validation du wrapper alors que le jar est commité. Suggestion : `push: branches: [main]`, `pull_request:`, `permissions: contents: read`, et `validate-wrappers: true` si l'option existe dans cette version de `setup-gradle`. Pense aussi à publier le rapport de tests en cas d'échec avec `upload-artifact` sur `build/reports/tests`, car les erreurs Testcontainers se diagnostiquent mal dans les logs seuls.

5. [Mineur] `TestcontainersConfiguration.kt:16-17` — le conteneur est un `@Bean`, donc un conteneur démarre par contexte Spring. Scénario : dès qu'un test utilise `@MockitoBean` ou `@TestPropertySource`, le contexte n'est plus partagé et un second Postgres démarre. Le KDoc dit « partagé », ce qui n'est vrai que pour un contexte unique. Suggestion : un conteneur `companion object` démarré une seule fois (singleton), exposé par `@ServiceConnection`, ou `withReuse(true)`. L'image `postgres:17` est aussi dupliquée avec le compose, ce qui est acceptable.

6. [Mineur] `ApplicationIntegrationTest.kt:51-58` — le test de seed mélange deux comportements et ses assertions sont faibles (`count == 5` couplé au seed, `lowStock >= 1` presque tautologique). Les tests `clock bean uses UTC` et `MutableClockTest` sont corrects mais sans enjeu réel. Suggestion : un test par comportement et une assertion précise, par exemple « le produit 5 a un stock de 2 ». Quand les stories de commande décrémenteront le stock, il faudra que ces tests ne partagent pas de données mutables avec le seed.

7. [Mineur] `build.gradle.kts:22-23` — la version Modulith passe par `extra` et la version springdoc par un `val`, deux mécanismes pour la même chose. `testcontainers-junit-jupiter` n'est pas utilisé : il n'y a ni `@Testcontainers` ni `@Container`, et `spring-boot-testcontainers` apporte le cœur. Suggestion : unifier en `val` et retirer la dépendance inutilisée (YAGNI).

8. [Mineur] `application.yaml:10-12` et `application-prod.yaml:13-15` — `flyway.enabled: true` et `locations: classpath:db/migration` sont les valeurs par défaut. `logging.level.root: INFO` en prod est aussi la valeur par défaut. Ce sont des lignes mortes qui laissent croire à un réglage. Suggestion : les supprimer.

9. [Mineur] `application.yaml:5` — avec `profiles.default: dev`, un déploiement qui oublie `SPRING_PROFILES_ACTIVE=prod` démarre avec Swagger ouvert et les identifiants locaux par défaut. La base de dev sera probablement injoignable, donc le risque réel est faible, mais Swagger et les logs DEBUG seraient actifs. Suggestion : le test de la remarque 2.2 protège ce cas, et le futur Dockerfile ou la CD devra fixer le profil `prod` explicitement.

10. [Mineur] `CLAUDE.md:21` (documentation) — `docker compose up -d` échoue sans `.env` à cause de `${VAR:?}`. Suggestion : ajouter `cp .env.example .env` à la commande, dans CLAUDE.md et le README.

### Avis sur les 4 points

1. **Ids BIGINT identity avec ids fixes et `setval` : je recommande de garder.** Les ids prévisibles servent aux tests et à la recette, car le client envoie `customerId` et `productId` (A8). Un UUID n'apporterait rien ici, et ces tables sont de référence. Le `setval(..., max(id))` est correct : le prochain id sera max+1. Le seul coût est qu'un ajout futur de seed doit penser au `setval`. Le commentaire du fichier le dit déjà.

2. **Tests sous le profil `dev` : acceptable, mais ajoute un test pour la prod.** `@ServiceConnection` prend bien le pas sur l'URL de dev. Ajoute un petit test `@SpringBootTest(properties = [DB_URL=…, DB_USER=…, DB_PASSWORD=…]) @ActiveProfiles("prod")` qui vérifie que `/v3/api-docs` et `/swagger-ui.html` répondent 404. Les propriétés `DB_*` sont nécessaires, sinon les placeholders de `application-prod.yaml` échouent au binding. Ce test protège la seule règle de sécurité du socle. Il crée un second contexte, donc un second conteneur : la remarque 5 devient alors utile.

3. **Valeurs par défaut dans `application-dev.yaml` : acceptable, à garder.** Ce sont des identifiants jetables d'une base locale, et `prod` n'a aucun défaut. Réserve : lire `POSTGRES_*` depuis l'environnement du processus pourrait entrer en collision avec d'autres outils du poste. Ce n'est pas bloquant. Le triple maintien (`.env.example`, compose, `dev.yaml`) est signalé par un commentaire, ce qui suffit.

4. **Compose : bon choix globalement.**
   - `${VAR:?}` est cohérent avec le « pas de secret en dur », à condition de documenter la copie du `.env` (remarque 10). Comme les valeurs par défaut sont de toute façon dans `dev.yaml`, la variante `${VAR:-défaut}` serait sans friction. Le choix reste défendable.
   - Le healthcheck Postgres avec `depends_on: service_healthy` est correct.
   - Figer pgAdmin en `9` est correct.
   - Le produit 5 à stock 2 est utile pour les cas de stock insuffisant. Attention : les tests qui décrémentent le stock devront créer leurs propres produits.
   - Garder seul `spring-modulith-starter-core` est correct (YAGNI). Le test `verify()` passe trivialement tant qu'il n'y a qu'un module `shared`. Il ne prendra de la valeur qu'avec `catalog`, `customer` et `order`.

## Rapport au lead
- Remarques : 0 bloquant, 3 importantes, 7 mineures.
- Top 3 :
  1. Les ports de Postgres et pgAdmin sont publiés sur toutes les interfaces avec des identifiants triviaux. À limiter à `127.0.0.1` (`docker-compose.yml`).
  2. `containsExactly("1","2")` casse à chaque nouvelle migration. À remplacer par une vérification « aucune migration en échec ou en attente » (`ApplicationIntegrationTest.kt:38`).
  3. Il manque un bloc `allOpen` pour les entités JPA. Sans lui, le LAZY est inopérant à la story suivante (`build.gradle.kts`).
- Recommandation complémentaire : ajouter un test sous le profil `prod` qui vérifie que Swagger renvoie 404. Prévoir un conteneur Testcontainers singleton.
- Conformité : schéma, profils et CI sont alignés sur `decisions.md`, sans règle cachée du PDF.
