package com.example.taskapi.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * GET /api/tasks/{id} only matches numeric ids, so that non-numeric paths such as /export are not
 * captured by it. A non-numeric GET still matches the path of PUT/DELETE /{id} (not restricted),
 * hence 405 rather than 404.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TaskFindByIdRouteTest {

  @Autowired private MockMvc mockMvc;

  @Test
  void nonNumericIdReturns405() throws Exception {
    mockMvc.perform(get("/api/tasks/abc")).andExpect(status().isMethodNotAllowed());
  }

  @Test
  void negativeIdReturns404() throws Exception {
    mockMvc.perform(get("/api/tasks/-1")).andExpect(status().isNotFound());
  }
}
