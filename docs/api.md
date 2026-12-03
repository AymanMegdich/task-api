# API task-api

## Introduction

- URL de base : `http://localhost:8080` (port par défaut, `server.port` n'est pas redéfini dans `application.properties`).
- Toutes les routes sont sous `/api/tasks` (`TaskController`).
- Les erreurs gérées par `GlobalExceptionHandler` sont renvoyées au format `ProblemDetail` (RFC 9457), avec le type de contenu `application/problem+json` :
  - tâche introuvable (`TaskNotFoundException`) : 404, `detail` = `Task not found: <id>` ;
  - corps invalide (`MethodArgumentNotValidException`) : 400, `detail` = `Validation failed`, plus une propriété `errors` (objet `champ -> message`, un message par champ).

Les autres erreurs (par exemple une conversion de paramètre impossible) ne passent pas par `GlobalExceptionHandler` : voir le cas « id non numérique » plus bas.

## Liste des endpoints

| Méthode | Route | Succès | Documentation |
|---|---|---|---|
| `GET` | `/api/tasks` | 200 | à détailler |
| `GET` | `/api/tasks/{id}` | 200 | à détailler |
| `POST` | `/api/tasks` | 201 (+ en-tête `Location`) | à détailler |
| `PUT` | `/api/tasks/{id}` | 200 | à détailler |
| `DELETE` | `/api/tasks/{id}` | 204 | [ci-dessous](#delete-apitasksid) |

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
