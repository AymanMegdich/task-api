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
