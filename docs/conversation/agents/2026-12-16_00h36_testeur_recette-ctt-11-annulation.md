# testeur : Recette CTT-11 annulation (2026-12-16)


---

**Agent principal** · 2026-12-16 00:36 UTC

Recette en boîte noire de CTT-11 : POST /orders/{id}/cancel. Sources : docs/stories/CTT-11-annulation-commande.md (CA1-CA9, validée), docs/decisions.md (A5, A10, C13, C15b, C16, C16b, tableau des codes). Ne lis pas le PDF.

Application : port 8080 occupé par une application de Dan, n'y touche pas. Lance le jar déjà construit sur 8081 en arrière-plan : `cd <projet> && /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home/bin/java -jar build/libs/order-management-0.0.1-SNAPSHOT.jar --server.port=8081` ; ne relance pas le build ; arrête-le à la fin avec `pkill -f "order-management-0.0.1-SNAPSHOT.jar --server.port=8081"`.

Préparation de données autorisée, et seulement celle-ci (à tracer dans le rapport) : sur les seules commandes que tu crées, tu peux reculer par UPDATE SQL `created_at` (et `reservation_expires_at` si elle est renseignée) pour simuler l'écoulement du temps (ex. 23 h 59, 25 h, 20 min). Tu ne modifies ni statut ni stock en base : le cas « déjà annulée pour expiration » (job CTT-17) n'est pas produisible sur le jar, signale-le comme couvert par les tests automatisés. Lis le stock via la base en lecture seule (`docker exec carbookr-test-technique-postgres-1 psql …`, identifiants dans .env).

Vérifie : annulation d'une PENDING à plusieurs produits (200, CANCELLED/CUSTOMER_REQUEST, échéance null, montants inchangés, stock rendu exactement) ; d'une CONFIRMED (stock rendu) ; PENDING à réservation échue (annulable) ; fenêtre dépassée (409 CANCELLATION_WINDOW_EXPIRED, `detail` exact, rien écrit) ; réannulation (409 INVALID_ORDER_STATUS, `detail` exact, orderId, currentStatus, même après 24 h) ; annuler puis confirmer (409 INVALID_ORDER_STATUS, message de confirmation) ; 400/404/405 ; corps ignoré ; GET et liste cohérents ; deux annulations simultanées (une 200, une 409, stock rendu une fois) et annulation + confirmation simultanées (seuls les deux états finaux autorisés), rejouées plusieurs fois, sans 500 ni interblocage. Les frontières à la microseconde ne sont pas vérifiables sur le jar : signale-le.

Produis docs/recette/CTT-11-annulation-commande.md (format de docs/recette/CTT-10-*). ## Rapport au lead (8 lignes max).


**Agent** · 2026-12-16 00:36 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-11-annulation-commande.md


**Agent** · 2026-12-16 00:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:37 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:38 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:42 UTC

> *Outil `Write`* : <projet>/docs/recette/CTT-11-annulation-commande.md


**Agent** · 2026-12-16 00:42 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 00:42 UTC

## Rapport au lead

- **CA1 à CA9** : 56 contrôles HTTP OK, 0 KO. Le seul échec de la première passe (liste du client, CA1) venait de mon script : `size=200` dépasse le maximum de 100 fixé par CTT-16. Rejoué avec `size=100` : OK.
- **CA5 (b)** (annulée pour expiration par le job CTT-17) : non produisible sur le jar. Il reste couvert par les tests automatisés.
- **Anomalies** : aucune. Les `detail`, `orderId`, `currentStatus` et `application/problem+json` sont conformes partout. Les journaux ne contiennent aucune ligne `ERROR`.
- **Concurrence** :
  - 20 essais de deux annulations simultanées : à chaque fois une 200 et une 409 `CONCURRENT_MODIFICATION`.
  - 20 essais annulation et confirmation simultanées : 12 `CANCELLED` et 8 `CONFIRMED`. Le stock est resté cohérent, sans 500 ni interblocage.
- **Frontières à la microseconde** : non vérifiables sur le jar. J'ai testé 23 h 59 et 24 h plus quelques secondes.
- **Préparation de données** : seuls `created_at` et `reservation_expires_at` ont été reculés, sur les commandes 151 à 156 et 161. Aucun statut ni stock n'a été modifié.
- **`./gradlew test`** : non lancé, je n'ai écrit aucun test dans `src/test` pour cette recette. Le jar est arrêté et le port 8081 libéré.
- **Données restantes** : ma recette laisse en base 53 commandes (ids 149 à 201). Il y en a 42 `CANCELLED`, 9 `CONFIRMED` et 2 `PENDING`. Le stock du produit 1 est passé de 332 à 311.

Fichiers (dans `<projet>/`) :
- `docs/recette/CTT-11-annulation-commande.md`
- `<dossier temporaire>`
- `<dossier temporaire>`
