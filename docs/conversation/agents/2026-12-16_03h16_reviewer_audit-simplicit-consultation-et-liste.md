# reviewer : Audit simplicité consultation et liste (2026-12-16)


---

**Agent principal** · 2026-12-16 03:16 UTC

Audit de SIMPLICITÉ (lecture seule, ne modifie rien) sur la branche develop à jour, périmètre : la consultation (CTT-15, GET /orders/{id}) et la liste paginée (CTT-16, GET /customers/{id}/orders). Fichiers : `OrderController.kt` (GET), `CustomerOrderController.kt`, `CustomerOrdersQuery.kt`, `OrderPageResponse.kt`, `CustomerNotFoundException.kt`, `OrderService.getOrder` / `listCustomerOrders`, `OrderRepository.kt` (requêtes de lecture et de pagination), la partie d'`ApiExceptionHandler` ajoutée pour CTT-16 (BindException, messages de conversion), et leurs tests (GetOrderApiTest, CustomerOrdersApiTest, SqlStatementRecorder).

Contexte : le lead Dan a fait simplifier les dernières fonctionnalités (confirmation CTT-10 après révision C15b, annulation CTT-11, verrous CTT-18/19). Modèle de simplicité de référence : `Order.confirm` / `Order.cancel` et `OrderService.confirmOrder` / `cancelOrder`. Point d'attention : CTT-16 a nécessité un binding manuel (DataBinder, construction explicite de CustomerOrdersQuery) pour lire l'id seulement dans le chemin et page/size seulement dans la requête tout en listant toutes les erreurs (décision C14, Q7) : est-ce la manière la plus simple ? Propose une alternative plus lisible si elle existe (ex. `@PathVariable id: String` + `@RequestParam` + validation manuelle courte), en vérifiant qu'elle garde le contrat C14 (messages, cumul des erreurs, priorités, ?id= et en-têtes ignorés, paramètre répété → 400). Autres cibles : incohérences, code en trop, KDoc obsolètes ou trop longs, tests redondants ou sur-ingéniérés, `SqlStatementRecorder` vs statistiques Hibernate utilisées ailleurs (deux mécanismes pour la même chose ?). Sources : docs/decisions.md (C13, C14), CLAUDE.md ; ne lis pas le PDF. Toute simplification doit garder le comportement et le contrat ; signale toute proposition qui le changerait.

Pour chaque constat : fichier:ligne, catégorie (incohérence / code en trop / complexité inutile / doc obsolète / test redondant), gravité, proposition concrète (avant → après si court), gain (lignes retirées approx.), risque. Classe par gravité. Termine par ## Rapport au lead (10 lignes max) avec le total estimé de lignes retirables.


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:16 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:17 UTC

> *Outil `Bash`*


**Agent** · 2026-12-16 03:18 UTC

# Audit de simplicité : CTT-15 (consultation) et CTT-16 (liste paginée)

Lecture seule. Je n'ai lancé ni build ni tests. Les propositions ci-dessous sont raisonnées, pas exécutées.

Un point de contrat manque dans les tests : aucun test ne couvre le paramètre répété (`?size=1&size=2` → 400, C14). Je l'ai constaté en lisant `CustomerOrdersApiTest`, qui ne contient aucun cas répété. Ce point passe en premier ci-dessous.

## 1. Binding manuel de `listCustomerOrders` (la question de Dan)

### [Important] `CustomerOrderController.kt:19-63` et `CustomerOrdersQuery.kt:15-35` : complexité inutile

**Constat.** La mécanique de binding pèse plus que le besoin.
- Le contrôleur construit un `DataBinder`, un `ResolvableType`, un `ValueResolver` anonyme et un `DefaultConversionService` partagé. Il injecte aussi un `LocalValidatorFactoryBean` concret, juste pour valider trois champs.
- `CustomerOrdersQuery` porte des paramètres de constructeur nullables et la constante `UNCONVERTED_ID = 0L`. Ces artifices existent uniquement pour que le binder puisse construire l'objet quand la conversion échoue.
- Le commentaire de 6 lignes sur `UNCONVERTED_ID` et les valeurs de repli est nécessaire pour comprendre ce montage. C'est le signe qu'il est trop subtil.

**Alternative.** Garder les signatures `String` / `String?` du contrôleur, avec leurs `@Parameter` pour OpenAPI. Remplacer le binder par une validation manuelle courte dans `CustomerOrdersQuery`, qui cumule les erreurs. Une exception dédiée les porte jusqu'au handler.

