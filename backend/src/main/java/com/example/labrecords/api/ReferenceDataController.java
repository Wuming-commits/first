package com.example.labrecords.api;

import com.example.labrecords.service.ReferenceDataService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ReferenceDataController {
  private final ReferenceDataService referenceDataService;

  public ReferenceDataController(ReferenceDataService referenceDataService) {
    this.referenceDataService = referenceDataService;
  }

  @GetMapping("/instruments")
  public List<Map<String, Object>> instruments() {
    return referenceDataService.instruments();
  }

  @GetMapping("/samples")
  public List<Map<String, Object>> samples() {
    return referenceDataService.samples();
  }

  @GetMapping("/users")
  public List<Map<String, Object>> users() {
    return referenceDataService.users();
  }
}
