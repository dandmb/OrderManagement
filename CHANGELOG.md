# Notes de version

## v1.0.0 (2026-12-18)

Première livraison du service de gestion de commandes.

### Fonctionnalités
- Création d'une commande : prix calculés (remise selon le statut du client, frais de port selon la zone), stock
  réservé, réservation valable 15 minutes.
- Confirmation dans le délai de réservation ; annulation par le client dans les 24 heures, avec remise en stock.
- Consultation d'une commande et liste paginée des commandes d'un client.
- Expiration automatique des réservations non confirmées (tâche planifiée), stock rendu.
- Accès concurrents sûrs : verrou pessimiste sur la commande puis sur les produits ; un seul gagnant par commande.
- Erreurs au format `ProblemDetail` avec un `code` stable ; identifiants d'URL lus strictement.

### Qualité et exploitation
- 460 tests (unitaires, intégration avec Testcontainers, concurrence), couverture 97 % des lignes, 84 % des branches,
  seuils bloquants dans le build ; ktlint ; architecture vérifiée par Spring Modulith.
- Recette de non-régression en boîte noire : 183 cas, sans anomalie ; collection Postman (33 assertions).
- Image Docker (JRE 21, utilisateur non root, contrôle de santé), lancement complet par `docker compose`.
- Actuator : `health`, `info`, métriques Prometheus métier ; documentation OpenAPI (Swagger UI).
- CI GitHub Actions et Dependabot.

### Limites connues
- API non sécurisée (routes et métriques sans authentification).
- Voir la section « Limites connues et évolutions » du README.

### Hors périmètre, volontairement
- Les deux règles présentes seulement dans la couche texte du PDF du sujet (remise de 20 % au-delà de 150 €,
  réservation de 30 minutes pour les VIP) ne sont pas implémentées ; un test le vérifie.

### Prochaines versions
- v2.0.0 : sécurisation de l'API par JWT.
- Publication automatique de l'image Docker à la fusion vers `main`.
