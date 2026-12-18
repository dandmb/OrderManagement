# testeur : Recette CTT-17 job d'expiration (2026-12-16)


---

**Agent principal** · 2026-12-16 02:05 UTC

Recette en boîte noire de CTT-17 : job d'expiration automatique des réservations (aucune API propre : on observe par l'API existante, la base en lecture et les logs). Sources : docs/stories/CTT-17-expiration-reservations.md (CA1-CA10 + notes en tête), docs/decisions.md (C17, C18, C16b). Ne lis pas le PDF.

Application : port 8080 occupé par une application de Dan, n'y touche pas. Lance le jar déjà construit sur 8081 en arrière-plan avec un délai court pour ne pas attendre 60 s : `cd <projet> && /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home/bin/java -jar build/libs/order-management-0.0.1-SNAPSHOT.jar --server.port=8081 --orders.expiration.fixed-delay=PT5S > <dossier temporaire> 2>&1` ; ne relance pas le build ; arrête-le à la fin avec `pkill -f "order-management-0.0.1-SNAPSHOT.jar --server.port=8081"`. Vérifie aussi, brièvement, qu'avec la valeur par défaut le passage a lieu toutes les ~60 s (une relance du jar sans l'option, une commande vieillie, observation ≤ 70 s), puis reviens au délai court ou arrête.

Préparation de données autorisée, et seulement celle-ci (à tracer) : créer tes commandes par `POST /orders`, puis reculer par UPDATE SQL `created_at` et `reservation_expires_at` de tes seules commandes. Aucune autre écriture en base (ni statut, ni stock). Lecture en base : `docker exec carbookr-test-technique-postgres-1 sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "…"'`.

Vérifie : commande PENDING vieillie de 20 min (plusieurs produits) → après un passage : CANCELLED / RESERVATION_EXPIRED, échéance null, stock rendu exactement ; commande non vieillie (≤ 14 min) non touchée ; CONFIRMED et CANCELLED (par annulation API) non touchées même vieillies ; après expiration, confirmer → 409 RESERVATION_EXPIRED avec le `detail` exact (heure = createdAt + 15 min), annuler → 409 INVALID_ORDER_STATUS ; log INFO présent seulement pour un passage qui a expiré au moins une commande, aucun log quand rien n'est expiré ; lot : 101+ commandes vieillies → 100 au premier passage puis le reste au suivant (si faisable) ; confirmation lancée en rafale au moment où le job tourne sur des commandes non expirées : aucune 500. Signale ce qui n'est pas vérifiable en boîte noire (interruption sur panne de base, transactions entrelacées, frontière à la microseconde) comme couvert par les tests automatisés.

Produis docs/recette/CTT-17-expiration-reservations.md (format de docs/recette/CTT-11-*). ## Rapport au lead (8 lignes max).


**Agent** · 2026-12-16 02:05 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-17-expiration-reservations.md


**Agent** · 2026-12-16 02:05 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:05 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:05 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:06 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:06 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:07 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:07 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:07 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:08 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:09 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:09 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:10 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:11 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:12 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:12 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:14 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 02:15 UTC

> *Outil `Write`* : <projet>/docs/recette/CTT-17-expiration-reservations.md


**Agent** · 2026-12-16 02:15 UTC

## Rapport au lead

- **Résultat :** CA1, CA2, CA3, CA4, CA6, CA10 et la rafale de confirmations, soit tout ce qui s'observe en boîte noire, ne donnent aucun KO. CA5, CA7, CA8 et CA9 ne sont pas exécutables sur le jar (doublure de panne, deux passages simultanés, transactions entrelacées). Ils restent couverts par les tests automatisés.
- **Anomalie fonctionnelle :** aucune. Les `detail`, `orderId`, `currentStatus` et `application/problem+json` sont conformes, et les deux journaux ne contiennent aucune ligne `ERROR`.
- **Stock et lot :** le stock est rendu exactement (CA1 : [418, 88] retrouvé). Avec 101 commandes expirées, le premier passage en traite 100, puis le suivant la dernière. La commande restée en attente est la plus récente (411).
- **Délais et logs :** passages toutes les 5 s avec l'option. Par défaut, deux passages sont espacés de 60,04 s. Une ligne `INFO` n'apparaît que pour un passage qui a expiré au moins une commande.
- **Rafale :** 240 confirmations à ±0,5 s de l'échéance, plus 40 pendant l'activité du job : 0 erreur 500, un seul gagnant par commande, stock 301 attendu = 301. Je n'ai pas observé de `CONCURRENT_MODIFICATION` : la confirmation refuse déjà toute commande échue sans rien écrire.
- **Non vérifiable en boîte noire :** la frontière à la microseconde (vérifiée à la seconde près en temps réel), l'erreur isolée sur une commande, les passages simultanés, les transactions entrelacées et la panne de base. Je n'ai pas non plus testé une annulation API en vrais threads contre le job.
- **Données :** seuls `created_at` et l'échéance de mes 491 commandes (ids 203 à 693) ont été modifiés, aucun statut ni stock. Il reste 374 `CANCELLED`, 117 `CONFIRMED` et 0 `PENDING`. Le stock du produit 1 passe de 418 à 301. Le jar est arrêté et le port 8081 libéré.
- **Tests :** `./gradlew test` n'a pas été lancé, car le build était interdit et je n'ai écrit aucun test dans `src/test`.
- **Rapport :** `<projet>/docs/recette/CTT-17-expiration-reservations.md`
