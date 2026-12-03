package com.example.taskapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.taskapi.controller.mapper.TaskCsvMapper;
import com.example.taskapi.controller.mapper.TaskMapper;
import com.example.taskapi.domain.Task;
import com.example.taskapi.repository.TaskRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskServiceExportTest {

  @Mock private TaskRepository taskRepository;

  @Mock private TaskMapper taskMapper;

  @Mock private TaskCsvMapper taskCsvMapper;

  private TaskService taskService;

  @BeforeEach
  void setUp() {
    taskService = new TaskService(taskRepository, taskMapper, taskCsvMapper);
  }

  @Test
  void exportCsvWithoutFilterReadsAllTasksSortedById() {
    List<Task> tasks = List.of(new Task("A", null));
    when(taskRepository.findAllByOrderByIdAsc()).thenReturn(tasks);
    when(taskCsvMapper.tasksToCsv(tasks)).thenReturn("csv");

    assertThat(taskService.exportCsv(null)).isEqualTo("csv");
    verify(taskRepository, never()).findAllByCompletedOrderByIdAsc(anyBoolean());
  }

  @Test
  void exportCsvWithCompletedTrueFiltersOnCompleted() {
    List<Task> tasks = List.of(new Task("A", null));
    when(taskRepository.findAllByCompletedOrderByIdAsc(true)).thenReturn(tasks);
    when(taskCsvMapper.tasksToCsv(tasks)).thenReturn("csv-true");

    assertThat(taskService.exportCsv(true)).isEqualTo("csv-true");
    verify(taskRepository, never()).findAllByOrderByIdAsc();
  }

  @Test
  void exportCsvWithCompletedFalseFiltersOnNotCompleted() {
    List<Task> tasks = List.of();
    when(taskRepository.findAllByCompletedOrderByIdAsc(false)).thenReturn(tasks);
    when(taskCsvMapper.tasksToCsv(tasks)).thenReturn("csv-false");

    assertThat(taskService.exportCsv(false)).isEqualTo("csv-false");
    verify(taskRepository, never()).findAllByOrderByIdAsc();
  }
}
