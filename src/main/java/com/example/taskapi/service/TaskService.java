package com.example.taskapi.service;

import com.example.taskapi.controller.dto.TaskResponse;
import com.example.taskapi.controller.mapper.TaskMapper;
import com.example.taskapi.domain.Task;
import com.example.taskapi.repository.TaskRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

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
        return taskRepository.findAllBy(pageable).stream()
                .map(taskMapper::taskToTaskResponse)
                .toList();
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
        return taskRepository.findById(id)
                .orElseThrow(() -> new TaskNotFoundException(id));
    }
}
