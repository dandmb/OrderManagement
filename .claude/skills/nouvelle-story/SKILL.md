---
name: nouvelle-story
description: Mène une nouvelle fonctionnalité du projet Carbookr de bout en bout, du ticket Jira CTT-n au message de commit (cadrage, story, TDD, revue, recette, Postman). À utiliser quand Dan demande de lancer, démarrer ou reprendre une story, une fonctionnalité ou un ticket CTT-n.
---

# Nouvelle story

Workflow de chaque fonctionnalité. L'agent principal orchestre ; les sous-agents font leur travail ; **Dan valide
aux étapes marquées**. Seul Dan commite et pousse (imposé par `.claude/settings.json` et `.claude/hooks/guard.py`).

## Étapes

1. **Ticket** : créer ou retrouver `CTT-n` dans Jira (projet `CTT`, MCP Atlassian) et le passer « In Progress ».
2. **Branche** : `feature/CTT-n-<sujet>` créée depuis `develop` à jour (`git pull --ff-only`).
3. **Cadrage** : relire `docs/decisions.md` et `docs/sujet-regles-visibles.md` (jamais le PDF du sujet), lister les
   points ambigus avec une recommandation argumentée pour chacun → **validation de Dan**, reportée dans `decisions.md`.
4. **Story** : agent `po` → `docs/stories/CTT-n-<sujet>.md`, critères d'acceptation chiffrés, questions ouvertes
   avec recommandation → **validation de Dan**.
5. **Développement** : agent `dev`, en TDD (trace du test rouge puis vert), seuil de couverture respecté.
   L'agent principal relance lui-même `./gradlew clean build` avec le JDK 21 et compte les tests.
6. **Revue** : agent `reviewer`, grille en 12 points → synthèse avec une recommandation par remarque
   → **arbitrage de Dan**.
7. **Corrections** : agent `dev` sur les points retenus ; l'agent principal revérifie le build.
8. **Recette** : agent `testeur`, en boîte noire sur l'application lancée, rapport dans `docs/recette/` et script
   versionné dans `docs/recette/scripts/`. Si la story touche l'API : collection
   `docs/postman/order-management.postman_collection.json` enrichie (cas nominal et erreurs) puis rejouée.
9. **Clôture** : journal tenu à jour → **validation de Dan** → message de commit proposé.

## Règles

- Chaque agent termine par `## Rapport au lead` (10 lignes au plus) ; l'agent principal le résume à Dan.
- `docs/journal-agents.md` : une ligne par intervention d'agent (partie 1), chaque proposition ou discussion avec Dan
  et la décision retenue (partie 2), chaque remise en cause d'un choix de l'IA par Dan (partie 3).
- Message de commit : Conventional Commits en français, `type(CTT-n): sujet`, **sans attribution IA**.
- Dan commite, pousse et ouvre la PR vers `develop` ; après la fusion, passer le ticket Jira à « Done ».
