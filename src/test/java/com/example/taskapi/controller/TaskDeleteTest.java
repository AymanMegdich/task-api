package com.example.taskapi.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.domain.Task;
import com.example.taskapi.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class TaskDeleteTest {

  private static final long UNKNOWN_ID = 999_999L;

  @Autowired private MockMvc mockMvc;

  @Autowired private TaskRepository taskRepository;

  private Task taskA;
  private Task taskB;
  private Task taskC;

  @BeforeEach
  void setUp() {
    taskRepository.deleteAll();
    taskA = taskRepository.save(new Task("A", null));
    taskB = taskRepository.save(new Task("B", null));
    taskC = taskRepository.save(new Task("C", null));
  }

  @Test
  void deleteExistingTaskReturns204WithEmptyBody() throws Exception {
    mockMvc
        .perform(delete("/api/tasks/{id}", taskB.getId()))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));
  }

  @Test
  void deleteExistingTaskRemovesItFromDatabase() throws Exception {
    mockMvc.perform(delete("/api/tasks/{id}", taskB.getId())).andExpect(status().isNoContent());

    assertThat(taskRepository.existsById(taskB.getId())).isFalse();
  }

  @Test
  void getAfterDeleteReturns404() throws Exception {
    mockMvc.perform(delete("/api/tasks/{id}", taskB.getId())).andExpect(status().isNoContent());

    mockMvc.perform(get("/api/tasks/{id}", taskB.getId())).andExpect(status().isNotFound());
  }

  @Test
  void deleteKeepsOtherTasks() throws Exception {
    mockMvc.perform(delete("/api/tasks/{id}", taskB.getId())).andExpect(status().isNoContent());

    assertThat(taskRepository.findAll())
        .extracting(Task::getId)
        .containsExactlyInAnyOrder(taskA.getId(), taskC.getId());
  }

  @Test
  void deleteUnknownIdReturns404ProblemDetail() throws Exception {
    mockMvc
        .perform(delete("/api/tasks/{id}", UNKNOWN_ID))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.detail").value("Task not found: " + UNKNOWN_ID));
  }

  @Test
  void deleteUnknownIdKeepsAllTasks() throws Exception {
    mockMvc.perform(delete("/api/tasks/{id}", UNKNOWN_ID)).andExpect(status().isNotFound());

    assertThat(taskRepository.count()).isEqualTo(3);
  }

  @Test
  void deleteNonNumericIdReturns400() throws Exception {
    mockMvc.perform(delete("/api/tasks/abc")).andExpect(status().isBadRequest());
  }
}
