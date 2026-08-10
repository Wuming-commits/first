package com.example.labrecords.api;

import com.example.labrecords.security.SecurityContextHelper;
import com.example.labrecords.service.ReferenceDataService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 参考数据源端点：仪器 / 样品 / 用户的只读查询，外加液相标准差 PDF 上传解析。
 *
 * <p>既有 GET 端点（instruments / samples / users）保持不变；
 * 新增 {@code POST /api/reference/liquid-std} 用于解析 Si / Sr 液相标准差 PDF 并推导检出限。
 */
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

  /**
   * 上传液相标准差 PDF（可多文件：Si PDF + Sr PDF），解析并推导检出限。
   *
   * @param files        上传的 PDF 文件（表单字段名 {@code files}）
   * @param instrumentId 关联仪器 ID（可选，仅用于留痕）
   * @return {@code {detectionLimit, source, details}}
   */
  @PostMapping("/reference/liquid-std")
  public Map<String, Object> uploadLiquidStd(
      @RequestParam("files") MultipartFile[] files,
      @RequestParam(value = "instrumentId", required = false) Long instrumentId) {
    return referenceDataService.uploadLiquidStd(files, instrumentId, SecurityContextHelper.currentUsername());
  }
}
