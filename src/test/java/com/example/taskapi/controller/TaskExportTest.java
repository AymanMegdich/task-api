package com.example.taskapi.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.domain.Task;
import com.example.taskapi.repository.TaskRepository;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@SpringBootTest
@AutoConfigureMockMvc
class TaskExportTest {

  private static final String HEADER = "id,title,description,completed,createdAt\n";

  @Autowired private MockMvc mockMvc;

  @Autowired private TaskRepository taskRepository;

  @BeforeEach
  void setUp() {
    taskRepository.deleteAll();
  }

  /** Saves a task and reloads it so that createdAt has the precision stored in the database. */
  private Task saveTask(String title, String description, boolean completed) {
    Task task = new Task(title, description);
    task.setCompleted(completed);
    Long id = taskRepository.save(task).getId();
    return taskRepository.findById(id).orElseThrow();
  }

  private static String line(Task task, String title, String description) {
    return task.getId()
        + ","
        + title
        + ","
        + description
        + ","
        + task.isCompleted()
        + ","
        + task.getCreatedAt()
        + "\n";
  }

  private String exportBody(String... params) throws Exception {
    var request = get("/api/tasks/export");
    for (int i = 0; i < params.length; i += 2) {
      request = request.param(params[i], params[i + 1]);
    }
    return mockMvc
        .perform(request)
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString(StandardCharsets.UTF_8);
  }

  @Test
  void exportReturns200WithCsvHeaders() throws Exception {
    mockMvc
        .perform(get("/api/tasks/export"))
        .andExpect(status().isOk())
        .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
        .andExpect(header().string("Content-Disposition", "attachment; filename=\"tasks.csv\""));
  }

  @Test
  void exportIsNotRoutedToFindById() throws Exception {
    // If /export fell into /{id}, "export" would fail Long conversion (400) instead of 200 CSV.
    mockMvc
        .perform(get("/api/tasks/export"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith("text/csv"));
  }

  @Test
  void exportOnEmptyDatabaseReturnsHeaderOnly() throws Exception {
    mockMvc
        .perform(get("/api/tasks/export"))
        .andExpect(status().isOk())
        .andExpect(content().string(HEADER));
  }

  @Test
  void exportReturnsAllTasksSortedByIdAscending() throws Exception {
    Task zebra = saveTask("Zebra", "z", true);
    Task apple = saveTask("Apple", "a", false);
    Task mango = saveTask("Mango", "m", true);

    String body = exportBody();

    assertThat(body)
        .isEqualTo(
            HEADER
                + line(zebra, "Zebra", "z")
                + line(apple, "Apple", "a")
                + line(mango, "Mango", "m"));
  }

  @Test
  void exportWithCompletedTrueReturnsOnlyCompletedTasks() throws Exception {
    Task done1 = saveTask("Done 1", "d", true);
    saveTask("Todo", "t", false);
    Task done2 = saveTask("Done 2", "d", true);

    String body = exportBody("completed", "true");

    assertThat(body).isEqualTo(HEADER + line(done1, "Done 1", "d") + line(done2, "Done 2", "d"));
  }

  @Test
  void exportWithCompletedFalseReturnsOnlyPendingTasks() throws Exception {
    saveTask("Done", "d", true);
    Task todo = saveTask("Todo", "t", false);

    String body = exportBody("completed", "false");

    assertThat(body).isEqualTo(HEADER + line(todo, "Todo", "t"));
  }

  @Test
  void exportWritesNullDescriptionAsEmptyField() throws Exception {
    Task task = saveTask("No desc", null, false);

    String body = exportBody();

    assertThat(body).isEqualTo(HEADER + line(task, "No desc", ""));
  }

  @Test
  void exportEscapesCommaQuoteAndLineBreak() throws Exception {
    Task task = saveTask("Buy milk, eggs", "He said \"hi\"\nthen left", false);

    String body = exportBody();

    assertThat(body)
        .isEqualTo(HEADER + line(task, "\"Buy milk, eggs\"", "\"He said \"\"hi\"\"\nthen left\""));
  }

  @Test
  void exportPrefixesFormulaFieldsWithApostrophe() throws Exception {
    Task task = saveTask("=HYPERLINK(\"http://x\")", "@SUM(1,2)", false);

    String body = exportBody();

    assertThat(body)
        .isEqualTo(HEADER + line(task, "\"'=HYPERLINK(\"\"http://x\"\")\"", "\"'@SUM(1,2)\""));
  }

  @Test
  void exportKeepsNonAsciiCharactersInUtf8() throws Exception {
    Task task = saveTask("Tâche été", "Créée", false);

    String body = exportBody();

    assertThat(body).isEqualTo(HEADER + line(task, "Tâche été", "Créée"));
  }

  @Test
  void exportWithInvalidCompletedReturns400() throws Exception {
    // Handled by Spring's default resolver: 400 with an empty body (no ProblemDetail).
    mockMvc
        .perform(get("/api/tasks/export").param("completed", "abc"))
        .andExpect(status().isBadRequest())
        .andExpect(
            result ->
                assertThat(result.getResolvedException())
                    .isInstanceOf(MethodArgumentTypeMismatchException.class));
  }
}
