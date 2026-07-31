package com.example.labrecords.service;

import com.example.labrecords.domain.ProcessingResult;
import com.example.labrecords.domain.ProcessingTask;
import com.example.labrecords.domain.RawFile;
import com.example.labrecords.repository.AuditLogRepository;
import com.example.labrecords.repository.ParsedRecordRepository;
import com.example.labrecords.repository.ProcessingResultRepository;
import com.example.labrecords.repository.ProcessingTaskRepository;
import com.example.labrecords.repository.RawFileRepository;
import com.example.labrecords.repository.ReviewRecordRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TraceService {
  private final RawFileRepository rawFileRepository;
  private final ParsedRecordRepository parsedRecordRepository;
  private final ProcessingTaskRepository taskRepository;
  private final ProcessingResultRepository resultRepository;
  private final ReviewRecordRepository reviewRecordRepository;
  private final AuditLogRepository auditLogRepository;
  private final ApiMapper mapper;

  public TraceService(
      RawFileRepository rawFileRepository,
      ParsedRecordRepository parsedRecordRepository,
      ProcessingTaskRepository taskRepository,
      ProcessingResultRepository resultRepository,
      ReviewRecordRepository reviewRecordRepository,
      AuditLogRepository auditLogRepository,
      ApiMapper mapper) {
    this.rawFileRepository = rawFileRepository;
    this.parsedRecordRepository = parsedRecordRepository;
    this.taskRepository = taskRepository;
    this.resultRepository = resultRepository;
    this.reviewRecordRepository = reviewRecordRepository;
    this.auditLogRepository = auditLogRepository;
    this.mapper = mapper;
  }

  @Transactional(readOnly = true)
  public Map<String, Object> resultTrace(Long resultId) {
    ProcessingResult result = resultRepository.findById(resultId)
        .orElseThrow(() -> new IllegalArgumentException("Result not found: " + resultId));
    ProcessingTask task = result.getTask();
    RawFile file = task.getRawFile();

    Map<String, Object> trace = new LinkedHashMap<>();
    trace.put("result", mapper.result(result));
    trace.put("task", mapper.task(task));
    trace.put("file", mapper.rawFile(file));
    trace.put("templateVersion", mapper.templateVersion(task.getTemplateVersion()));
    trace.put("parsedRecords", parsedRecordRepository.findByRawFile_IdOrderByRecordIndexAsc(file.getId())
        .stream()
        .map(mapper::parsedRecord)
        .toList());
    trace.put("reviews", reviewRecordRepository.findByResult_IdOrderByCreatedAtDesc(result.getId())
        .stream()
        .map(mapper::review)
        .toList());
    trace.put("logs", auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc("processingResult", result.getId())
        .stream()
        .map(mapper::audit)
        .toList());
    return trace;
  }

  @Transactional(readOnly = true)
  public Map<String, Object> fileTrace(Long fileId) {
    RawFile file = rawFileRepository.findById(fileId)
        .orElseThrow(() -> new IllegalArgumentException("File not found: " + fileId));
    Map<String, Object> trace = new LinkedHashMap<>();
    trace.put("file", mapper.rawFile(file));
    trace.put("parsedRecords", parsedRecordRepository.findByRawFile_IdOrderByRecordIndexAsc(fileId)
        .stream()
        .map(mapper::parsedRecord)
        .toList());
    trace.put("tasks", taskRepository.findByRawFile_IdOrderByCreatedAtDesc(fileId)
        .stream()
        .map(task -> {
          Map<String, Object> taskMap = new LinkedHashMap<>(mapper.task(task));
          taskMap.put("results", resultRepository.findByTask_IdOrderByVersionNoDesc(task.getId())
              .stream()
              .map(mapper::result)
              .toList());
          return taskMap;
        })
        .toList());
    trace.put("logs", auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc("rawFile", fileId)
        .stream()
        .map(mapper::audit)
        .toList());
    return trace;
  }
}
