package com.example.labrecords.repository;

import com.example.labrecords.domain.ParsedRecord;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParsedRecordRepository extends JpaRepository<ParsedRecord, Long> {
  List<ParsedRecord> findByRawFile_IdOrderByRecordIndexAsc(Long fileId);

  List<ParsedRecord> findByCreatedAtAfter(Instant since);
}
