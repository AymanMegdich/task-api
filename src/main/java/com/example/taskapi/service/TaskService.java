package com.example.taskapi.service;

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

    public TaskService(TaskRepository taskRepository) {
        this.taskRepository = taskRepository;
    }

    public List<Task> findAll(Pageable pageable) {
        return taskRepository.findAllBy(pageable);
    }

    public Task findById(Long id) {
        return taskRepository.findById(id)
                .orElseThrow(() -> new TaskNotFoundException(id));
    }

    @Transactional
    public Task create(Task task) {
        return taskRepository.save(new Task(task.getTitle(), task.getDescription()));
    }

    @Transactional
    public Task update(Long id, Task changes) {
        Task task = findById(id);
        task.setTitle(changes.getTitle());
        task.setDescription(changes.getDescription());
        task.setCompleted(changes.isCompleted());
        return task;
    }

    @Transactional
    public void delete(Long id) {
        Task task = findById(id);
        taskRepository.delete(task);
    }
}
