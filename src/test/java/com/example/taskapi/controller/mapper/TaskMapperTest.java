package com.example.taskapi.controller.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.taskapi.controller.dto.TaskResponse;
import com.example.taskapi.domain.Task;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class TaskMapperTest {

  private final TaskMapper taskMapper = new TaskMapper();

  @Test
  void taskToTaskResponseCopiesAllFields() {
    Instant createdAt = Instant.parse("2026-01-01T10:00:00Z");
    Task task = new Task("A", "desc");
    task.setCompleted(true);
    ReflectionTestUtils.setField(task, "id", 1L);
    ReflectionTestUtils.setField(task, "createdAt", createdAt);

    TaskResponse response = taskMapper.taskToTaskResponse(task);

    assertThat(response).isEqualTo(new TaskResponse(1L, "A", "desc", true, createdAt));
  }
}
