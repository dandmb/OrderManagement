# Sujet — règles visibles uniquement

Reformulation du sujet du test technique, limitée aux règles visibles à l'écran.
Les précisions et arbitrages sont dans `decisions.md`.

## Objectif
API REST de gestion de commandes. Spring Boot 4.2.0, JUnit, base au choix, JVM 21 (Kotlin).

## Fonctionnalités
- Créer une commande.
- Consulter une commande par son identifiant.
- Lister les commandes d'un client.
- Annuler une commande.
- Confirmer une commande (PENDING → CONFIRMED).

## Modèle
- Commande : id, client (id + statut STANDARD / PREMIUM / VIP), lignes (produit, quantité, prix unitaire, poids unitaire), statut (PENDING, CONFIRMED, CANCELLED), montant total (produits + frais de port − remises), date de création.

## Règles
- **Remises** : 5 % PREMIUM, 10 % VIP ; 5 % supplémentaires si le montant après remise client dépasse 100 € ; les remises se cumulent ; le montant n'est jamais négatif.
- **Frais de port** (poids total et zone) : FRANCE 0 € jusqu'à 1 kg puis 2 €/kg supplémentaire ; EUROPE 5 € + 3 €/kg ; MONDE 15 € + 5 €/kg ; livraison gratuite en France si le montant des produits (avant frais) dépasse 150 €.
- **Stock** : réservé 15 minutes à la création ; libéré automatiquement si la commande n'est pas confirmée dans ce délai ; l'annulation libère immédiatement le stock ; création impossible si le stock est insuffisant.
- **Annulation** : seulement si la commande est PENDING ou CONFIRMED et créée il y a moins de 24 h.

## Attendus
- Gestion d'erreurs propre (codes HTTP cohérents, messages clairs).
- Tests sur les remises, les frais de port, le stock et l'annulation.
- Code clair, testé et compris plutôt qu'une solution trop ambitieuse.
