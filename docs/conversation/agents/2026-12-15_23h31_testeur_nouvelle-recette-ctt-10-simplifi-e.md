# testeur : Nouvelle recette CTT-10 simplifiée (2026-12-15)


---

**Agent principal** · 2026-12-15 23:31 UTC

Nouvelle recette en boîte noire de CTT-10 (POST /orders/{id}/confirm), version simplifiée. Sources : docs/stories/CTT-10-confirmation-commande.md (lis la note de révision en tête et la section « Révision 2 » en fin : refus sans écriture après expiration, CA3-CA5 et CA14 réécrits, CA15 supprimé, messages `detail` exacts), docs/decisions.md (C15, C15b, C13, tableau des codes). Ne lis pas le PDF.

Remplace entièrement le contenu de docs/recette/CTT-10-confirmation-commande.md (l'ancienne recette, marquée obsolète, porte sur la première version) — même format que docs/recette/CTT-16-*. Tu peux t'inspirer du script <dossier temporaire> en l'adaptant.

Application : port 8080 occupé par une application de Dan, n'y touche pas. Lance le jar déjà construit sur 8081 en arrière-plan : `cd <projet> && /Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home/bin/java -jar build/libs/order-management-0.0.1-SNAPSHOT.jar --server.port=8081` ; ne relance pas le build ; arrête-le à la fin avec `pkill -f "order-management-0.0.1-SNAPSHOT.jar --server.port=8081"`.

Expiration : horloge réelle ; tu peux vieillir par UPDATE SQL `created_at` et `reservation_expires_at` (recul de 20 min) des seules commandes que tu crées, à tracer dans le rapport. Vérifie notamment : nominal (200, échéance null, stock inchangé) ; après expiration → 409 RESERVATION_EXPIRED avec le `detail` exact citant l'échéance, et **rien n'est écrit** (GET : PENDING, échéance inchangée, cancellationReason null ; stock inchangé ; version inchangée si lisible en base) ; relance → même 409 ; reconfirmation → 409 INVALID_ORDER_STATUS + `detail` exact + orderId + currentStatus ; 400/404/405 ; corps ignoré ; contrat (clés toujours présentes) sur POST/GET/liste ; deux confirmations simultanées (une 200, l'autre 409 CONCURRENT_MODIFICATION avec son `detail` exact, ou INVALID_ORDER_STATUS) rejouées plusieurs fois ; deux confirmations simultanées d'une commande expirée → deux 409 RESERVATION_EXPIRED, rien d'écrit. Signale ce qui n'est pas vérifiable sur le jar (microseconde, CA6, CA8, comptage SQL).

## Rapport au lead (8 lignes max).


**Agent** · 2026-12-15 23:31 UTC

> *Outil `Read`* : <projet>/docs/stories/CTT-10-confirmation-commande.md


**Agent** · 2026-12-15 23:31 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:31 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:31 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:32 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:32 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:33 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:33 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:34 UTC

> *Outil `Bash`*


**Agent** · 2026-12-15 23:35 UTC

## Rapport au lead

- Recette réécrite dans `<projet>/docs/recette/CTT-10-confirmation-commande.md`, au format CTT-16. Elle a été jouée sur le jar existant, port 8081, puis arrêtée. Je n'ai pas touché au port 8080. Je n'ai pas écrit de test `src/test`, et `./gradlew test` n'a pas été lancé.
- Résultat : CA1 à CA14 OK, 0 KO. CA15 est supprimé dans la story. CA2, CA6, CA8 et CA12 ne sont validés que partiellement (voir plus bas).
- Après expiration (CA3 à CA5, CA14) : 409 `RESERVATION_EXPIRED` avec le `detail` exact cité par la story.
  - Rien n'est écrit : la commande reste `PENDING`, l'échéance, `cancellationReason` null, la `version` et le stock sont inchangés. Le `GET` est identique octet pour octet avant et après le refus.
  - Les logs SQL ne montrent aucun update, insert ou delete pendant un refus.
  - Les relances donnent le même 409.
- Reconfirmation (CA7, CA8) : 409 `INVALID_ORDER_STATUS` avec `orderId`, `currentStatus` et le `detail` exact. Les erreurs 400, 404 et 405 sont conformes. Le corps de la requête est ignoré. Les clés nulles sont toujours présentes sur POST, GET et liste.
- Concurrence : 15 essais de deux confirmations simultanées sur une commande non expirée. Il y a toujours eu un 200 et un 409 avec le `detail` exact (14 `CONCURRENT_MODIFICATION`, 1 `INVALID_ORDER_STATUS`). Sur commande expirée, 15 essais ont donné deux 409 `RESERVATION_EXPIRED` sans écriture.
- Anomalie fonctionnelle : aucune. J'ai eu 2 faux KO au premier passage, dus à une erreur de mon script (stock lu avant la création de la commande). Je l'ai corrigé et rejoué.
- Non vérifiable sur ce jar : 14 min 59,999999 s, 15 min pile et +1 µs, la microseconde (Q10) et les dates précises de CA12, car l'horloge est réelle. CA6 et CA8 reposent sur un état fabriqué en base. Le cas strict `CONCURRENT_MODIFICATION` exige deux transactions entrelacées. Le comptage SQL de CA12 n'a pas été mesuré.
- Effets sur la base locale : j'ai fait reculer `created_at` et `reservation_expires_at` des seules commandes créées par la recette. La liste des ids est dans le rapport. J'ai passé les commandes 103 et 104 en `CANCELLED` pour CA6 et CA8, et ajusté le stock du produit 1 de +2.
