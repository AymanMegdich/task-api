package com.example.taskapi.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.domain.Task;
import com.example.taskapi.repository.TaskRepository;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Edge cases of GET /api/tasks/export not covered by {@link TaskExportTest}. */
@SpringBootTest
@AutoConfigureMockMvc
class TaskExportEdgeCaseTest {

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

  // --- HTTP method / content negotiation ---

  @Test
  void postOnExportReturns405WithAllowHeaderContainingGet() throws Exception {
    mockMvc
        .perform(post("/api/tasks/export"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(header().string("Allow", containsString("GET")));
  }

  @Test
  void putOnExportIsRoutedToUpdateAndFailsIdConversionWith400() throws Exception {
    // PUT /{id} matches "/export": "export" cannot be converted to Long.
    mockMvc
        .perform(
            put("/api/tasks/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"title": "x"}
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(
            result ->
                assertThat(result.getResolvedException())
                    .isInstanceOf(MethodArgumentTypeMismatchException.class));
  }

  @Test
  void deleteOnExportIsRoutedToDeleteAndFailsIdConversionWith400() throws Exception {
    mockMvc
        .perform(delete("/api/tasks/export"))
        .andExpect(status().isBadRequest())
        .andExpect(
            result ->
                assertThat(result.getResolvedException())
                    .isInstanceOf(MethodArgumentTypeMismatchException.class));
  }

  @Test
  void exportWithAcceptTextCsvReturns200() throws Exception {
    mockMvc
        .perform(get("/api/tasks/export").accept("text/csv"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith("text/csv"));
  }

  @Test
  void exportWithAcceptWildcardReturns200() throws Exception {
    mockMvc
        .perform(get("/api/tasks/export").accept(MediaType.ALL))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith("text/csv"));
  }

  @Test
  void exportWithAcceptJsonReturns406() throws Exception {
    mockMvc
        .perform(get("/api/tasks/export").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotAcceptable());
  }

  // --- completed parameter ---

  @Test
  void exportWithEmptyCompletedReturnsAllTasks() throws Exception {
    Task done = saveTask("Done", "d", true);
    Task todo = saveTask("Todo", "t", false);

    String body = exportBody("completed", "");

    assertThat(body).isEqualTo(HEADER + line(done, "Done", "d") + line(todo, "Todo", "t"));
  }

  @Test
  void exportWithUppercaseCompletedTrueFiltersCompletedTasks() throws Exception {
    Task done = saveTask("Done", "d", true);
    saveTask("Todo", "t", false);

    String body = exportBody("completed", "TRUE");

    assertThat(body).isEqualTo(HEADER + line(done, "Done", "d"));
  }

  @Test
  void exportWithCompletedZeroFiltersPendingTasks() throws Exception {
    saveTask("Done", "d", true);
    Task todo = saveTask("Todo", "t", false);

    String body = exportBody("completed", "0");

    assertThat(body).isEqualTo(HEADER + line(todo, "Todo", "t"));
  }

  @Test
  void exportIgnoresUnknownQueryParameters() throws Exception {
    Task task = saveTask("Task", "d", false);

    String body = exportBody("page", "5", "size", "1", "sort", "title,desc");

    assertThat(body).isEqualTo(HEADER + line(task, "Task", "d"));
  }

  // --- CSV escaping ---

  @Test
  void exportQuotesFieldMadeOfSingleQuote() throws Exception {
    Task task = saveTask("\"", null, false);

    String body = exportBody();

    assertThat(body).isEqualTo(HEADER + line(task, "\"\"\"\"", ""));
  }

  @Test
  void exportKeepsLeadingAndTrailingSpacesUnquoted() throws Exception {
    Task task = saveTask("  padded title  ", " desc ", false);

    String body = exportBody();

    assertThat(body).isEqualTo(HEADER + line(task, "  padded title  ", " desc "));
  }

  @Test
  void exportWritesEmptyDescriptionAsEmptyField() throws Exception {
    Task task = saveTask("Empty desc", "", false);

    String body = exportBody();

    assertThat(body).isEqualTo(HEADER + line(task, "Empty desc", ""));
  }

  @Test
  void exportQuotesFieldContainingCarriageReturnLineFeed() throws Exception {
    Task task = saveTask("T", "l1\r\nl2", false);

    String body = exportBody();

    assertThat(body).isEqualTo(HEADER + line(task, "T", "\"l1\r\nl2\""));
  }

  @Test
  void exportNeutralizesFormulaLikeFields() throws Exception {
    // CSV-injection neutralisation: a leading apostrophe stops spreadsheet evaluation.
    Task task = saveTask("=1+1", "@cmd", false);

    String body = exportBody();

    assertThat(body).isEqualTo(HEADER + line(task, "'=1+1", "'@cmd"));
  }

  // --- sizes / volume ---

  @Test
  void exportWritesTitleOfMaximumLengthInFull() throws Exception {
    String title = "a".repeat(100);
    Task task = saveTask(title, null, false);

    String body = exportBody();

    assertThat(body).isEqualTo(HEADER + line(task, title, ""));
  }

  @Test
  void exportWritesDescriptionOfMaximumLengthWithCommasInFull() throws Exception {
    String description = "a,".repeat(500);
    Task task = saveTask("T", description, false);

    String body = exportBody();

    assertThat(body).isEqualTo(HEADER + line(task, "T", "\"" + description + "\""));
  }

  @Test
  void exportReturnsAllTasksWithoutPagination() throws Exception {
    List<Task> tasks = new ArrayList<>();
    for (int i = 1; i <= 25; i++) {
      tasks.add(saveTask("Task " + i, "d", i % 2 == 0));
    }
    StringBuilder expected = new StringBuilder(HEADER);
    tasks.forEach(t -> expected.append(line(t, t.getTitle(), "d")));

    String body = exportBody();

    assertThat(body).isEqualTo(expected.toString());
  }
}
