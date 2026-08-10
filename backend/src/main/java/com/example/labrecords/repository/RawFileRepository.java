package com.example.labrecords.repository;

import com.example.labrecords.domain.RawFile;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RawFileRepository extends JpaRepository<RawFile, Long> {
  Optional<RawFile> findTopBySha256OrderByCreatedAtAsc(String sha256);

  List<RawFile> findAllByOrderByCreatedAtDesc();

  List<RawFile> findByCreatedAtAfter(Instant since);
}