```kotlin
// controller
val query = CustomerOrdersQuery.parse(id, page, size)
return orderService.listCustomerOrders(query.id, query.page, query.size)

// dto
data class CustomerOrdersQuery(val id: Long, val page: Int, val size: Int) {
    companion object {
        fun parse(id: String, page: String?, size: String?): CustomerOrdersQuery {
            val errors = mutableListOf<FieldError>()
            fun number(field: String, raw: String?, default: Long?, min: Long, max: Long, bounds: String): Long {
                if (raw.isNullOrEmpty() && default != null) return default
                val value = raw?.toLongOrNull()
                if (value == null) errors += FieldError(field, "must be an integer")
                else if (value !in min..max) errors += FieldError(field, bounds)
                return value ?: default ?: 0
            }
            val query = CustomerOrdersQuery(
                number("id", id, null, 1, Long.MAX_VALUE, "must be greater than 0").toLong(),
                number("page", page, 0, 0, Int.MAX_VALUE.toLong(), "must be greater than or equal to 0").toInt(),
                number("size", size, 20, 1, 100, "must be between 1 and 100").toInt(),
            )
            if (errors.isNotEmpty()) throw InvalidRequestException(errors)
            return query
        }
    }
}
```

Le corps exact reste à écrire par le Dev, et je n'ai rien exécuté. Il faut écrire les bornes `Int` sans que `"2147483648"` passe pour un entier valide. Pour `page` et `size`, il faut donc que le dépassement de `Int` donne « must be an integer », comme dans le contrat actuel.

Côté `ApiExceptionHandler` :
- `FieldError` sort de la classe imbriquée.
- On ajoute `InvalidRequestException(errors)` et un handler de 3 lignes qui appelle `validationError(ex.errors)`.
- On supprime `@ExceptionHandler(BindException)` et `fieldErrorMessage` (lignes 62-77). On ne garde que le corps de `handleBindException`, utilisé par `handleMethodArgumentNotValid`.
- La branche `TypeMismatchException` de `fieldErrorMessage` devient inutile. Les erreurs de type d'un corps JSON passent par `HttpMessageNotReadable`, pas par `BindException`.

**Contrat C14 conservé.**
- Messages : identiques. La langue reste l'anglais, car aucun message ne dépend de la locale.
- Cumul des erreurs : toutes les erreurs de `id`, `page` et `size` sont listées d'un coup.
- Priorités : URL invalide → paramètres invalides → 404 client inconnu. Les erreurs sont levées avant tout appel au service.
- `?id=` et les en-têtes sont ignorés : seuls `@PathVariable id` et `@RequestParam` sont lus.
- Paramètre répété : Spring fournit `"1,2"` pour un `String?`. `toLongOrNull` échoue, donc 400 « must be an integer » sur le champ. C'est le même résultat qu'avec `DataBinder`.
- Paramètre vide : valeur par défaut, comme aujourd'hui.

**Écart de comportement à signaler.** `DefaultConversionService` passe par `NumberUtils.parseNumber`, qui accepte les formes hexadécimales (`0x10`, `#10`) et ignore les espaces autour de la valeur. `toLongOrNull` les refuse (400). Aucun test ni aucune règle de C14 ne couvre ces formes. Le changement est donc invisible dans les tests, mais il est réel : à valider par Dan.

**Gain.** Environ 35 à 40 lignes de moins au net (contrôleur −40, handler −10, nouvelle exception +6, requête de ±0). On supprime aussi 6 imports et la dépendance à `LocalValidatorFactoryBean`.

**Risque.** Faible : les tests existants (paramétrés + cumul) couvrent le contrat. Il faut ajouter le test du paramètre répété.

**Alternatives écartées.**
- `@PathVariable id: Long` + `@RequestParam Int` + `@Validated` : on perd le cumul, car le premier `TypeMismatchException` est levé seul. Cela casse la décision C14/Q7, que testent les lignes 371-384 de `CustomerOrdersApiTest`.
- `@ModelAttribute` : il lit aussi `?id=`, les en-têtes et les variables de chemin, ce que C14 interdit.

Le choix actuel est donc justifié sur le fond, mais plus compliqué que nécessaire. La validation manuelle est la plus simple.

### [Mineur] `CustomerOrdersApiTest` : tests manquants et en trop pour ce contrat

- **Manquant.** Aucun test pour `?size=1&size=2` ni `?page=1&page=2`, qui doivent donner 400 sur le champ concerné (C14). Ajouter un cas dans le `@CsvSource` paramétré (+2 lignes).
- **Boucle superflue, lignes 211-217.** Les 3 jeux d'en-têtes (`1/1`, `0/0`, `-1/abc`) prouvent la même chose. Un seul suffit (−4 lignes). Risque nul.
- **Doublon, lignes 411-413.** Le sous-cas `invalidId` répète les lignes 375-379, qui sont plus complètes (−4 lignes).

