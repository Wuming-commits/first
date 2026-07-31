package com.example.labrecords.repository;

import com.example.labrecords.domain.ReviewRecord;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRecordRepository extends JpaRepository<ReviewRecord, Long> {
  List<ReviewRecord> findByResult_IdOrderByCreatedAtDesc(Long resultId);
}
