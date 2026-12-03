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
class TaskListTest {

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

  @Test
  void emptyDatabaseReturns200WithEmptyArray() throws Exception {
    mockMvc
        .perform(get("/api/tasks"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith("application/json"))
        .andExpect(content().json("[]"));
  }

  @Test
  void listReturnsTaskFields() throws Exception {
    Task saved = taskRepository.save(new Task("Write tests", "Cover GET /api/tasks"));

    mockMvc
        .perform(get("/api/tasks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id").value(saved.getId()))
        .andExpect(jsonPath("$[0].title").value("Write tests"))
        .andExpect(jsonPath("$[0].description").value("Cover GET /api/tasks"))
        .andExpect(jsonPath("$[0].completed").value(false))
        .andExpect(jsonPath("$[0].createdAt").isString());
  }

  @Test
  void listIsSortedByIdNotByTitle() throws Exception {
    Task zebra = taskRepository.save(new Task("Zebra", null));
    Task apple = taskRepository.save(new Task("Apple", null));
    Task mango = taskRepository.save(new Task("Mango", null));

    mockMvc
        .perform(get("/api/tasks"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$[*].id",
                contains(
                    zebra.getId().intValue(), apple.getId().intValue(), mango.getId().intValue())));
  }

  @Test
  void defaultPageSizeIs20() throws Exception {
    saveTasks(25);

    mockMvc
        .perform(get("/api/tasks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(20)));
  }

  @Test
  void defaultSizeSecondPageReturnsRemainingTasks() throws Exception {
    saveTasks(25);

    mockMvc
        .perform(get("/api/tasks").param("page", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(5)))
        .andExpect(jsonPath("$[0].title").value("Task 21"));
  }

  @Test
  void requestedSizeAndPageSelectExpectedSlice() throws Exception {
    saveTasks(10);

    mockMvc
        .perform(get("/api/tasks").param("page", "2").param("size", "3"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].title", contains("Task 7", "Task 8", "Task 9")));
  }

  @Test
  void sizeAbove100IsCappedTo100() throws Exception {
    saveTasks(105);

    mockMvc
        .perform(get("/api/tasks").param("size", "500"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(100)));
  }

  @Test
  void pageBeyondEndReturnsEmptyArray() throws Exception {
    saveTasks(3);

    mockMvc
        .perform(get("/api/tasks").param("page", "1"))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));
  }
}
