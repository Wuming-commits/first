package com.example.labrecords.repository;

import com.example.labrecords.domain.ProcessingTemplate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessingTemplateRepository extends JpaRepository<ProcessingTemplate, Long> {
  List<ProcessingTemplate> findByInstrument_CodeOrderByMethodNameAscTemplateCodeAsc(String instrumentCode);

  Optional<ProcessingTemplate> findByInstrument_CodeAndMethodName(String instrumentCode, String methodName);

  List<ProcessingTemplate> findAllByOrderByCreatedAtDesc();
}
