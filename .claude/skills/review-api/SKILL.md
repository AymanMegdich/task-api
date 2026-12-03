---
name: review-api
description: Vérifie qu'un ou plusieurs endpoints REST du projet task-api ont une validation des entrées, des codes HTTP cohérents et au moins un test. À utiliser quand l'utilisateur demande de revoir, auditer ou vérifier un endpoint, un controller ou une route (ex. "review-api POST /api/tasks", "vérifie TaskController").
argument-hint: "[route ou controller, ex. POST /api/tasks ou TaskController — vide = tous les endpoints]"
allowed-tools: Read, Grep, Glob, Bash(./mvnw test*)
---

# review-api

Revue **en lecture seule** des endpoints REST. Ne modifie aucun fichier : tu rapportes, l'utilisateur décide des corrections.

Cible : `$ARGUMENTS`. Si vide, revois tous les endpoints de `src/main/java/com/example/taskapi/controller/`.

## 1. Inventaire

1. Trouve les controllers (`@RestController`) et liste chaque endpoint : méthode HTTP, route complète (`@RequestMapping` de classe + mapping de méthode), paramètres (`@RequestBody`, `@PathVariable`, `@RequestParam`, `Pageable`), type de retour.
2. Lis aussi `GlobalExceptionHandler` (`@RestControllerAdvice`) et les exceptions métier du package `service/` : ils déterminent les codes d'erreur réellement renvoyés.

## 2. Validation des entrées

Pour chaque endpoint :

- [ ] Tout `@RequestBody` est annoté `@Valid` (ou `@Validated`).
- [ ] Le type reçu est un **DTO** (record dans `controller/dto/`), pas une entité JPA de `domain/` (convention CLAUDE.md).
- [ ] Les champs du DTO portent des contraintes `jakarta.validation` adaptées (`@NotBlank`, `@Size`, `@NotNull`, `@Positive`...), cohérentes avec les contraintes de l'entité (`@Column(length=...)`, `nullable = false`).
- [ ] Champs optionnels du DTO en type objet (`Boolean`, `Integer`) et non primitif : Jackson 3 renvoie 400 si un primitif est absent du JSON.
- [ ] `@PathVariable` / `@RequestParam` : type adapté (`Long` pour un id) ; contraintes si nécessaire (ex. taille de page bornée).
- [ ] `MethodArgumentNotValidException` est gérée et renvoie un 400 avec un corps exploitable.

## 3. Codes HTTP

Attendus (conventions CLAUDE.md) :

| Cas | Code attendu |
|---|---|
| GET réussi | 200 |
| POST création | 201 + en-tête `Location` |
| PUT réussi | 200 |
| DELETE réussi | 204 (`@ResponseStatus(HttpStatus.NO_CONTENT)`) |
| Ressource introuvable | 404 (`TaskNotFoundException` → handler) |
| Entrée invalide / JSON illisible | 400 |

Vérifie aussi :
- [ ] Routes au pluriel et en minuscules (`/api/tasks`, `/api/tasks/{id}`).
- [ ] Aucune exception non gérée qui produirait un 500 sur un cas prévisible.
- [ ] Le controller n'appelle jamais un repository et ne contient pas de logique métier (flux Controller → Service → Repository).

## 4. Tests

Cherche dans `src/test/java/` les tests qui couvrent chaque endpoint (`mockMvc.perform(get|post|put|delete("/api/..."))`).

- [ ] Au moins un test de controller par endpoint (`@WebMvcTest` + `MockMvc`, ou `@SpringBootTest` + `@AutoConfigureMockMvc`).
- [ ] Le cas nominal vérifie le code HTTP attendu (`status().isCreated()`, `isNoContent()`...).
- [ ] Les cas d'erreur sont testés : 400 sur entrée invalide, 404 sur id inconnu.
- [ ] Lance `./mvnw test` et rapporte le résultat (nombre de tests, échecs).

## 5. Rapport

Réponds en français, avec un tableau par endpoint :

| Endpoint | Validation | Codes HTTP | Tests | Verdict |
|---|---|---|---|---|
| `POST /api/tasks` | ⚠️ entité reçue au lieu d'un DTO | ✅ 201 + Location | ❌ aucun test | À corriger |

Puis, pour chaque problème : fichier et ligne (`chemin:ligne`), règle non respectée, correction proposée (sans l'appliquer). Termine par le résultat de `./mvnw test`.

Si tout est conforme pour un endpoint, dis-le simplement, sans inventer de problème.
