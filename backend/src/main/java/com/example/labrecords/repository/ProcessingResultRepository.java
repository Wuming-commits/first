package com.example.labrecords.repository;

import com.example.labrecords.domain.ProcessingResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessingResultRepository extends JpaRepository<ProcessingResult, Long> {
  List<ProcessingResult> findByTask_IdOrderByVersionNoDesc(Long taskId);

  Optional<ProcessingResult> findTopByTask_IdOrderByVersionNoDesc(Long taskId);

  List<ProcessingResult> findAllByOrderByCreatedAtDesc();

  List<ProcessingResult> findByCreatedAtAfter(Instant since);
}
