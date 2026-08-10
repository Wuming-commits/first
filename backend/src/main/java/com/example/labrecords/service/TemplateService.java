package com.example.labrecords.service;

import com.example.labrecords.domain.ProcessingTemplate;
import com.example.labrecords.domain.TemplateVersion;
import com.example.labrecords.dto.TemplateVersionRequest;
import com.example.labrecords.repository.ProcessingTemplateRepository;
import com.example.labrecords.repository.TemplateVersionRepository;
import com.example.labrecords.security.SecurityContextHelper;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TemplateService {
  private final ProcessingTemplateRepository templateRepository;
  private final TemplateVersionRepository templateVersionRepository;
  private final ApiMapper mapper;
  private final JsonService jsonService;
  private final AuditService auditService;

  public TemplateService(
      ProcessingTemplateRepository templateRepository,
      TemplateVersionRepository templateVersionRepository,
      ApiMapper mapper,
      JsonService jsonService,
      AuditService auditService) {
    this.templateRepository = templateRepository;
    this.templateVersionRepository = templateVersionRepository;
    this.mapper = mapper;
    this.jsonService = jsonService;
    this.auditService = auditService;
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> templates(String instrumentCode) {
    List<ProcessingTemplate> templates = instrumentCode == null || instrumentCode.isBlank()
        ? templateRepository.findAllByOrderByCreatedAtDesc()
        : templateRepository.findByInstrument_CodeOrderByMethodNameAscTemplateCodeAsc(instrumentCode);
    return templates.stream().map(mapper::template).toList();
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> versions(Long templateId) {
    return templateVersionRepository.findByProcessingTemplate_IdOrderByVersionNoDesc(templateId)
        .stream()
        .map(mapper::templateVersion)
        .toList();
  }

  @Transactional
  public Map<String, Object> createVersion(Long templateId, TemplateVersionRequest request) {
    ProcessingTemplate template = templateRepository.findById(templateId)
        .orElseThrow(() -> new IllegalArgumentException("Template not found: " + templateId));
    String contentJson = request.contentJson();
    jsonService.readMap(contentJson);

    int nextVersion = templateVersionRepository.findTopByProcessingTemplate_IdOrderByVersionNoDesc(templateId)
        .map(version -> version.getVersionNo() + 1)
        .orElse(1);

    TemplateVersion version = new TemplateVersion();
    version.setProcessingTemplate(template);
    version.setVersionNo(nextVersion);
    version.setContentJson(contentJson);
    version.setChangeNote(request.changeNote());
    version.setCreatedBy(SecurityContextHelper.currentUsername());
    TemplateVersion saved = templateVersionRepository.save(version);

    template.setCurrentVersion(saved);
    templateRepository.save(template);

    auditService.record(saved.getCreatedBy(), "TEMPLATE_VERSION_CREATED", "templateVersion", saved.getId(),
        Map.of("templateId", templateId, "versionNo", saved.getVersionNo()));
    return mapper.templateVersion(saved);
  }
}
