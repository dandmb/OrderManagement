# testeur : Recette CTT-18 verrou confirmation (2026-12-16)


---

**Agent principal** · 2026-12-16 02:40 UTC

Recette en boîte noire de CTT-18 (verrouillage pessimiste de la confirmation). Sources : docs/stories/CTT-18-verrou-confirmation.md (CA1-CA6), docs/decisions.md (C18, C19). Ne lis pas le PDF.

Application : port 8080 occupé par une application de Dan, n'y touche pas. Le jar doit refléter le code actuel : `cd <projet> && JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home ./gradlew bootJar -q` (pas de tests), puis lance-le en arrière-plan sur 8081 avec un délai de job court : `/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home/bin/java -jar build/libs/order-management-0.0.1-SNAPSHOT.jar --server.port=8081 --orders.expiration.fixed-delay=PT5S > <dossier temporaire> 2>&1` ; arrête-le à la fin avec `pkill -f "order-management-0.0.1-SNAPSHOT.jar --server.port=8081"`.

Préparation autorisée, et seulement celle-ci (à tracer) : créer tes commandes par l'API et reculer `created_at`/`reservation_expires_at` de tes seules commandes. Lecture en base : `docker exec carbookr-test-technique-postgres-1 sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "…"'`.

Vérifie par HTTP, en rafales répétées (au moins 30 essais) : deux confirmations simultanées de la même commande → toujours une 200 et une 409 `INVALID_ORDER_STATUS` (`detail` exact, `currentStatus` CONFIRMED), **jamais** `CONCURRENT_MODIFICATION` ni 500 ; stock inchangé. Confirmations lancées en rafale sur des commandes qui expirent pendant que le job tourne (délai 5 s) : un seul gagnant, refus `RESERVATION_EXPIRED` exact quand le job gagne, jamais de 500, stock rendu une seule fois. Comportement non concurrent de la confirmation inchangé (200 nominal, 409 sur commande expirée et sur commande confirmée, 404, 400). Collection Postman rejouée si possible. Signale ce qui relève des tests automatisés (ordre forcé, comptage SQL).

Produis docs/recette/CTT-18-verrou-confirmation.md (format de docs/recette/CTT-17-*). ## Rapport au lead (6 lignes max).


**Agent** · 2026-12-16 02:40 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-18-verrou-confirmation.md


**Agent** · 2026-12-16 02:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:40 UTC

> *Outil `Read`* : <projet>/docs/recette/CTT-17-expiration-reservations.md


**Agent** · 2026-12-16 02:40 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:41 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:42 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:43 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:44 UTC

> *Outil `Write`* : <projet>/docs/recette/CTT-18-verrou-confirmation.md


**Agent** · 2026-12-16 02:44 UTC

Recette de CTT-18 terminée : aucun KO en boîte noire, sur le jar reconstruit et lancé sur 8081 avec un job toutes les 5 s. Le port 8080 n'a pas été touché.

## Rapport au lead
- CA1, CA5, Postman (24/24) et course job/confirmation : 0 KO. CA2, CA3 et CA4 en ordre forcé, et CA6 (comptage SQL), ne sont pas exécutables sur le jar. Ils relèvent des tests automatisés : transactions entrelacées, `SKIP LOCKED` sans log, frontière à la microseconde, `version` = v+1 et les 3 requêtes SQL avec `for no key update`.
- 50 rafales (40 à 2 threads, 10 à 4) : toujours un 200 et des 409 `INVALID_ORDER_STATUS` au `detail` exact, avec `currentStatus` CONFIRMED. Jamais de `CONCURRENT_MODIFICATION` ni de 500, `version` 1, stock inchangé par les confirmations.
- Course avec le job à 5 s : 360 confirmations sur 120 commandes, 103 x 200, 51 x `RESERVATION_EXPIRED` exact, 0 x 500. Un seul gagnant par commande, stock 148 attendu et obtenu (rendu une seule fois), 0 ligne `ERROR` dans le journal.
- Comportement non concurrent inchangé : 200 nominal, 409 sur commande confirmée, 409 sur commande expirée (rien écrit), 404 et 400.
- Aucune anomalie. Préparation tracée : commandes 695 à 868 créées par l'API, `created_at` et échéance reculés sur ces seules commandes. Aucune commande `PENDING` laissée.
- Jar arrêté, port 8081 libéré. Je n'ai pas lancé `./gradlew test` et je n'ai écrit aucun test dans `src/test`, car la recette s'est faite sur le jar comme pour CTT-17.

Rapport : `<projet>/docs/recette/CTT-18-verrou-confirmation.md`
