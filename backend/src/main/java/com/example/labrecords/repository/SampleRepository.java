package com.example.labrecords.repository;

import com.example.labrecords.domain.Sample;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SampleRepository extends JpaRepository<Sample, Long> {
  Optional<Sample> findBySampleCode(String sampleCode);
}
