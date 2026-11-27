package com.example.taskapi.repository;

import com.example.taskapi.domain.Task;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TaskRepository extends JpaRepository<Task, Long> {

    /**
     * Paginated query returning a List: applies LIMIT/OFFSET and ORDER BY
     * without the extra COUNT query that a Page return type would trigger.
     */
    List<Task> findAllBy(Pageable pageable);
}
