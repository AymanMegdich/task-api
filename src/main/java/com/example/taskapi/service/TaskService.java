package com.example.taskapi.service;

import com.example.taskapi.controller.dto.TaskResponse;
import com.example.taskapi.controller.mapper.TaskMapper;
import com.example.taskapi.domain.Task;
import com.example.taskapi.repository.TaskRepository;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TaskService {

  private final TaskRepository taskRepository;
  private final TaskMapper taskMapper;

  public TaskService(TaskRepository taskRepository, TaskMapper taskMapper) {
    this.taskRepository = taskRepository;
    this.taskMapper = taskMapper;
  }

  public List<TaskResponse> findAll(Pageable pageable) {
    if (pageable.getOffset() > Integer.MAX_VALUE) {
      throw new InvalidPageRequestException("Page offset exceeds " + Integer.MAX_VALUE);
    }
    return taskRepository.findAllBy(withIdTieBreaker(pageable)).stream()
        .map(taskMapper::taskToTaskResponse)
        .toList();
  }

  /** Adds id ascending as a secondary sort so that ties on non-unique columns stay stable. */
  private Pageable withIdTieBreaker(Pageable pageable) {
    Sort sort = pageable.getSort();
    if (sort.getOrderFor("id") != null) {
      return pageable;
    }
    return PageRequest.of(
        pageable.getPageNumber(), pageable.getPageSize(), sort.and(Sort.by("id").ascending()));
  }

  public TaskResponse findById(Long id) {
    return taskMapper.taskToTaskResponse(getTask(id));
  }

  @Transactional
  public TaskResponse create(Task task) {
    Task saved = taskRepository.save(new Task(task.getTitle(), task.getDescription()));
    return taskMapper.taskToTaskResponse(saved);
  }

  @Transactional
  public TaskResponse update(Long id, Task changes) {
    Task task = getTask(id);
    task.setTitle(changes.getTitle());
    task.setDescription(changes.getDescription());
    task.setCompleted(changes.isCompleted());
    return taskMapper.taskToTaskResponse(task);
  }

  @Transactional
  public void delete(Long id) {
    taskRepository.delete(getTask(id));
  }

  private Task getTask(Long id) {
    return taskRepository.findById(id).orElseThrow(() -> new TaskNotFoundException(id));
  }
}
