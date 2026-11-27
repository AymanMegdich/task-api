# task-api

API REST de gestion de tâches. Java 21, Spring Boot 4.2.0 (Hibernate 7, Jackson 3, Jakarta EE), Maven (wrapper `./mvnw`, ou `.\mvnw.cmd` sous Windows).

Boot 4 découpe les modules différemment de Boot 3 : starter web `spring-boot-starter-webmvc`, console H2 via `spring-boot-h2console`, annotations de test MockMvc dans `org.springframework.boot.webmvc.test.autoconfigure`.

## Commandes

- Lancer l'app : `./mvnw spring-boot:run` (port 8080, H2 en mémoire, aucun profil)
- Tous les tests : `./mvnw test`
- Un seul test : `./mvnw test -Dtest=TaskControllerTest`
- Build complet : `./mvnw clean verify`
- Console H2 : http://localhost:8080/h2-console (JDBC URL `jdbc:h2:mem:taskdb`, user `sa`, mot de passe vide)

Toujours lancer `./mvnw test` avant de dire qu'une tâche est terminée.

## Architecture

Packages sous `com.example.taskapi` :

- `controller/` : endpoints REST, aucune logique métier, + `GlobalExceptionHandler` (`@RestControllerAdvice`)
- `controller/dto/` : objets d'entrée/sortie de l'API (records Java, ex. `TaskResponse`)
- `controller/mapper/` : emplacement prévu des mappers (`@Component`) entre entité JPA et DTO, appelés depuis le service (aucun pour l'instant)
- `service/` : logique métier, transactions (`@Transactional` ici seulement), exceptions métier (`TaskNotFoundException`)
- `repository/` : interfaces Spring Data JPA
- `domain/` : entités JPA (`Task`)

Flux : Controller -> Service -> Repository. Un controller n'appelle jamais un repository.

Base : H2 en mémoire uniquement (données perdues à chaque redémarrage). Schéma généré par Hibernate (`spring.jpa.hibernate.ddl-auto=update`), pas d'outil de migration.

## Conventions

- Injection par constructeur uniquement (pas de `@Autowired` sur les champs)
- Les controllers reçoivent et renvoient des DTO, jamais des entités
- Validation des entrées avec `jakarta.validation` (`@Valid`, `@NotBlank`...)
- Routes au pluriel et en minuscules : `/api/tasks`, `/api/tasks/{id}`
- Codes HTTP : 201 à la création, 204 à la suppression, 404 si introuvable
- Noms de classes en anglais, suffixés : `TaskController`, `TaskService`, `TaskRepository`
- Pas de Lombok : records pour les DTO, getters/setters explicites pour les entités
- Le mapping ne se fait qu'au niveau de la couche service.
- On utilise le décorateur @Component au niveau des mappers pour les injecter après dans les endroits dont on aura besoin
- Nom des méthodes de mapper : `<source>To<Destination>`, objet source puis objet destination séparés par `To` (ex. `taskToTaskResponse`)
- Messages de commit : `CLD-NNN: <description>` — `NNN` est un numéro à 3 chiffres incrémenté depuis le dernier commit (voir `git log`), la description résume fidèlement le changement en **15 caractères max**. Exemple : `CLD-002: Paginate tasks`
- Dans les records DTO, préférer les types objets (`Boolean`) pour les champs optionnels : Jackson 3 rejette (400) un primitif absent du JSON.

## Tests

- Unitaires des services : JUnit 5 + Mockito, dans `src/test/java/.../service/`
- Controllers : `@WebMvcTest` + `MockMvc`
- Intégration : `@SpringBootTest` sur H2 (ex. `TaskControllerTest`)
- Tout nouvel endpoint vient avec au moins un test de controller
- S'assurer que tous les tests fonctionnent lorsque tu fini le développement de la tâche.

## Pièges connus

- Si un outil de migration (Flyway/Liquibase) est ajouté : ne jamais modifier une migration existante, en créer une nouvelle
- Ne jamais lire ni modifier `.env` ou les fichiers de secrets
- Ne pas changer `spring.jpa.hibernate.ddl-auto` sans le signaler
- Ne pas ajouter de dépendance Maven sans le signaler
- Ne change pas un code existant sans le demander
- Toujours tu doit suivre la démarche TDD
- Avec curl depuis Git Bash, envoyer le JSON accentué via `--data-binary @fichier.json` (UTF-8) : `-d` inline avec des caractères non ASCII donne un 400
