package com.example.labrecords.api;

import com.example.labrecords.service.TraceService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/trace")
public class TraceController {
  private final TraceService traceService;

  public TraceController(TraceService traceService) {
    this.traceService = traceService;
  }

  @GetMapping("/results/{resultId}")
  public Map<String, Object> resultTrace(@PathVariable Long resultId) {
    return traceService.resultTrace(resultId);
  }

  @GetMapping("/files/{fileId}")
  public Map<String, Object> fileTrace(@PathVariable Long fileId) {
    return traceService.fileTrace(fileId);
  }
}
