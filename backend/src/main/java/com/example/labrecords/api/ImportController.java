package com.example.labrecords.api;

import com.example.labrecords.service.ImportService;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class ImportController {
  private final ImportService importService;

  public ImportController(ImportService importService) {
    this.importService = importService;
  }

  @PostMapping(value = "/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public Map<String, Object> importFile(
      @RequestParam("file") MultipartFile file,
      @RequestParam String instrumentCode,
      @RequestParam String sampleCode,
      @RequestParam(defaultValue = "UV_VIS") String methodName,
      @RequestParam(defaultValue = "tester") String operator) {
    return importService.importRawFile(file, instrumentCode, sampleCode, methodName, operator);
  }

  @GetMapping("/files")
  public List<Map<String, Object>> files() {
    return importService.files();
  }

  @GetMapping("/files/{fileId}")
  public Map<String, Object> file(@PathVariable Long fileId) {
    return importService.fileWithRecords(fileId);
  }
}
