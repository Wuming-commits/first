package com.example.labrecords.repository;

import com.example.labrecords.domain.TemplateVersion;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TemplateVersionRepository extends JpaRepository<TemplateVersion, Long> {
  List<TemplateVersion> findByProcessingTemplate_IdOrderByVersionNoDesc(Long templateId);

  Optional<TemplateVersion> findTopByProcessingTemplate_IdOrderByVersionNoDesc(Long templateId);
}
