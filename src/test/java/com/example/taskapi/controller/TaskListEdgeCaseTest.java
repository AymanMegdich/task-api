package com.example.taskapi.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.domain.Task;
import com.example.taskapi.repository.TaskRepository;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class TaskListEdgeCaseTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private TaskRepository taskRepository;

  @BeforeEach
  void setUp() {
    taskRepository.deleteAll();
  }

  private List<Task> saveTasks(int count) {
    return taskRepository.saveAll(
        IntStream.rangeClosed(1, count).mapToObj(i -> new Task("Task " + i, null)).toList());
  }

  private Task saveTask(String title, boolean completed) {
    Task task = new Task(title, null);
    task.setCompleted(completed);
    return taskRepository.save(task);
  }

  // --- page / size boundaries ---

  @Test
  void negativePageFallsBackToFirstPage() throws Exception {
    saveTasks(5);

    mockMvc
        .perform(get("/api/tasks").param("page", "-1").param("size", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].title", contains("Task 1", "Task 2")));
  }

  @Test
  void nonNumericPageFallsBackToFirstPage() throws Exception {
    saveTasks(5);

    mockMvc
        .perform(get("/api/tasks").param("page", "abc").param("size", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].title", contains("Task 1", "Task 2")));
  }

  @Test
  void sizeZeroFallsBackToDefaultSize20() throws Exception {
    saveTasks(25);

    mockMvc
        .perform(get("/api/tasks").param("size", "0"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(20)));
  }

  @Test
  void negativeSizeFallsBackToDefaultSize20() throws Exception {
    saveTasks(25);

    mockMvc
        .perform(get("/api/tasks").param("size", "-5"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(20)));
  }

  @Test
  void nonNumericSizeFallsBackToDefaultSize20() throws Exception {
    saveTasks(25);

    mockMvc
        .perform(get("/api/tasks").param("size", "abc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(20)));
  }

  @Test
  void sizeOneReturnsSingleTask() throws Exception {
    saveTasks(3);

    mockMvc
        .perform(get("/api/tasks").param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].title", contains("Task 1")));
  }

  @Test
  void sizeExactly100IsAccepted() throws Exception {
    saveTasks(105);

    mockMvc
        .perform(get("/api/tasks").param("size", "100"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(100)));
  }

  @Test
  void offsetEqualToIntegerMaxValueReturnsEmptyArray() throws Exception {
    saveTasks(1);

    mockMvc
        .perform(get("/api/tasks").param("page", "2147483647").param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));
  }

  @Test
  void pageNumberAboveIntegerRangeFallsBackToFirstPage() throws Exception {
    saveTasks(3);

    mockMvc
        .perform(get("/api/tasks").param("page", "99999999999").param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].title", contains("Task 1")));
  }

  // --- sorting ---

  @Test
  void explicitDescendingSortOnIdReversesOrder() throws Exception {
    List<Task> tasks = saveTasks(3);

    mockMvc
        .perform(get("/api/tasks").param("sort", "id,desc"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$[*].id",
                contains(
                    tasks.get(2).getId().intValue(),
                    tasks.get(1).getId().intValue(),
                    tasks.get(0).getId().intValue())));
  }

  @Test
  void descendingSortOnTitleOrdersByTitle() throws Exception {
    taskRepository.save(new Task("Banana", null));
    taskRepository.save(new Task("Cherry", null));
    taskRepository.save(new Task("Apple", null));

    mockMvc
        .perform(get("/api/tasks").param("sort", "title,desc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].title", contains("Cherry", "Banana", "Apple")));
  }

  @Test
  void descendingSortOnNonUniqueColumnKeepsIdAscendingAsTieBreaker() throws Exception {
    Task openA = saveTask("Open A", false);
    Task doneA = saveTask("Done A", true);
    Task openB = saveTask("Open B", false);
    Task doneB = saveTask("Done B", true);

    mockMvc
        .perform(get("/api/tasks").param("sort", "completed,desc"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$[*].id",
                contains(
                    doneA.getId().intValue(),
                    doneB.getId().intValue(),
                    openA.getId().intValue(),
                    openB.getId().intValue())));
  }

  @Test
  void multiColumnSortAppliesColumnsInOrder() throws Exception {
    saveTask("Beta", false);
    saveTask("Alpha", true);
    saveTask("Alpha", false);
    saveTask("Beta", true);

    mockMvc
        .perform(get("/api/tasks").param("sort", "completed,desc").param("sort", "title,asc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].title", contains("Alpha", "Beta", "Alpha", "Beta")))
        .andExpect(jsonPath("$[*].completed", contains(true, true, false, false)));
  }

  @Test
  void tieBreakerIsStableAcrossPages() throws Exception {
    List<Task> tasks =
        List.of(
            saveTask("Same", false),
            saveTask("Same", false),
            saveTask("Same", false),
            saveTask("Same", false));

    mockMvc
        .perform(get("/api/tasks").param("sort", "title").param("size", "2").param("page", "1"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$[*].id",
                contains(tasks.get(2).getId().intValue(), tasks.get(3).getId().intValue())));
  }

  @Test
  void sortOnCreatedAtIsAccepted() throws Exception {
    saveTasks(2);

    mockMvc
        .perform(get("/api/tasks").param("sort", "createdAt,asc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(2)));
  }

  @Test
  void emptySortParameterFallsBackToIdOrder() throws Exception {
    Task zebra = taskRepository.save(new Task("Zebra", null));
    Task apple = taskRepository.save(new Task("Apple", null));

    mockMvc
        .perform(get("/api/tasks").param("sort", ""))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$[*].id", contains(zebra.getId().intValue(), apple.getId().intValue())));
  }

  @Test
  void unknownSortInMultiColumnSortReturns400() throws Exception {
    mockMvc
        .perform(get("/api/tasks").param("sort", "title").param("sort", "foo"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("Unknown sort property: foo"));
  }

  // --- ProblemDetail content ---

  @Test
  void unknownSortProblemDetailNamesTheProperty() throws Exception {
    mockMvc
        .perform(get("/api/tasks").param("sort", "foo"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
        .andExpect(jsonPath("$.title").value("Bad Request"))
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.detail").value("Unknown sort property: foo"));
  }

  @Test
  void offsetOverflowProblemDetailExplainsLimit() throws Exception {
    mockMvc
        .perform(get("/api/tasks").param("page", "2147483647").param("size", "100"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
        .andExpect(jsonPath("$.title").value("Bad Request"))
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.detail").value("Page offset exceeds 2147483647"));
  }
}
