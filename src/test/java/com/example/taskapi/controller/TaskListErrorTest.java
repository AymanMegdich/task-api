package com.example.taskapi.controller;

import static org.hamcrest.Matchers.contains;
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
class TaskListErrorTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private TaskRepository taskRepository;

  @BeforeEach
  void setUp() {
    taskRepository.deleteAll();
  }

  @Test
  void sortOnUnknownPropertyReturns400ProblemDetail() throws Exception {
    mockMvc
        .perform(get("/api/tasks").param("sort", "foo"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.detail").isString());
  }

  @Test
  void offsetAboveIntegerMaxValueReturns400ProblemDetail() throws Exception {
    mockMvc
        .perform(get("/api/tasks").param("page", "2147483647").param("size", "100"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.detail").isString());
  }

  @Test
  void sortOnNonUniqueColumnUsesIdAsTieBreaker() throws Exception {
    Task first = taskRepository.save(new Task("First", null));
    Task second = taskRepository.save(new Task("Second", null));
    Task third = taskRepository.save(new Task("Third", null));

    mockMvc
        .perform(get("/api/tasks").param("sort", "completed"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$[*].id",
                contains(
                    first.getId().intValue(),
                    second.getId().intValue(),
                    third.getId().intValue())));
  }
}
