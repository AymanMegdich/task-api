package com.example.taskapi.controller.mapper;

import com.example.taskapi.controller.dto.TaskResponse;
import com.example.taskapi.domain.Task;
import org.springframework.stereotype.Component;

@Component
public class TaskMapper {

    public TaskResponse taskToTaskResponse(Task task) {
        return new TaskResponse(
                task.getId(),
                task.getTitle(),
                task.getDescription(),
                task.isCompleted(),
                task.getCreatedAt()
        );
    }
}
