# API task-api

## Introduction

- URL de base : `http://localhost:8080` (port par défaut, `server.port` n'est pas redéfini dans `application.properties`).
- Toutes les routes sont sous `/api/tasks` (`TaskController`).
- Les erreurs gérées par `GlobalExceptionHandler` sont renvoyées au format `ProblemDetail` (RFC 9457), avec le type de contenu `application/problem+json` :
  - tâche introuvable (`TaskNotFoundException`) : 404, `detail` = `Task not found: <id>` ;
  - corps invalide (`MethodArgumentNotValidException`) : 400, `detail` = `Validation failed`, plus une propriété `errors` (objet `champ -> message`, un message par champ) ;
  - propriété de tri inconnue (`PropertyReferenceException`) : 400, `detail` = `Unknown sort property: <propriété>` ;
  - pagination impossible (`InvalidPageRequestException`) : 400, `detail` = message de l'exception (voir [GET /api/tasks](#get-apitasks)).

Les autres erreurs (par exemple une conversion de paramètre impossible) ne passent pas par `GlobalExceptionHandler` : voir le cas « id non numérique » plus bas.

## Liste des endpoints

| Méthode | Route | Succès | Documentation |
|---|---|---|---|
| `GET` | `/api/tasks` | 200 | [ci-dessous](#get-apitasks) |
| `GET` | `/api/tasks/export` | 200 (CSV) | [ci-dessous](#get-apitasksexport) |
| `GET` | `/api/tasks/{id}` | 200 | à détailler |
| `POST` | `/api/tasks` | 201 (+ en-tête `Location`) | à détailler |
| `PUT` | `/api/tasks/{id}` | 200 | à détailler |
| `DELETE` | `/api/tasks/{id}` | 204 | [ci-dessous](#delete-apitasksid) |

## GET /api/tasks

Renvoie une page de tâches, sous la forme d'un **tableau JSON simple** (pas d'objet `Page`, pas de `content`, `totalElements` ni `totalPages`).

Code : `TaskController.findAll` -> `TaskService.findAll` -> `TaskRepository.findAllBy(Pageable)` -> `TaskMapper.taskToTaskResponse` pour chaque tâche.

Avant d'appeler le repository, `TaskService.findAll` :

1. rejette la requête si l'offset (`page * size`) dépasse `Integer.MAX_VALUE` (`InvalidPageRequestException`, voir [Codes d'erreur](#codes-derreur)) ;
2. ajoute `id` croissant comme critère de tri secondaire si le tri demandé ne contient pas déjà `id`.

`findAllBy` renvoie une `List<Task>` : la requête SQL applique `ORDER BY`, `LIMIT` et `OFFSET`, sans requête `COUNT` supplémentaire. Conséquence : la réponse ne dit pas combien de tâches existent au total. Pour savoir si on a atteint la fin, il faut constater qu'une page contient moins de `size` éléments (ou est vide).

### Paramètres

Tous optionnels, passés dans la query string. Ils sont lus par Spring Data (`Pageable`) avec les valeurs par défaut de `@PageableDefault(size = 20, sort = "id")` et la limite `spring.data.web.pageable.max-page-size=100` (`application.properties`).

| Nom | Type | Défaut | Description |
|---|---|---|---|
| `page` | entier | `0` | Numéro de page, **à partir de 0** |
| `size` | entier | `20` | Nombre de tâches par page, **100 au maximum** |
| `sort` | `propriété[,asc\|desc]` | `id` (croissant) | Tri, sur un nom de propriété Java de `Task` : `id`, `title`, `description`, `completed`, `createdAt` |

Précisions :

- `size` supérieur à 100 : la valeur est ramenée à 100, sans erreur (`TaskListTest.sizeAbove100IsCappedTo100` : `size=500` avec 105 tâches renvoie 100 éléments).
- `sort` peut être répété pour un tri multiple : `?sort=completed&sort=createdAt,desc`.
- Dès que `sort` est fourni, il **remplace** le tri par défaut de `@PageableDefault`. Mais si `id` ne figure pas dans le tri demandé, `TaskService` ajoute `id` croissant en **dernier critère** : `?sort=title,desc` trie en réalité par `title` décroissant puis `id` croissant. Les tâches à égalité gardent donc un ordre stable d'une page à l'autre, sans avoir à ajouter `&sort=id`.
- Si `id` figure déjà dans le tri (ex. `?sort=id,desc` ou `?sort=id,desc&sort=completed`), le tri est utilisé tel quel, sans critère ajouté.
- `sort` utilise le nom de propriété Java (`createdAt`), pas le nom de colonne SQL (`created_at`). Une propriété inconnue donne un 400 (voir [Codes d'erreur](#codes-derreur)).

### Exemple de requête

Git Bash (guillemets obligatoires à cause du `&`) :

```bash
curl -i "http://localhost:8080/api/tasks?page=0&size=2"
```

Avec un tri :

```bash
curl -i "http://localhost:8080/api/tasks?page=0&size=10&sort=createdAt,desc"
```

PowerShell (`Invoke-RestMethod` convertit directement le JSON en objets) :

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/tasks?page=0&size=2"
```

Pour voir le JSON brut :

```powershell
(Invoke-WebRequest -Uri "http://localhost:8080/api/tasks?page=0&size=2").Content
```

### Réponse 200 OK

```http
HTTP/1.1 200 OK
Content-Type: application/json
```

```json
[
  {
    "id": 1,
    "title": "Rédiger la doc",
    "description": "Documenter GET /api/tasks",
    "completed": false,
    "createdAt": "2026-12-03T09:15:42.123456Z"
  },
  {
    "id": 2,
    "title": "Relire",
    "description": null,
    "completed": true,
    "createdAt": "2026-12-03T09:20:05.654321Z"
  }
]
```

Chaque élément est un `TaskResponse` (`controller/dto/TaskResponse.java`) :

| Champ | Type JSON | Description |
|---|---|---|
| `id` | nombre | Identifiant (`Long`, généré par la base) |
| `title` | chaîne | Titre, jamais `null` (100 caractères max) |
| `description` | chaîne ou `null` | Description optionnelle (1000 caractères max) |
| `completed` | booléen | `true` si la tâche est terminée (toujours présent, type primitif `boolean`) |
| `createdAt` | chaîne | Date de création (`Instant`, fixée à l'insertion par `@PrePersist`) |

Le format exact de `createdAt` n'est vérifié par aucun test. Avec Jackson 3 (Spring Boot 4), un `Instant` est sérialisé par défaut en chaîne ISO-8601 UTC, comme dans l'exemple ; le nombre de décimales dépend de la valeur stockée (colonne `created_at TIMESTAMP(6) WITH TIME ZONE` dans `V1__create_tasks.sql`, précision microseconde).

### Liste vide

La réponse est `200 OK` avec un tableau vide, jamais `404` :

```json
[]
```

Cela arrive quand il n'y a aucune tâche en base (`TaskListTest.emptyDatabaseReturns200WithEmptyArray`), ou quand `page` dépasse la dernière page (`TaskControllerTest.pageBeyondLastReturnsEmptyArray` : `page=5&size=2` avec 3 tâches ; `TaskListTest.pageBeyondEndReturnsEmptyArray` : `page=1` avec 3 tâches).

### Codes d'erreur

Les deux erreurs propres à cet endpoint passent par `GlobalExceptionHandler` et sont renvoyées en `ProblemDetail` (`application/problem+json`). Le handler ne fixe que le statut et `detail` ; `type`, `title` et `instance` sont remplis par Spring.

#### 400 : propriété de tri inconnue

Exemple : `?sort=foo`. La propriété n'est pas vérifiée à la lecture des paramètres mais à la construction de la requête JPA, qui lève `PropertyReferenceException` (`org.springframework.data.core`). `GlobalExceptionHandler.handleUnknownProperty` la traduit en 400.

```bash
curl -i "http://localhost:8080/api/tasks?sort=foo"
```

```http
HTTP/1.1 400 Bad Request
Content-Type: application/problem+json
```

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Unknown sort property: foo",
  "instance": "/api/tasks"
}
```

`detail` vaut `"Unknown sort property: " + ex.getPropertyName()`.

#### 400 : offset trop grand

Si `page * size` dépasse `Integer.MAX_VALUE` (2147483647), `TaskService.findAll` lève `InvalidPageRequestException` sans interroger la base. `GlobalExceptionHandler.handleInvalidPageRequest` la traduit en 400. Exemple : `?page=2147483647&size=100`.

```bash
curl -i "http://localhost:8080/api/tasks?page=2147483647&size=100"
```

```http
HTTP/1.1 400 Bad Request
Content-Type: application/problem+json
```

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Page offset exceeds 2147483647",
  "instance": "/api/tasks"
}
```

`detail` reprend le message de l'exception (`"Page offset exceeds " + Integer.MAX_VALUE`). Le calcul utilise la taille **après** plafonnement à 100.

#### Valeurs invalides de `page` et `size`

Pas de 400 : Spring Data ne rejette pas ces valeurs, il les corrige (comportement du framework). Une valeur supérieure à 100 pour `size` donne 100 (testé, voir ci-dessus). Pour les autres cas, non couverts par un test du projet : une valeur non numérique ou négative de `page` donne la page 0 ; une valeur non numérique, nulle ou négative de `size` donne la taille par défaut (20).

### Tests associés

`TaskControllerTest` (`@SpringBootTest` sur H2) :

- `firstPageReturnsOnlyRequestedSizeAsPlainArray` : `page=0&size=2` renvoie un tableau de 2 éléments, dans l'ordre des `id` ;
- `secondPageReturnsRemainingTasks` : `page=1&size=2` renvoie la tâche restante ;
- `pageBeyondLastReturnsEmptyArray` : page au-delà de la dernière -> `[]` ;
- `withoutParamsReturnsAllTasksWithDefaultSize` : sans paramètre, les 3 tâches sont renvoyées triées par `id`.

`TaskListTest` (`@SpringBootTest` sur H2) :

- `emptyDatabaseReturns200WithEmptyArray` : base vide -> 200 et `[]` ;
- `listReturnsTaskFields` : présence et valeurs de `id`, `title`, `description`, `completed` ; `createdAt` est une chaîne ;
- `listIsSortedByIdNotByTitle` : sans paramètre, tri par `id` et non par `title` ;
- `defaultPageSizeIs20` : 25 tâches, sans paramètre -> 20 éléments ;
- `defaultSizeSecondPageReturnsRemainingTasks` : `page=1` -> les 5 tâches restantes ;
- `requestedSizeAndPageSelectExpectedSlice` : `page=2&size=3` sur 10 tâches -> tâches 7, 8, 9 ;
- `sizeAbove100IsCappedTo100` : `size=500` sur 105 tâches -> 100 éléments ;
- `pageBeyondEndReturnsEmptyArray` : `page=1` sur 3 tâches -> `[]`.

`TaskListErrorTest` (`@SpringBootTest` sur H2) :

- `sortOnUnknownPropertyReturns400ProblemDetail` : `sort=foo` -> 400, `application/problem+json`, `status` = 400 ;
- `offsetAboveIntegerMaxValueReturns400ProblemDetail` : `page=2147483647&size=100` -> 400, `application/problem+json`, `status` = 400 ;
- `sortOnNonUniqueColumnUsesIdAsTieBreaker` : `sort=completed` sur 3 tâches à égalité -> ordre par `id`.

`TaskServiceTest` (JUnit 5 + Mockito) :

- `findAllAddsIdAscendingAsSecondarySortOnNonUniqueColumn` : `title,desc` devient `title,desc` puis `id,asc`, page et taille inchangées ;
- `findAllKeepsSortWhenIdAlreadyPresent` : `id,desc` puis `completed,asc` est conservé tel quel ;
- `findAllAddsIdAscendingWhenUnsorted` : sans tri, `id,asc` est ajouté ;
- `findAllRejectsOffsetAboveIntegerMaxValue` : `InvalidPageRequestException`, le repository n'est pas appelé.

Non testé : le texte exact de `detail` pour les deux 400 (les tests vérifient seulement que c'est une chaîne), les champs `type`, `title` et `instance`, le format exact de `createdAt`, et la correction des valeurs non numériques ou négatives de `page` et `size`.

## GET /api/tasks/export

Exporte les tâches au format **CSV**, en un seul fichier à télécharger (`tasks.csv`). Option : filtrer sur l'état `completed`.

Code : `TaskController.export` -> `TaskService.exportCsv` -> `TaskRepository.findAllByOrderByIdAsc()` (sans filtre) ou `TaskRepository.findAllByCompletedOrderByIdAsc(completed)` (avec filtre) -> `TaskCsvMapper.tasksToCsv`.

`TaskService.exportCsv` s'exécute dans la transaction en lecture seule déclarée au niveau de la classe (`@Transactional(readOnly = true)`).

La route littérale `/export` est prioritaire sur `/{id}` : `GET /api/tasks/export` n'est pas traité comme une recherche par id (`TaskExportTest.exportIsNotRoutedToFindById`).

### Paramètre

| Nom | Où | Type | Obligatoire | Description |
|---|---|---|---|---|
| `completed` | query string | booléen (`Boolean`) | non | `true` : seulement les tâches terminées ; `false` : seulement les tâches non terminées ; absent : toutes les tâches |

Pas de corps de requête. Pas de pagination ni de tri configurable : `page`, `size` et `sort` ne sont pas lus par cet endpoint.

### Exemple de requête

Git Bash (guillemets conseillés autour de l'URL à cause du `?`) :

```bash
curl -i http://localhost:8080/api/tasks/export
```

```bash
curl -i "http://localhost:8080/api/tasks/export?completed=true"
```

Pour enregistrer directement le fichier sous le nom proposé par le serveur (`-O` + `-J` utilisent l'en-tête `Content-Disposition`) :

```bash
curl -OJ "http://localhost:8080/api/tasks/export?completed=false"
```

La note Git Bash sur `--data-binary @fichier.json` ne s'applique pas ici : la requête n'a pas de corps.

PowerShell (`-OutFile` écrit les octets reçus tels quels, en UTF-8) :

```powershell
Invoke-WebRequest -Uri "http://localhost:8080/api/tasks/export?completed=true" -OutFile tasks.csv
```

### Réponse 200 OK

```http
HTTP/1.1 200 OK
Content-Type: text/csv;charset=UTF-8
Content-Disposition: attachment; filename="tasks.csv"
```

Ces deux valeurs exactes sont vérifiées par `TaskExportTest.exportReturns200WithCsvHeaders`.

Exemple de corps :

```text
id,title,description,completed,createdAt
1,Rédiger la doc,Documenter l'export,false,2026-12-03T09:15:42.123456Z
2,"Acheter lait, œufs",,true,2026-12-03T09:20:05.654321Z
3,Relire,"Il a dit ""ok""
puis il est parti",false,2026-12-03T09:25:10.000001Z
```

Format (`TaskCsvMapper`) :

- première ligne : en-tête fixe `id,title,description,completed,createdAt` ;
- une ligne par tâche, **triée par `id` croissant** ;
- séparateur de champ : `,` ; fin de ligne : `\n` (LF, pas CRLF), y compris **après la dernière ligne** ;
- `description` à `null` : champ vide (`2,...,,true,...`) ;
- `completed` : `true` ou `false` ;
- `createdAt` : `Instant.toString()`, soit ISO-8601 UTC (le nombre de décimales dépend de la valeur stockée) ;
- caractères non ASCII conservés tels quels, encodés en UTF-8 (`TaskExportTest.exportKeepsNonAsciiCharactersInUtf8`). Aucun BOM n'est ajouté.

Échappement, appliqué à `title` et `description` uniquement :

- protection contre l'injection de formules tableur : si le champ commence par `=`, `+`, `-`, `@`, une tabulation (`\t`) ou `\r`, il est préfixé par une apostrophe `'` (`=1+1` -> `'=1+1`) ; un de ces caractères ailleurs qu'en tête ne change rien (`a=b`) ;
- puis échappement RFC 4180 sur la valeur préfixée (`=1,2` -> `"'=1,2"`) ;
- si le champ contient `,`, `"`, `\r` ou `\n`, il est entouré de guillemets `"` et chaque `"` est doublé (`""`) ;
- sinon il est écrit tel quel (un `;` par exemple ne déclenche pas de guillemets) ;
- un retour à la ligne dans un champ est conservé à l'intérieur des guillemets : un enregistrement peut donc s'étendre sur plusieurs lignes physiques (tâche 3 de l'exemple).

### Base vide

`200 OK` avec seulement la ligne d'en-tête (suivie de `\n`), jamais `404` (`TaskExportTest.exportOnEmptyDatabaseReturnsHeaderOnly`) :

```text
id,title,description,completed,createdAt
```

Même chose si le filtre `completed` ne correspond à aucune tâche.

### Codes d'erreur

#### 400 : `completed` invalide

Exemple : `?completed=abc`.

`completed` est déclaré en `Boolean` : Spring ne peut pas convertir `abc` et lève `MethodArgumentTypeMismatchException`. Comme pour l'id non numérique de [DELETE /api/tasks/{id}](#delete-apitasksid), cette exception n'est pas gérée par `GlobalExceptionHandler` et le service n'est jamais appelé.

- Le code renvoyé est **400 Bad Request** (traitement par défaut de Spring MVC), vérifié par `TaskExportTest.exportWithInvalidCompletedReturns400`, qui vérifie aussi le type de l'exception.
- Ce n'est **pas** un `ProblemDetail`. Dans le test (MockMvc), le corps de la réponse est vide. Avec l'application lancée, Spring Boot peut ajouter sa réponse d'erreur par défaut (`timestamp`, `status`, `error`, `path`) : ce corps n'est vérifié par aucun test.

```bash
curl -i "http://localhost:8080/api/tasks/export?completed=abc"
```

```http
HTTP/1.1 400 Bad Request
```

La conversion est faite par Spring : en plus de `true` et `false`, il accepte d'autres écritures (par exemple `1`/`0`, `yes`/`no`). Ce comportement du framework n'est couvert par aucun test du projet.

#### 406 : en-tête `Accept` incompatible

L'endpoint est déclaré `produces = "text/csv"`. Une requête dont l'en-tête `Accept` exclut le CSV (par exemple `Accept: application/json`) reçoit **406 Not Acceptable**. Sans en-tête `Accept`, avec `Accept: text/csv` ou `Accept: */*`, la réponse reste 200.

Ce 406 n'est possible que parce que `GET /api/tasks/{id}` n'accepte que des identifiants entiers (`/{id:-?\d+}`) : sinon, la requête retomberait sur `/{id}` et donnerait un 400 (conversion de `export` en `Long` impossible). Conséquence : `GET /api/tasks/abc` renvoie désormais **405 Method Not Allowed** (et non plus 400) : le chemin correspond encore à `PUT` et `DELETE /{id}`, qui ne sont pas restreints, mais pas à un `GET`. `GET /api/tasks/-1` reste un 404 (id introuvable). `PUT` et `DELETE` sur `/api/tasks/abc` renvoient toujours 400.

```bash
curl -i -H "Accept: application/json" http://localhost:8080/api/tasks/export
```

```http
HTTP/1.1 406 Not Acceptable
```

### Limites connues

- **Tout en mémoire, pas de pagination** : toutes les tâches concernées sont chargées en une seule requête (`List<Task>`), puis le CSV complet est construit dans une `String` avant l'envoi. Sur une grosse base, la mémoire consommée et le temps de réponse croissent avec le nombre de tâches.
- **Injection de formules tableur neutralisée par une apostrophe** : un `title` ou une `description` commençant par `=`, `+`, `-`, `@`, `\t` ou `\r` est exporté avec un `'` en tête. Contrepartie : l'apostrophe fait partie de la donnée exportée (un texte légitime comme `-5 %` devient `'-5 %`), et un outil qui relit le CSV sans tableur la voit.

### Tests associés

`TaskExportTest` (`@SpringBootTest` + MockMvc sur H2) :

- `exportReturns200WithCsvHeaders` : 200, `Content-Type` = `text/csv;charset=UTF-8`, `Content-Disposition` = `attachment; filename="tasks.csv"` ;
- `exportIsNotRoutedToFindById` : `/export` ne tombe pas dans `/{id}` (200 et `text/csv`) ;
- `exportOnEmptyDatabaseReturnsHeaderOnly` : base vide -> ligne d'en-tête seule ;
- `exportReturnsAllTasksSortedByIdAscending` : sans filtre, toutes les tâches dans l'ordre des `id` (et non des titres) ;
- `exportWithCompletedTrueReturnsOnlyCompletedTasks` : `completed=true` -> seulement les tâches terminées ;
- `exportWithCompletedFalseReturnsOnlyPendingTasks` : `completed=false` -> seulement les tâches non terminées ;
- `exportWritesNullDescriptionAsEmptyField` : `description` `null` -> champ vide ;
- `exportEscapesCommaQuoteAndLineBreak` : virgule, guillemets et saut de ligne échappés ;
- `exportPrefixesFormulaFieldsWithApostrophe` : `=...` et `@...` préfixés par `'` puis entourés de guillemets si besoin ;
- `exportKeepsNonAsciiCharactersInUtf8` : accents conservés en UTF-8 ;
- `exportWithInvalidCompletedReturns400` : `completed=abc` -> 400, `MethodArgumentTypeMismatchException`.

`TaskCsvMapperTest` (test unitaire, sans Spring) :

- `tasksToCsvWithEmptyListReturnsHeaderOnly` : liste vide -> en-tête seul ;
- `tasksToCsvWritesOneLinePerTaskInGivenOrder` : une ligne par tâche, dans l'ordre reçu ;
- `tasksToCsvWritesNullDescriptionAsEmptyField` : `null` -> champ vide ;
- `tasksToCsvQuotesFieldContainingComma` : `a,b` -> `"a,b"` ;
- `tasksToCsvQuotesFieldAndDoublesQuotes` : `say "hi"` -> `"say ""hi"""` ;
- `tasksToCsvQuotesFieldContainingLineBreaks` : `\n` et `\r\n` -> champ entre guillemets ;
- `tasksToCsvQuotesFieldContainingCarriageReturnOnly` : `\r` seul -> champ entre guillemets ;
- `tasksToCsvLeavesPlainFieldUnquoted` : `;` et `é` -> pas de guillemets ;
- `tasksToCsvPrefixesTitleStartingWith{Equals,Plus,Minus,At,Tab}` : `=`, `+`, `-`, `@`, `\t` en tête -> préfixe `'` ;
- `tasksToCsvPrefixesThenQuotesTitleStartingWithCarriageReturn` : `\r` en tête -> `'` puis guillemets ;
- `tasksToCsvPrefixesDescriptionStartingWithFormulaCharacter` : protection aussi sur `description` ;
- `tasksToCsvPrefixesThenQuotesFormulaContainingCommaOrQuote` : `=1,2` -> `"'=1,2"`, `-"x"` -> `"'-""x"""` ;
- `tasksToCsvDoesNotPrefixFormulaCharacterNotInFirstPosition` : `a=b` -> inchangé.

`TaskServiceExportTest` (JUnit 5 + Mockito) :

- `exportCsvWithoutFilterReadsAllTasksSortedById` : `null` -> `findAllByOrderByIdAsc`, jamais la méthode filtrée ;
- `exportCsvWithCompletedTrueFiltersOnCompleted` : `true` -> `findAllByCompletedOrderByIdAsc(true)` ;
- `exportCsvWithCompletedFalseFiltersOnNotCompleted` : `false` -> `findAllByCompletedOrderByIdAsc(false)`.

`TaskExportEdgeCaseTest` (`@SpringBootTest` + MockMvc sur H2) couvre les cas limites (méthodes HTTP, en-tête `Accept`, écritures de `completed`, échappement, tailles maximales, absence de pagination), dont :

- `exportWithAcceptJsonReturns406` : `Accept: application/json` -> 406 ;
- `exportWithAcceptTextCsvReturns200` et `exportWithAcceptWildcardReturns200` : `text/csv` et `*/*` -> 200.

`TaskFindByIdRouteTest` : `GET /api/tasks/abc` -> 405 (route `GET /{id}` limitée aux entiers), `GET /api/tasks/-1` -> 404.

Non testé : le corps de la réponse 400 avec l'application réellement lancée, les écritures de `completed` autres que `true`, `false` et `abc`, et le comportement sur un grand volume de tâches.

## DELETE /api/tasks/{id}

Supprime une tâche par son identifiant.

Code : `TaskController.delete` -> `TaskService.delete` (cherche la tâche, lève `TaskNotFoundException` si elle n'existe pas, puis la supprime dans une transaction).

### Paramètre

| Nom | Où | Type | Obligatoire | Description |
|---|---|---|---|---|
| `id` | chemin | entier (`Long`) | oui | Identifiant de la tâche à supprimer |

Pas de corps de requête, pas de paramètre de requête.

### Exemple de requête

Git Bash :

```bash
curl -i -X DELETE http://localhost:8080/api/tasks/1
```

PowerShell :

```powershell
Invoke-WebRequest -Method Delete -Uri http://localhost:8080/api/tasks/1
```

Sous PowerShell 5.1 comme 7, `Invoke-WebRequest` lève une exception si le code de retour est une erreur (4xx/5xx). Pour lire le corps d'un 404 sous PowerShell 7, ajoutez `-SkipHttpErrorCheck` :

```powershell
Invoke-WebRequest -Method Delete -Uri http://localhost:8080/api/tasks/999 -SkipHttpErrorCheck
```

### Réponse 204 No Content

La tâche existait et a été supprimée. Le corps est vide.

```http
HTTP/1.1 204 No Content
```

### Réponse 404 Not Found

Aucune tâche avec cet `id`.

```http
HTTP/1.1 404 Not Found
Content-Type: application/problem+json
```

```json
{
  "type": "about:blank",
  "title": "Not Found",
  "status": 404,
  "detail": "Task not found: 999",
  "instance": "/api/tasks/999"
}
```

- `detail` vient du message de `TaskNotFoundException` (`"Task not found: " + id`).
- `GlobalExceptionHandler` ne renseigne que le statut et `detail` (`ProblemDetail.forStatusAndDetail`). `type` (`about:blank` par défaut), `title` (libellé du statut) et `instance` (chemin de la requête) sont remplis par Spring. `TaskDeleteTest.deleteUnknownIdReturns404ProblemDetail` vérifie le type de contenu, `status` et `detail` (pas `type`, `title` ni `instance`).

### Id non numérique

Exemple : `DELETE /api/tasks/abc`.

`id` est déclaré en `Long` : Spring ne peut pas convertir `abc` et lève `MethodArgumentTypeMismatchException`. Cette exception n'est pas gérée par `GlobalExceptionHandler` et la méthode du service n'est jamais appelée.

- Le code renvoyé est **400 Bad Request** (traitement par défaut de Spring MVC), vérifié par `TaskDeleteTest.deleteNonNumericIdReturns400`.
- Le format du corps n'est pas garanti et n'est vérifié par aucun test : il s'agit probablement de la réponse d'erreur par défaut de Spring Boot (`timestamp`, `status`, `error`, `path`), et non du `ProblemDetail` produit par `GlobalExceptionHandler`.

Pour voir le corps exact, lancez l'application et testez :

```bash
curl -i -X DELETE http://localhost:8080/api/tasks/abc
```
