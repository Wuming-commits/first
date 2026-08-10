package com.example.labrecords.service;

import com.example.labrecords.domain.ParsedRecord;
import com.example.labrecords.domain.ProcessingResult;
import com.example.labrecords.domain.ProcessingTask;
import com.example.labrecords.domain.ProcessingTemplate;
import com.example.labrecords.domain.RawFile;
import com.example.labrecords.domain.TemplateVersion;
import com.example.labrecords.dto.ProcessRequest;
import com.example.labrecords.repository.ParsedRecordRepository;
import com.example.labrecords.repository.ProcessingResultRepository;
import com.example.labrecords.repository.ProcessingTaskRepository;
import com.example.labrecords.repository.ProcessingTemplateRepository;
import com.example.labrecords.repository.RawFileRepository;
import com.example.labrecords.repository.TemplateVersionRepository;
import com.example.labrecords.security.SecurityContextHelper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProcessingService {
  private final RawFileRepository rawFileRepository;
  private final ParsedRecordRepository parsedRecordRepository;
  private final ProcessingTemplateRepository templateRepository;
  private final TemplateVersionRepository templateVersionRepository;
  private final ProcessingTaskRepository taskRepository;
  private final ProcessingResultRepository resultRepository;
  private final TemplateProcessor templateProcessor;
  private final JsonService jsonService;
  private final ApiMapper mapper;
  private final AuditService auditService;

  public ProcessingService(
      RawFileRepository rawFileRepository,
      ParsedRecordRepository parsedRecordRepository,
      ProcessingTemplateRepository templateRepository,
      TemplateVersionRepository templateVersionRepository,
      ProcessingTaskRepository taskRepository,
      ProcessingResultRepository resultRepository,
      TemplateProcessor templateProcessor,
      JsonService jsonService,
      ApiMapper mapper,
      AuditService auditService) {
    this.rawFileRepository = rawFileRepository;
    this.parsedRecordRepository = parsedRecordRepository;
    this.templateRepository = templateRepository;
    this.templateVersionRepository = templateVersionRepository;
    this.taskRepository = taskRepository;
    this.resultRepository = resultRepository;
    this.templateProcessor = templateProcessor;
    this.jsonService = jsonService;
    this.mapper = mapper;
    this.auditService = auditService;
  }

  @Transactional
  public Map<String, Object> process(ProcessRequest request) {
    RawFile file = rawFileRepository.findById(request.fileId())
        .orElseThrow(() -> new IllegalArgumentException("File not found: " + request.fileId()));
    TemplateVersion templateVersion = resolveTemplateVersion(request, file);
    String actor = SecurityContextHelper.currentUsername();
    Map<String, Object> parameters = request.parameters() == null ? new LinkedHashMap<>() : request.parameters();

    ProcessingTask task = new ProcessingTask();
    task.setRawFile(file);
    task.setTemplateVersion(templateVersion);
    task.setParametersJson(jsonService.write(parameters));
    task.setStatus("PROCESSING");
    task.setCreatedBy(actor);
    ProcessingTask savedTask = taskRepository.save(task);

    List<Map<String, Object>> normalizedRows = parsedRecordRepository.findByRawFile_IdOrderByRecordIndexAsc(file.getId())
        .stream()
        .map(ParsedRecord::getNormalizedJson)
        .map(jsonService::readMap)
        .toList();
    if (normalizedRows.isEmpty()) {
      savedTask.setStatus("FAILED");
      throw new IllegalStateException("No parsed records found for file " + file.getId());
    }

    Map<String, Object> resultPayload = templateProcessor.process(
        normalizedRows, jsonService.readMap(templateVersion.getContentJson()), parameters);
    resultPayload.put("fileId", file.getId());
    resultPayload.put("templateVersionId", templateVersion.getId());
    resultPayload.put("taskId", savedTask.getId());

    ProcessingResult result = new ProcessingResult();
    result.setTask(savedTask);
    result.setVersionNo(1);
    result.setResultJson(jsonService.write(resultPayload));
    result.setStatus("PENDING_REVIEW");
    result.setCreatedBy(actor);
    ProcessingResult savedResult = resultRepository.save(result);
    savedTask.setStatus("RESULT_GENERATED");

    auditService.record(actor, "RESULT_GENERATED", "processingResult", savedResult.getId(),
        Map.of("taskId", savedTask.getId(), "fileId", file.getId(), "templateVersionId", templateVersion.getId()));

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("task", mapper.task(savedTask));
    response.put("result", mapper.result(savedResult));
    return response;
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> tasks() {
    return taskRepository.findAllByOrderByCreatedAtDesc().stream().map(mapper::task).toList();
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> results() {
    return resultRepository.findAllByOrderByCreatedAtDesc().stream().map(mapper::result).toList();
  }

  private TemplateVersion resolveTemplateVersion(ProcessRequest request, RawFile file) {
    if (request.templateVersionId() != null) {
      return templateVersionRepository.findById(request.templateVersionId())
          .orElseThrow(() -> new IllegalArgumentException("Template version not found: " + request.templateVersionId()));
    }
    String methodName = request.methodName() == null || request.methodName().isBlank() ? "UV_VIS" : request.methodName();
    ProcessingTemplate template = templateRepository
        .findByInstrument_CodeAndMethodName(file.getInstrument().getCode(), methodName)
        .orElseThrow(() -> new IllegalArgumentException("No template for instrument "
            + file.getInstrument().getCode() + " and method " + methodName));
    if (template.getCurrentVersion() == null) {
      throw new IllegalStateException("Template has no current version: " + template.getId());
    }
    return template.getCurrentVersion();
  }
}
