package com.example.labrecords.service;

import com.example.labrecords.domain.AuditLog;
import com.example.labrecords.domain.Instrument;
import com.example.labrecords.domain.ParsedRecord;
import com.example.labrecords.domain.ProcessingResult;
import com.example.labrecords.domain.ProcessingTask;
import com.example.labrecords.domain.ProcessingTemplate;
import com.example.labrecords.domain.RawFile;
import com.example.labrecords.domain.ReviewRecord;
import com.example.labrecords.domain.Sample;
import com.example.labrecords.domain.TemplateVersion;
import com.example.labrecords.domain.UserAccount;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class ApiMapper {
  private final JsonService jsonService;

  public ApiMapper(JsonService jsonService) {
    this.jsonService = jsonService;
  }

  public Map<String, Object> user(UserAccount user) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", user.getId());
    map.put("username", user.getUsername());
    map.put("displayName", user.getDisplayName());
    map.put("role", user.getRole());
    map.put("createdAt", user.getCreatedAt());
    return map;
  }

  public Map<String, Object> instrument(Instrument instrument) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", instrument.getId());
    map.put("code", instrument.getCode());
    map.put("name", instrument.getName());
    map.put("instrumentType", instrument.getInstrumentType());
    map.put("parserKey", instrument.getParserKey());
    map.put("status", instrument.getStatus());
    return map;
  }

  public Map<String, Object> sample(Sample sample) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", sample.getId());
    map.put("sampleCode", sample.getSampleCode());
    map.put("name", sample.getName());
    map.put("description", sample.getDescription());
    map.put("createdAt", sample.getCreatedAt());
    return map;
  }

  public Map<String, Object> rawFile(RawFile file) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", file.getId());
    map.put("instrument", instrument(file.getInstrument()));
    map.put("sample", sample(file.getSample()));
    map.put("originalName", file.getOriginalName());
    map.put("storagePath", file.getStoragePath());
    map.put("sha256", file.getSha256());
    map.put("duplicateOfFileId", file.getDuplicateOfFile() == null ? null : file.getDuplicateOfFile().getId());
    map.put("encoding", file.getEncoding());
    map.put("rowCount", file.getRowCount());
    map.put("status", file.getStatus());
    map.put("errorMessage", file.getErrorMessage());
    map.put("createdBy", file.getCreatedBy());
    map.put("createdAt", file.getCreatedAt());
    return map;
  }

  public Map<String, Object> parsedRecord(ParsedRecord record) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", record.getId());
    map.put("recordIndex", record.getRecordIndex());
    map.put("raw", jsonService.readMap(record.getRawJson()));
    map.put("normalized", jsonService.readMap(record.getNormalizedJson()));
    map.put("validation", jsonService.readMap(record.getValidationJson()));
    return map;
  }

  public Map<String, Object> template(ProcessingTemplate template) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", template.getId());
    map.put("instrument", instrument(template.getInstrument()));
    map.put("methodName", template.getMethodName());
    map.put("templateCode", template.getTemplateCode());
    map.put("currentVersion", template.getCurrentVersion() == null ? null : templateVersion(template.getCurrentVersion()));
    map.put("createdAt", template.getCreatedAt());
    return map;
  }

  public Map<String, Object> templateVersion(TemplateVersion version) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", version.getId());
    map.put("templateId", version.getProcessingTemplate().getId());
    map.put("templateCode", version.getProcessingTemplate().getTemplateCode());
    map.put("methodName", version.getProcessingTemplate().getMethodName());
    map.put("versionNo", version.getVersionNo());
    map.put("content", jsonService.readMap(version.getContentJson()));
    map.put("changeNote", version.getChangeNote());
    map.put("createdBy", version.getCreatedBy());
    map.put("createdAt", version.getCreatedAt());
    return map;
  }

  public Map<String, Object> task(ProcessingTask task) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", task.getId());
    map.put("fileId", task.getRawFile().getId());
    map.put("templateVersionId", task.getTemplateVersion().getId());
    map.put("templateVersion", templateVersion(task.getTemplateVersion()));
    map.put("parameters", jsonService.readMap(task.getParametersJson()));
    map.put("status", task.getStatus());
    map.put("createdBy", task.getCreatedBy());
    map.put("createdAt", task.getCreatedAt());
    return map;
  }

  public Map<String, Object> result(ProcessingResult result) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", result.getId());
    map.put("taskId", result.getTask().getId());
    map.put("versionNo", result.getVersionNo());
    map.put("result", jsonService.readMap(result.getResultJson()));
    map.put("status", result.getStatus());
    map.put("createdBy", result.getCreatedBy());
    map.put("createdAt", result.getCreatedAt());
    return map;
  }

  public Map<String, Object> review(ReviewRecord review) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", review.getId());
    map.put("resultId", review.getResult().getId());
    map.put("reviewer", review.getReviewer());
    map.put("decision", review.getDecision());
    map.put("comment", review.getComment());
    map.put("createdAt", review.getCreatedAt());
    return map;
  }

  public Map<String, Object> audit(AuditLog log) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("id", log.getId());
    map.put("actor", log.getActor());
    map.put("action", log.getAction());
    map.put("entityType", log.getEntityType());
    map.put("entityId", log.getEntityId());
    map.put("detail", jsonService.readMap(log.getDetailJson()));
    map.put("createdAt", log.getCreatedAt());
    return map;
  }
}
