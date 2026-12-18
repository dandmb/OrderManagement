# testeur : Recette CTT-19 verrou annulation (2026-12-16)


---

**Agent principal** · 2026-12-16 03:05 UTC

Recette en boîte noire de CTT-19 (verrouillage pessimiste de l'annulation). Sources : docs/stories/CTT-19-verrou-annulation.md (CA1-CA6), docs/decisions.md (C18, C20). Ne lis pas le PDF. Format du rapport : docs/recette/CTT-18-verrou-confirmation.md ; tu peux t'inspirer des scripts de recette existants dans <dossier temporaire>

Application : port 8080 occupé par une application de Dan, n'y touche pas. Le jar est déjà construit depuis le code actuel ; lance-le en arrière-plan : `cd <projet> && /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home/bin/java -jar build/libs/order-management-0.0.1-SNAPSHOT.jar --server.port=8081 --orders.expiration.fixed-delay=PT5S > <dossier temporaire> 2>&1` ; arrête-le à la fin avec `pkill -f "order-management-0.0.1-SNAPSHOT.jar --server.port=8081"`.

Préparation autorisée, et seulement celle-ci (à tracer) : commandes créées par l'API, `created_at`/`reservation_expires_at` reculés sur tes seules commandes. Lecture en base : `docker exec carbookr-test-technique-postgres-1 sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "…"'`.

Vérifie par HTTP en rafales répétées (≥ 30 essais chacune) : deux annulations simultanées → toujours 200 + 409 INVALID_ORDER_STATUS (`detail` exact, `currentStatus` CANCELLED), stock rendu une seule fois ; annulation et confirmation simultanées → seuls les états finaux cohérents, codes 200 ou 409 INVALID_ORDER_STATUS ; annulations en rafale sur des commandes qui expirent pendant que le job tourne → 200 ou 409 INVALID_ORDER_STATUS, stock rendu une fois. Dans **tous** les cas : **jamais** CONCURRENT_MODIFICATION ni 500, aucune ligne ERROR dans le log. Non-régression de l'annulation (200 nominal, 409 fenêtre de 24 h dépassée, 409 déjà annulée, 404, 400) et collection Postman. Signale ce qui relève des tests automatisés (ordre forcé, comptage SQL, filet @Version).

Produis docs/recette/CTT-19-verrou-annulation.md. ## Rapport au lead (6 lignes max).


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-19-verrou-annulation.md


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Read`* : <projet>/docs/recette/CTT-18-verrou-confirmation.md


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Read`* : <dossier temporaire>


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Read`* : <dossier temporaire>


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Read`* : <dossier temporaire>


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Read`* : <dossier temporaire>


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Read`* : <dossier temporaire>


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:05 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:06 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:06 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:08 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:08 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:08 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:08 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:09 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:09 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:09 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:10 UTC

> *Outil `Write`* : <projet>/docs/recette/CTT-19-verrou-annulation.md


**Agent** · 2026-12-16 03:10 UTC

> *Outil `Edit`* : <projet>/docs/recette/CTT-19-verrou-annulation.md


**Agent** · 2026-12-16 03:10 UTC

## Rapport au lead

Rapport : `<projet>/docs/recette/CTT-19-verrou-annulation.md`.

- **Résultat** : 0 KO sur ce qui est observable en HTTP, c'est-à-dire CA1 à CA4 en rafales, la non-régression de l'annulation (200, fenêtre de 24 h, déjà annulée, 404, 400) et Postman (24/24).
- **Non exécuté sur le jar** : CA5 (comptage SQL, `for no key update`, UPDATE en dernier), CA6 (`@Version`) et l'ordre forcé de CA1 à CA4. Ces points relèvent des tests automatisés, et `./gradlew test` n'a pas été lancé.
- **Rafales** : 50 doublons d'annulation (40 à 2 appels, 10 à 4) donnent toujours un 200 et des 409 `INVALID_ORDER_STATUS` exacts, `version` 1, stock rendu une fois. Sur 60 rafales annulation/confirmation, j'ai observé les deux ordres (25 confirmations d'abord, 35 annulations d'abord), tous conformes.
- **Courses avec le job à 5 s** : 270 commandes, 1 260 annulations, dont 82 commandes gagnées par le job. Un seul gagnant par commande, stock exact. Il n'y a eu aucun `CONCURRENT_MODIFICATION`, aucune 500 et aucune ligne `ERROR`.
- **Anomalie** : aucune fonctionnelle. Mon premier lancement de la course 2 a créé 144 commandes `PENDING` avant de buter sur un stock insuffisant. Je les ai annulées par l'API et le stock est revenu à 144.
- **Préparation** : commandes 869 à 1544 créées par l'API, `created_at` et échéance reculés sur mes seules commandes. Stock du produit 1 : 144 → 142 (une commande confirmée de 2 unités, laissée par le test de la fenêtre de 24 h). Jar arrêté, 8080 non touché.
