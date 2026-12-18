# testeur : Recette CTT-10 confirmation (2026-12-15)


---

**Agent principal** · 2026-12-15 21:36 UTC

Recette en boîte noire de CTT-10 : POST /orders/{id}/confirm. Sources : docs/stories/CTT-10-confirmation-commande.md (CA1-CA15, Q10-Q15), docs/decisions.md (A5, A6, C10, C13, C15, tableau des codes d'erreur). Ne lis pas le PDF.

Application : le port 8080 est occupé par une application de Dan, n'y touche pas. Lance le jar déjà construit sur 8081 en arrière-plan : `cd <projet> && /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home/bin/java -jar build/libs/order-management-0.0.1-SNAPSHOT.jar --server.port=8081` ; ne relance pas le build. Arrête-le à la fin avec `pkill -f "order-management-0.0.1-SNAPSHOT.jar --server.port=8081"`. Base PostgreSQL locale démarrée ; les stocks ont été modifiés par des essais précédents : lis le stock via les réponses ou la base (`docker exec carbookr-test-technique-postgres-1 psql -U <user de .env> ...` en lecture seule) avant de créer tes commandes.

L'horloge du jar est réelle : pour l'expiration (CA3-CA5, CA14), tu ne peux pas attendre 15 min. Tu peux, en accord avec la boîte noire « préparation de données », faire vieillir une commande que tu viens de créer par un UPDATE SQL de `created_at` et `reservation_expires_at` (recule de 20 min) — indique-le clairement dans le rapport. Ne touche à aucune autre donnée. Vérifie alors : 409 RESERVATION_EXPIRED, GET montre CANCELLED/RESERVATION_EXPIRED avec l'échéance conservée, stock rendu exactement, relance → même 409 sans double restitution. Vérifie aussi nominal (200, échéance null, stock inchangé), reconfirmation (409 INVALID_ORDER_STATUS + orderId + currentStatus), 400/404/405, corps ignoré, contrat étendu (cancellationReason et reservationExpiresAt toujours présents) sur POST/GET/liste, et deux confirmations simultanées (une 200, l'autre 409 ; stock cohérent). Les cas à frontière à la microseconde (CA2) ne sont pas vérifiables sur le jar : signale-le, ils relèvent des tests automatisés.

Produis docs/recette/CTT-10-confirmation-commande.md (même format que docs/recette/CTT-16-*). Termine par ## Rapport au lead (10 lignes max).


**Agent** · 2026-12-15 21:36 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-10-confirmation-commande.md


**Agent** · 2026-12-15 21:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:36 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:37 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:37 UTC

Zsh variable splitting issue; use a function.


**Agent** · 2026-12-15 21:37 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:38 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:39 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 21:41 UTC

> *Outil `Write`* : <projet>/docs/recette/CTT-10-confirmation-commande.md


**Agent** · 2026-12-15 21:41 UTC

## Rapport au lead

- Recette de CTT-10 faite en HTTP sur le jar (port 8081, arrêté à la fin) : 50 contrôles, 50 OK, 0 KO. Le port 8080 n'a pas été touché.
- OK sans réserve : CA1, CA4, CA5, CA7, CA9, CA10, CA11, CA13, CA14, CA15, plus Q11 et Q14. CA12 est OK sauf les bornes SQL.
- Concurrence : CA13, CA14 et CA15 ont été rejoués 8 fois chacun. Aucune 500, aucun interblocage, et le stock rendu une seule fois. La perdante reçoit toujours `CONCURRENT_MODIFICATION`, ce que Q15 tolère.
- Vieillissement par SQL : seule écriture hors API. J'ai reculé `created_at` et `reservation_expires_at` de 14 à 30 minutes sur des commandes créées par la recette. Pour CA7(b), j'ai aussi reculé `created_at` d'une commande déjà `CONFIRMED`. Tout est détaillé dans le rapport.
- Non vérifiable sur le jar (horloge réelle) : les bornes à la microseconde de CA2, CA3 et Q10. CA2 et CA3 ne sont donc validés que partiellement (14 min, 16 min et 20 min). Il reste à les couvrir par `MutableClock`. Je n'ai écrit aucun test dans `src/test`.
- Non exécutés : CA6 et CA8, car ils demandent de poser un statut en base, ce que la consigne excluait. Les bornes SQL de CA12 ne sont pas mesurées non plus. CA8 sera rejoué avec CTT-11.
- Anomalies fonctionnelles : aucune. Seule remarque, le `detail` du 404 de route inconnue est « No static resource … », sans impact sur CA10.
- Effets sur la base : 44 commandes créées (ids 52 à 95). Le stock du produit 1 est passé de 448 à 423 et celui du produit 3 de 62 à 60, à cause des commandes confirmées. Les produits 2 et 5 sont inchangés.
- `./gradlew test` : non lancé, car la consigne interdisait de relancer le build.

Fichiers (chemins absolus) :
- `<projet>/docs/recette/CTT-10-confirmation-commande.md`
- `<dossier temporaire>` : script rejouable.
