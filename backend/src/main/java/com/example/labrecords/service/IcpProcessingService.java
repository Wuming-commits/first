package com.example.labrecords.service;

import com.example.labrecords.domain.ProcessingResult;
import com.example.labrecords.domain.ProcessingTask;
import com.example.labrecords.domain.ProcessingTemplate;
import com.example.labrecords.domain.RawFile;
import com.example.labrecords.domain.TemplateVersion;
import com.example.labrecords.dto.IcpProcessRequest;
import com.example.labrecords.parser.ReferenceDataPdfParser;
import com.example.labrecords.repository.ParsedRecordRepository;
import com.example.labrecords.repository.ProcessingResultRepository;
import com.example.labrecords.repository.ProcessingTaskRepository;
import com.example.labrecords.repository.ProcessingTemplateRepository;
import com.example.labrecords.repository.RawFileRepository;
import com.example.labrecords.repository.TemplateVersionRepository;
import com.example.labrecords.security.SecurityContextHelper;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ICP 处理编排服务：解析 CSV → 解析/回退检出限 → 构建报告 → 落库 → 审计。
 *
 * <p>完全独立于既有 {@code ProcessingService.process}（单文件 UV_VIS 链路），通过
 * {@code parserKey="icp_csv"}、{@code methodName="ICP_OES"}、路由 {@code /api/icp/**} 隔离。
 */
@Service
public class IcpProcessingService {

  private static final List<String> ELEMENTS = List.of("Sr", "Si");

  private final RawFileRepository rawFileRepository;
  private final ParsedRecordRepository parsedRecordRepository;
  private final ProcessingTemplateRepository templateRepository;
  private final TemplateVersionRepository templateVersionRepository;
  private final ProcessingTaskRepository taskRepository;
  private final ProcessingResultRepository resultRepository;
  private final ReferenceDataPdfParser referenceDataPdfParser;
  private final IcpReportService icpReportService;
  private final JsonService jsonService;
  private final ApiMapper mapper;
  private final AuditService auditService;

  public IcpProcessingService(
      RawFileRepository rawFileRepository,
      ParsedRecordRepository parsedRecordRepository,
      ProcessingTemplateRepository templateRepository,
      TemplateVersionRepository templateVersionRepository,
      ProcessingTaskRepository taskRepository,
      ProcessingResultRepository resultRepository,
      ReferenceDataPdfParser referenceDataPdfParser,
      IcpReportService icpReportService,
      JsonService jsonService,
      ApiMapper mapper,
      AuditService auditService) {
    this.rawFileRepository = rawFileRepository;
    this.parsedRecordRepository = parsedRecordRepository;
    this.templateRepository = templateRepository;
    this.templateVersionRepository = templateVersionRepository;
    this.taskRepository = taskRepository;
    this.resultRepository = resultRepository;
    this.referenceDataPdfParser = referenceDataPdfParser;
    this.icpReportService = icpReportService;
    this.jsonService = jsonService;
    this.mapper = mapper;
    this.auditService = auditService;
  }

  @Transactional
  public Map<String, Object> process(IcpProcessRequest request) {
    Long csvFileId = request.csvFileId();
    if (csvFileId == null) {
      throw new IllegalArgumentException("csvFileId is required");
    }
    RawFile file = rawFileRepository.findById(csvFileId)
        .orElseThrow(() -> new IllegalArgumentException("File not found: " + csvFileId));

    List<Map<String, Object>> rows = parsedRecordRepository
        .findByRawFile_IdOrderByRecordIndexAsc(csvFileId)
        .stream()
        .map(record -> jsonService.readMap(record.getNormalizedJson()))
        .toList();
    if (rows.isEmpty()) {
      throw new IllegalStateException("No parsed records found for file " + csvFileId);
    }

    ProcessingTemplate template = templateRepository
        .findByInstrument_CodeAndMethodName(file.getInstrument().getCode(), "ICP_OES")
        .orElseThrow(() -> new IllegalArgumentException(
            "No ICP_OES template for instrument " + file.getInstrument().getCode()));
    TemplateVersion templateVersion = template.getCurrentVersion();
    if (templateVersion == null) {
      throw new IllegalStateException("Template has no current version: " + template.getId());
    }
    Map<String, Object> templateContent = jsonService.readMap(templateVersion.getContentJson());

    String actor = SecurityContextHelper.currentUsername();
    Map<String, Object> parameters = request.parameters() == null ? new LinkedHashMap<>() : request.parameters();

    DetectionLimitResult limitResult = resolveDetectionLimit(request, parameters, templateContent);
    Map<String, Object> detectionLimit = limitResult.detectionLimit();
    String detectionLimitSource = limitResult.source();

    Map<String, Object> reportParameters = new LinkedHashMap<>(parameters);
    reportParameters.putIfAbsent("instrumentCode", file.getInstrument().getCode());

    Map<String, Object> report = icpReportService.build(
        rows, templateContent, detectionLimit, detectionLimitSource, reportParameters);

    ProcessingTask task = new ProcessingTask();
    task.setRawFile(file);
    task.setTemplateVersion(templateVersion);
    task.setParametersJson(jsonService.write(parameters));
    task.setStatus("RESULT_GENERATED");
    task.setCreatedBy(actor);
    ProcessingTask savedTask = taskRepository.save(task);

    ProcessingResult result = new ProcessingResult();
    result.setTask(savedTask);
    result.setVersionNo(1);
    result.setResultJson(jsonService.write(report));
    result.setStatus("PENDING_REVIEW");
    result.setCreatedBy(actor);
    ProcessingResult savedResult = resultRepository.save(result);

    savedTask.setStatus("RESULT_GENERATED");
    auditService.record(actor, "RESULT_GENERATED", "processingResult", savedResult.getId(),
        Map.of("taskId", savedTask.getId(), "fileId", file.getId(),
            "templateVersionId", templateVersion.getId(),
            "detectionLimitSource", detectionLimitSource));

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("task", mapper.task(savedTask));
    response.put("result", mapper.result(savedResult));
    return response;
  }

  /** 检出限解析结果（检出限映射 + 实际来源）。 */
  private record DetectionLimitResult(Map<String, Object> detectionLimit, String source) {
  }

  /** 检出限解析优先级：请求参数 &gt; PDF(k×SD) &gt; 模板默认。 */
  private DetectionLimitResult resolveDetectionLimit(
      IcpProcessRequest request, Map<String, Object> parameters, Map<String, Object> templateContent) {
    Map<String, Object> dl = new LinkedHashMap<>();
    for (String element : ELEMENTS) {
      dl.put(element, defaultDetectionLimit(templateContent, element));
    }
    BigDecimal k = toBigDecimal(templateContent.get("k"), 3);
    boolean pdfUsed = false;
    if (request.pdfFileIds() != null) {
      for (Long pdfFileId : request.pdfFileIds()) {
        if (pdfFileId == null) {
          continue;
        }
        Optional<RawFile> pdfRaw = rawFileRepository.findById(pdfFileId);
        if (pdfRaw.isEmpty()) {
          continue;
        }
        var parsed = referenceDataPdfParser.parsePdf(Path.of(pdfRaw.get().getStoragePath()));
        if (parsed == null || parsed.getElementSd() == null) {
          continue;
        }
        for (Map.Entry<String, BigDecimal> entry : parsed.getElementSd().entrySet()) {
          BigDecimal derived = entry.getValue().multiply(k).setScale(6, java.math.RoundingMode.HALF_UP);
          dl.put(entry.getKey(), derived);
          pdfUsed = true;
        }
      }
    }
    boolean paramUsed = false;
    Object detParamObj = parameters.get("detectionLimit");
    if (detParamObj instanceof Map<?, ?> detParam) {
      @SuppressWarnings("unchecked")
      Map<String, Object> detMap = (Map<String, Object>) detParam;
      for (String element : ELEMENTS) {
        BigDecimal value = toBigDecimal(detMap.get(element));
        if (value != null) {
          dl.put(element, value);
          paramUsed = true;
        }
      }
    }
    String source = paramUsed ? "PARAMETER" : (pdfUsed ? "PDF" : "TEMPLATE_FALLBACK");
    return new DetectionLimitResult(dl, source);
  }

  private BigDecimal defaultDetectionLimit(Map<String, Object> templateContent, String element) {
    Object elementsObj = templateContent.get("elements");
    if (elementsObj instanceof List<?> list) {
      for (Object o : list) {
        if (o instanceof Map<?, ?> m) {
          @SuppressWarnings("unchecked")
          Map<String, Object> map = (Map<String, Object>) m;
          if (element.equals(String.valueOf(map.get("element")))) {
            BigDecimal d = toBigDecimal(map.get("defaultDetectionLimit"));
            if (d != null) {
              return d;
            }
          }
        }
      }
    }
    return "Sr".equals(element) ? new BigDecimal("0.04") : new BigDecimal("0.52");
  }

  private BigDecimal toBigDecimal(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof BigDecimal bigDecimal) {
      return bigDecimal;
    }
    if (value instanceof Number number) {
      return new BigDecimal(number.toString());
    }
    if (value instanceof String s && !s.isBlank()) {
      try {
        return new BigDecimal(s.trim());
      } catch (NumberFormatException ex) {
        return null;
      }
    }
    return null;
  }

  private BigDecimal toBigDecimal(Object value, double fallback) {
    BigDecimal result = toBigDecimal(value);
    return result != null ? result : BigDecimal.valueOf(fallback);
  }
}
