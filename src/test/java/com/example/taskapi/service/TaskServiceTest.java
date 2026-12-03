package com.example.taskapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.taskapi.controller.mapper.TaskCsvMapper;
import com.example.taskapi.controller.mapper.TaskMapper;
import com.example.taskapi.repository.TaskRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

  @Mock private TaskRepository taskRepository;

  @Mock private TaskMapper taskMapper;

  @Mock private TaskCsvMapper taskCsvMapper;

  @InjectMocks private TaskService taskService;

  private Pageable findAllAndCapturePageable(Pageable requested) {
    when(taskRepository.findAllBy(any())).thenReturn(List.of());
    taskService.findAll(requested);
    ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
    verify(taskRepository).findAllBy(captor.capture());
    return captor.getValue();
  }

  @Test
  void findAllAddsIdAscendingAsSecondarySortOnNonUniqueColumn() {
    Pageable used =
        findAllAndCapturePageable(PageRequest.of(1, 5, Sort.by(Sort.Direction.DESC, "title")));

    assertThat(used.getPageNumber()).isEqualTo(1);
    assertThat(used.getPageSize()).isEqualTo(5);
    assertThat(used.getSort()).containsExactly(Sort.Order.desc("title"), Sort.Order.asc("id"));
  }

  @Test
  void findAllKeepsSortWhenIdAlreadyPresent() {
    Pageable used =
        findAllAndCapturePageable(
            PageRequest.of(0, 20, Sort.by(Sort.Order.desc("id"), Sort.Order.asc("completed"))));

    assertThat(used.getSort()).containsExactly(Sort.Order.desc("id"), Sort.Order.asc("completed"));
  }

  @Test
  void findAllAddsIdAscendingWhenUnsorted() {
    Pageable used = findAllAndCapturePageable(PageRequest.of(0, 20));

    assertThat(used.getSort()).containsExactly(Sort.Order.asc("id"));
  }

  @Test
  void findAllRejectsOffsetAboveIntegerMaxValue() {
    Pageable tooFar = PageRequest.of(Integer.MAX_VALUE, 100);

    assertThatThrownBy(() -> taskService.findAll(tooFar))
        .isInstanceOf(InvalidPageRequestException.class);
    verify(taskRepository, never()).findAllBy(any());
  }
}
