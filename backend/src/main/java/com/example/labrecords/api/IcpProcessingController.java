package com.example.labrecords.api;

import com.example.labrecords.domain.ProcessingResult;
import com.example.labrecords.dto.IcpProcessRequest;
import com.example.labrecords.repository.ProcessingResultRepository;
import com.example.labrecords.service.ApiMapper;
import com.example.labrecords.service.IcpProcessingService;
import com.example.labrecords.service.IcpReportExcelExporter;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * ICP 处理与导出端点（与既有 {@code /api/tasks} 链路隔离）。
 *
 * <ul>
 *   <li>POST /api/icp/process — 多文件 ICP 处理（1 CSV + 可选 2 PDF）</li>
 *   <li>GET  /api/icp/report/{resultId} — 获取报告（供前端展示）</li>
 *   <li>GET  /api/icp/report/{resultId}/export — 导出《原始记录表》xlsx</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/icp")
public class IcpProcessingController {

  private final IcpProcessingService processingService;
  private final ProcessingResultRepository resultRepository;
  private final IcpReportExcelExporter exporter;
  private final ApiMapper mapper;

  public IcpProcessingController(
      IcpProcessingService processingService,
      ProcessingResultRepository resultRepository,
      IcpReportExcelExporter exporter,
      ApiMapper mapper) {
    this.processingService = processingService;
    this.resultRepository = resultRepository;
    this.exporter = exporter;
    this.mapper = mapper;
  }

  @PostMapping("/process")
  public Map<String, Object> process(@RequestBody IcpProcessRequest request) {
    return processingService.process(request);
  }

  @GetMapping("/report/{resultId}")
  public Map<String, Object> getReport(@PathVariable Long resultId) {
    ProcessingResult result = resultRepository.findById(resultId)
        .orElseThrow(() -> new IllegalArgumentException("Result not found: " + resultId));
    return mapper.result(result);
  }

  @GetMapping("/report/{resultId}/export")
  public ResponseEntity<byte[]> export(@PathVariable Long resultId) throws IOException {
    ProcessingResult result = resultRepository.findById(resultId)
        .orElseThrow(() -> new IllegalArgumentException("Result not found: " + resultId));
    byte[] bytes = exporter.export(result);
    String filename = "ICP_OES_原始记录表_" + resultId + ".xlsx";
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
        .contentType(MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        .body(bytes);
  }
}
