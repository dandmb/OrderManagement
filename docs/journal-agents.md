# Journal des interventions IA

Une entrée par intervention d'agent : ce qu'il a reçu, ce qu'il a produit, et la décision du lead.
Sert de base à la section « ce que j'ai corrigé par rapport à l'IA » du README.

| Date | Étape | Agent | Entrée | Sortie | Décision de Dan / corrections |
|---|---|---|---|---|---|
| 2026-12-14 | CTT-6 Organisation | principal | Sujet + cadrage de Dan | Liste des ambiguïtés, architecture, agents | Dan tranche A3 (brut, strict), A4 (kilo entamé), A6 (CANCELLED) ; impose PostgreSQL + pgAdmin + Flyway, TDD côté dev, un seul reviewer avec grille validée, testeur fonctionnel, CI dès le départ, branche par étape, Jira + Confluence, JWT en v2. |
| 2026-12-15 | CTT-6 Organisation | principal | Demandes de Dan : profils, architecture | Proposition de 4 profils (local/dev/stage/prod) ; proposition d'architecture par domaine + option Spring Modulith | Dan réduit à 2 profils (`dev`, `prod`, défaut via `spring.profiles.default`) ; impose un monolithe orienté domaine ; valide Spring Modulith. Clé Jira réelle `CTT` (et non `CBK`) : 14 tickets créés. |
| 2026-12-15 | CTT-6 Organisation | principal | Question de Dan : façades ou injection directe des repositories ? | Analyse de construction-manager (découpage par domaine, entités partagées entre modules) ; recherche web (consensus : domaine d'abord, couches dedans ; convention Spring Modulith) ; options A (API à la racine du module) / B (`@NamedInterface`) | Dan refuse les « façades » jugées superflues et impose sa structure en sous-paquets (`controller/ dto/ entity/ repository/ service/`) ; retient l'option A ; hexagonal écarté. |
