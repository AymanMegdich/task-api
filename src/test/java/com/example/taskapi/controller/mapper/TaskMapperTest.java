package com.example.taskapi.controller.mapper;

import com.example.taskapi.controller.dto.TaskResponse;
import com.example.taskapi.domain.Task;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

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
