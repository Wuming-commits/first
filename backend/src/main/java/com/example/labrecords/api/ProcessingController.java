package com.example.labrecords.api;

import com.example.labrecords.dto.ProcessRequest;
import com.example.labrecords.service.ProcessingService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ProcessingController {
  private final ProcessingService processingService;

  public ProcessingController(ProcessingService processingService) {
    this.processingService = processingService;
  }

  @PostMapping("/tasks")
  public Map<String, Object> process(@RequestBody ProcessRequest request) {
    return processingService.process(request);
  }

  @GetMapping("/tasks")
  public List<Map<String, Object>> tasks() {
    return processingService.tasks();
  }

  @GetMapping("/results")
  public List<Map<String, Object>> results() {
    return processingService.results();
  }
}
