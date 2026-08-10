package com.example.labrecords.api;

import com.example.labrecords.dto.TemplateVersionRequest;
import com.example.labrecords.service.TemplateService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/templates")
public class TemplateController {
  private final TemplateService templateService;

  public TemplateController(TemplateService templateService) {
    this.templateService = templateService;
  }

  @GetMapping
  public List<Map<String, Object>> templates(@RequestParam(required = false) String instrumentCode) {
    return templateService.templates(instrumentCode);
  }

  @GetMapping("/{templateId}/versions")
  public List<Map<String, Object>> versions(@PathVariable Long templateId) {
    return templateService.versions(templateId);
  }

  @PreAuthorize("hasRole('ADMIN')")
  @PostMapping("/{templateId}/versions")
  public Map<String, Object> createVersion(
      @PathVariable Long templateId,
      @RequestBody TemplateVersionRequest request) {
    return templateService.createVersion(templateId, request);
  }
}