## 2. Tests et mécanismes de comptage SQL

### [Important] Deux mécanismes pour la même chose : `SqlStatementRecorder` et les statistiques Hibernate (test redondant)

**Où.**
- Les statistiques Hibernate (`generate_statistics` + `statistics.prepareStatementCount`) sont utilisées dans `GetOrderApiTest.kt:31-33,48-49,233-240`, `Ctt15GetOrderAcceptanceTest.kt:30-32,97,240`, et `ConfirmOrderApiTest.kt:35,382-389`.
- Le recorder est utilisé dans `CustomerOrdersApiTest`, `CancelOrderApiTest`, `ReservationExpiryJobTest` et `ConfirmOrderApiTest`.
- `ConfirmOrderApiTest` utilise donc les deux mécanismes (lignes 35 et 37).

**Proposition.** Le recorder fait strictement plus : il donne le texte du SQL et le nombre d'instructions via `recorded().size`. Les statistiques ne donnent que le nombre. Il suffit de migrer les trois occurrences vers le recorder :
- `statistics.clear()` devient `SqlStatementRecorder.clear()`.
- `statistics.prepareStatementCount` devient `SqlStatementRecorder.recorded().size`.
- On retire de chaque classe : la propriété `generate_statistics`, l'autowire `EntityManagerFactory`, l'import `SessionFactory`, et le niveau de log `StatisticalLoggingSessionEventListener=WARN` de `GetOrderApiTest`. Il ne sert qu'à faire taire les statistiques.

**Gain.** Environ 15 lignes. Le comptage SQL passe par un seul mécanisme.

**Risque.**
- Le recorder est statique et suppose qu'aucun job ne tourne en arrière-plan. C'est déjà vrai dans les tests, et c'est documenté dans sa KDoc.
- Les cas du comptage du recorder (`prepareStatement` côté inspecteur) et des statistiques sont équivalents pour ces requêtes.

### [Mineur] `GetOrderApiTest` (255 lignes) et `Ctt15GetOrderAcceptanceTest` (288 lignes) : tests redondants

Les deux classes couvrent les mêmes scénarios : nominal, valeurs lues telles qu'enregistrées, 404, 400, N+1, `ProblemDetail`, 405. Seul CA4 (format 100,00 / 100,01) semble propre à l'acceptation.

C'est un livrable du processus (tests de recette « boîte noire » du Testeur), comme `Ctt8` et `Ctt9`. La suppression est donc un arbitrage de pilotage pour Dan, pas une simplification technique.

Une option possible : alléger l'une des deux classes, quitte à garder les deux. L'estimation est de 100 à 150 lignes retirables.

**Risque.** Perte de la traçabilité CA ↔ test si on retire l'acceptation.

### [Mineur] Helpers de test copiés d'un fichier à l'autre

`private fun assertProblem` est dupliqué dans 7 fichiers (`GetOrderApiTest`, `ConfirmOrderApiTest`, `CustomerOrdersApiTest`, `CancelOrderApiTest`, `CreateOrderApiTest`, `ApiExceptionHandlerTest`, `Ctt15GetOrderAcceptanceTest`, `Ctt9CreateOrderAcceptanceTest`). `postOrder` est dupliqué dans 6 fichiers, avec `body()` et `orderId()`.

Une extraction dans `support/` (par exemple `ApiTestSupport.kt`) retirerait environ 8 à 12 lignes par classe. Cela reste hors du seul périmètre CTT-15/16.

**Risque.** Faible, mais le gain réel est surtout de la cohérence. Les variantes de `assertProblem` diffèrent légèrement : `tools.jackson` pour l'un, `java.lang` pour l'autre. Il faudra les aligner.

### [Mineur] Redondances internes à `CustomerOrdersApiTest`

- Lignes 145-146 : `listOrders(customer).body()` comparé à lui-même, puis une seconde fois pour les ids. La ligne 146 suffit (−1 ligne).
- Ligne 126 : `contains("\"status\":\"PREMIUM\"", "\"total\":38.00")` répète ce que vérifie le test « exactly the body of GET orders by id » (lignes 164-182).

## 3. Code en trop, incohérences, documentation

### [Mineur] KDoc obsolètes : « as stored at creation »

- `OrderService.kt:56` : « Returns the order as stored at creation ».
- `OrderService.kt:64` : « as stored at creation ».

Depuis la confirmation (CTT-10) et l'annulation (CTT-11), le statut change après la création. C13 dit « tel qu'enregistré ». Écrire « as stored » dans les deux.

### [Mineur] `OrderService.listCustomerOrders:79` : double `map`

