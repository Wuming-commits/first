package com.example.labrecords.repository;

import com.example.labrecords.domain.ProcessingTask;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessingTaskRepository extends JpaRepository<ProcessingTask, Long> {
  List<ProcessingTask> findByRawFile_IdOrderByCreatedAtDesc(Long fileId);

  List<ProcessingTask> findAllByOrderByCreatedAtDesc();

  List<ProcessingTask> findByCreatedAtAfter(Instant since);
}