`ids.map { orders.getValue(it) }.map(OrderResponse::from)` peut devenir `ids.map { OrderResponse.from(orders.getValue(it)) }`. Gain d'une ligne, aucun risque.

### [Mineur] `OrderService.listCustomerOrders:68-69` : isolation `REPEATABLE_READ`

Elle est justifiée par le commentaire : le `count` et la page lisent le même instantané. Ce n'est pas du code mort. Mais c'est la seule transaction du projet avec une isolation non standard, pour un écart qui n'existe qu'en cas d'insertion concurrente. Les commandes ne sont jamais supprimées, donc `totalElements` serait au pire en retard d'une commande. Dan peut garder ce choix, mais ce n'est pas requis par C14. Les 2 lignes (annotation + commentaire) sont retirables.

**Risque.** Changement de comportement mineur : le `totalElements` peut dériver d'une unité sous concurrence. Je ne propose pas de le retirer sans l'accord de Dan.

### [Mineur] Message `"must be greater than 0"` répété 5 fois

La chaîne apparaît dans `OrderController.kt` (3 endpoints POST/GET, lignes 31, 37, 43) et `CustomerOrdersQuery.kt:17`. Seul `getOrder` a le commentaire expliquant le pourquoi (ligne 30). Les deux autres endpoints répètent l'annotation sans commentaire. Si on supprime le binder, la chaîne reste présente dans `CustomerOrdersQuery`. Une constante partagée est possible, mais le gain est faible (YAGNI) : ce n'est pas à faire.

### [Mineur] `OrderPageResponse.of` : fabrique inutile en apparence

Le compagnon `of` recopie les 4 paramètres en arguments nommés pour calculer `totalPages`. On peut garder le constructeur primaire et calculer le total des pages à l'appel (ligne dans le service). Gain de 6 lignes, mais le calcul dans le DTO est plus lisible, car il est testé à un seul endroit. Je ne le recommande pas.

### Points sans objet (vérifiés conformes)

- `OrderController.getOrder` : minimal, rien à retirer.
- `CustomerNotFoundException` : cohérente avec `OrderNotFoundException`.
- `OrderRepository` : toutes les requêtes de lecture sont utilisées. L'index `ix_orders_customer_id_created_at` correspond bien à `findPageIdsByCustomerId`.
- `SqlStatementRecorder` : la KDoc est à jour (le job d'expiration est bien désactivé dans `src/test/resources/config/application.yaml`).

## Rapport au lead

Un seul constat porte un vrai gain de lisibilité : le binding manuel de CTT-16, simplifiable.

1. **Important : binding `DataBinder` de CTT-16.** Remplacer par une validation manuelle sur `String` qui cumule les erreurs (`CustomerOrdersQuery.parse` + `InvalidRequestException`). Contrat C14 conservé : messages, cumul, priorités, `?id=` et en-têtes ignorés, paramètre répété → 400. Un seul écart : les formes hexadécimales et les espaces autour de la valeur, acceptés aujourd'hui, seraient refusés (à valider par Dan). Gain : environ 35-40 lignes.
2. **Important : deux mécanismes de comptage SQL.** Migrer `GetOrderApiTest`, `Ctt15GetOrderAcceptanceTest` et `ConfirmOrderApiTest` vers `SqlStatementRecorder`. Gain : environ 15 lignes.
3. **Trou de test : paramètre répété.** `?size=1&size=2` n'est pas testé alors que C14 l'exige. À ajouter (+2 lignes).
4. **Mineurs.** KDoc « as stored at creation » obsolètes (`OrderService`:56, 64), double `map`, 2 boucles de test inutiles, redondances `GetOrderApiTest` / `Ctt15…AcceptanceTest` (arbitrage de pilotage), helpers de test dupliqués.

**Total estimé de lignes retirables :** environ 55 lignes de code et de tests sans toucher à l'acceptation (35-40 + 15 + 5), et jusqu'à environ 150 de plus si Dan accepte d'alléger l'une des deux classes de test de CTT-15.

**Fichiers concernés :**
- `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/controller/CustomerOrderController.kt`
- `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/dto/CustomerOrdersQuery.kt`
- `<projet>/src/main/kotlin/com/carbookr/ordermanagement/shared/exception/ApiExceptionHandler.kt`
- `<projet>/src/main/kotlin/com/carbookr/ordermanagement/order/service/OrderService.kt`
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/CustomerOrdersApiTest.kt`
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/GetOrderApiTest.kt`
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/acceptance/Ctt15GetOrderAcceptanceTest.kt`
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/order/ConfirmOrderApiTest.kt`
- `<projet>/src/test/kotlin/com/carbookr/ordermanagement/support/SqlStatementRecorder.kt`
