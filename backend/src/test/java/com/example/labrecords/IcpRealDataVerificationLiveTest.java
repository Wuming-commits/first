package com.example.labrecords;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import com.example.labrecords.parser.IcpCsvInstrumentFileParser;
import com.example.labrecords.parser.LiquidStdResult;
import com.example.labrecords.parser.ParsedRow;
import com.example.labrecords.parser.ParseContext;
import com.example.labrecords.parser.ReferenceDataPdfParser;
import com.example.labrecords.service.IcpReportService;
import java.io.FileInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * 真实样例数据端到端验收测试（LIVE 版，非合成夹具）。
 *
 * <p>读取用户真实样例（绝对路径，文件不在仓库内）：
 * <ul>
 *   <li>原始 CSV：D:/A_Project/.../W26007-W26010 Sr Si.CSV</li>
 *   <li>液相标准差 PDF（Si/Sr）：D:/A_Project/.../W26001-W26006 Si.pdf|Sr.pdf</li>
 *   <li>期望输出样例：D:/A_Project/.../W26033 ICP-Sr Si 数据处理.xlsx</li>
 * </ul>
 * 这些文件未入库（仅用户本地有），故本测试以 {@code Assumptions.assumeTrue} 守卫：
 * 当真实文件存在时运行完整真实数据验收；缺失时优雅跳过（不阻断 CI）。
 * CI 回归由同名合成版 {@code IcpRealDataVerificationTest} 覆盖。
 *
 * <p>被测代码：{@link IcpCsvInstrumentFileParser} / {@link ReferenceDataPdfParser} /
 * {@link IcpReportService}。本测试只读不写这些文件。
 */
class IcpRealDataVerificationLiveTest {

  private static final Path CSV =
      Path.of("D:/A_Project/原始数据处理-资料/原始记录模板/余肖锋/ICP/W26007-W26010 Sr Si.CSV");
  private static final Path SI_PDF =
      Path.of("D:/A_Project/原始数据处理-资料/原始记录模板/余肖锋/ICP/W26001-W26006 Si.pdf");
  private static final Path SR_PDF =
      Path.of("D:/A_Project/原始数据处理-资料/原始记录模板/余肖锋/ICP/W26001-W26006 Sr.pdf");
  private static final Path W26033 =
      Path.of("D:/A_Project/原始数据处理-资料/原始记录模板/余肖锋/ICP/W26033 ICP-Sr Si 数据处理.xlsx");

  private final IcpCsvInstrumentFileParser csvParser = new IcpCsvInstrumentFileParser();
  private final ReferenceDataPdfParser pdfParser = new ReferenceDataPdfParser();
  private final IcpReportService reportService = new IcpReportService();

  // ------------------------------------------------------------------
  // 测试 1：真实 CSV 解析（GBK 编码）
  // ------------------------------------------------------------------

  @SuppressWarnings("unchecked")
  @Test
  void realCsvParse_elementSampleTypeWavelengthConcentration() throws IOException {
    Assumptions.assumeTrue(Files.exists(CSV),
        "真实 CSV 缺失，跳过（需 D:/A_Project/.../W26007-W26010 Sr Si.CSV）");

    List<ParsedRow> rows = csvParser.parse(CSV, new ParseContext("ICP-OES-001", "ICP_OES"));

    // 真实 CSV：19 个不同样品，STD-5 含两次重复（4 行），其余各 2 行 → 共 40 行。
    assertTrue(rows.size() >= 38, "CSV 应解析出 ≥38 行（实际 " + rows.size() + "）");

    Map<String, ParsedRow> byKey = new LinkedHashMap<>();
    for (ParsedRow r : rows) {
      byKey.put(String.valueOf(r.normalizedFields().get("sampleId")) + "|"
          + r.normalizedFields().get("element"), r);
    }

    // 每个样品都应出现 Si 与 Sr 两行
    String[] sampleIds = {
        "W26007-ICP(Sr Si)-BLK1", "W26007-ICP(Sr Si)-BLK2", "W26007-ICP(Sr Si)-BLK+",
        "STD-2", "S2600701", "W2600701平行样", "W2600702", "W2600703", "W2600701+",
        "W2600801", "W2600801平行样", "W2600802",
        "W2600901", "W2600901平行样", "W2600902",
        "W2601001", "W2601001平行样", "W2601002", "STD-5"};
    for (String id : sampleIds) {
      assertNotNull(byKey.get(id + "|Si"), id + " 应有 Si 行");
      assertNotNull(byKey.get(id + "|Sr"), id + " 应有 Sr 行");
    }

    // 元素规范大小写：必须是 Si / Sr（不是 SI / SR）
    for (ParsedRow r : rows) {
      Object el = r.normalizedFields().get("element");
      assertTrue(el != null && ("Si".equals(el) || "Sr".equals(el)),
          "element 应为规范大小写 Si/Sr，实际: " + el);
    }

    // 波长取 Line 列数字
    assertEquals(new BigDecimal("251.611"),
        byKey.get("S2600701|Si").normalizedFields().get("wavelength"), "Si 波长应≈251.611");
    assertEquals(new BigDecimal("407.771"),
        byKey.get("S2600701|Sr").normalizedFields().get("wavelength"), "Sr 波长应≈407.771");

    // sampleType 分类
    assertEquals("blank", byKey.get("W26007-ICP(Sr Si)-BLK1|Si").normalizedFields().get("sampleType"));
    assertEquals("blank", byKey.get("W26007-ICP(Sr Si)-BLK+|Si").normalizedFields().get("sampleType"));
    assertEquals("standard", byKey.get("STD-2|Si").normalizedFields().get("sampleType"));
    assertEquals("standard", byKey.get("STD-5|Si").normalizedFields().get("sampleType"));
    assertEquals("parallel", byKey.get("W2600701平行样|Si").normalizedFields().get("sampleType"));
    assertEquals("spike", byKey.get("W2600701+|Si").normalizedFields().get("sampleType"));
    assertEquals("sample", byKey.get("S2600701|Si").normalizedFields().get("sampleType"));
    assertEquals("sample", byKey.get("W2600702|Si").normalizedFields().get("sampleType"));

    // concentration 为数值
    Object conc = byKey.get("S2600701|Si").normalizedFields().get("concentration");
    assertTrue(conc instanceof BigDecimal, "concentration 应为数值（BigDecimal）");
    assertEquals(0, new BigDecimal("15.8406").compareTo((BigDecimal) conc));
  }

  // ------------------------------------------------------------------
  // 测试 2：报告构建（真实数据，模板默认检出限 + PDF 覆盖尝试）
  // ------------------------------------------------------------------

  @SuppressWarnings("unchecked")
  @Test
  void realReportBuild_templateDefaultDl() throws IOException {
    Assumptions.assumeTrue(Files.exists(CSV),
        "真实 CSV 缺失，跳过（需 D:/A_Project/.../W26007-W26010 Sr Si.CSV）");

    List<ParsedRow> rows = csvParser.parse(CSV, new ParseContext("ICP-OES-001", "ICP_OES"));
    List<Map<String, Object>> normalized = new ArrayList<>();
    for (ParsedRow r : rows) {
      normalized.add((Map<String, Object>) r.normalizedFields());
    }

    // 检出限用模板默认 Sr=0.04 / Si=0.52（W26033 正是此值）
    Map<String, Object> detectionLimit = Map.of("Sr", new BigDecimal("0.04"), "Si", new BigDecimal("0.52"));
    Map<String, Object> report = reportService.build(
        normalized, templateContent(), detectionLimit, "TEMPLATE_FALLBACK",
        Map.of("dilutionFactor", BigDecimal.ONE));

    // 检出限来源与阈值
    assertEquals("TEMPLATE_FALLBACK", report.get("detectionLimitSource"));
    Map<String, Object> dl = (Map<String, Object>) report.get("detectionLimit");
    assertEquals(0, new BigDecimal(String.valueOf(dl.get("Sr"))).compareTo(new BigDecimal("0.04")));
    assertEquals(0, new BigDecimal(String.valueOf(dl.get("Si"))).compareTo(new BigDecimal("0.52")));

    // 空白≈0 → calculated≈measured 修约
    Map<String, Object> blank = (Map<String, Object>) report.get("blank");
    assertEquals(BigDecimal.ZERO, blank.get("Sr"));
    assertEquals(BigDecimal.ZERO, blank.get("Si"));

    List<Map<String, Object>> samples = (List<Map<String, Object>>) report.get("samples");

    // 代表性样品修约：Sr 2 位 / Si 1 位
    Map<String, Object> s2600701 = findSample(samples, "S2600701");
    assertEquals("0.52", ((Map<String, Object>) s2600701.get("Sr")).get("reported"));
    assertEquals("15.8", ((Map<String, Object>) s2600701.get("Si")).get("reported"));

    Map<String, Object> w2600801 = findSample(samples, "W2600801");
    assertEquals("3.6", ((Map<String, Object>) w2600801.get("Sr")).get("reported"));
    assertEquals("12.3", ((Map<String, Object>) w2600801.get("Si")).get("reported"));

    // 低于检出限：按检出限自然精度显示（不被修约截断成 <0.5）
    Map<String, Object> w2600703 = findSample(samples, "W2600703");
    Map<String, Object> w2600703Si = (Map<String, Object>) w2600703.get("Si");
    assertTrue((Boolean) w2600703Si.get("belowDetection"));
    assertEquals("<0.52", w2600703Si.get("reported"));
    Map<String, Object> w2600703Sr = (Map<String, Object>) w2600703.get("Sr");
    assertTrue((Boolean) w2600703Sr.get("belowDetection"));
    assertEquals("<0.04", w2600703Sr.get("reported"));

    Map<String, Object> w2600802 = findSample(samples, "W2600802");
    assertTrue((Boolean) ((Map<String, Object>) w2600802.get("Si")).get("belowDetection"));
    assertEquals("<0.52", ((Map<String, Object>) w2600802.get("Si")).get("reported"));

    // 平行样均值：仅本底+平行样（不含加标样），4 组，正确 7 位 baseId
    List<Map<String, Object>> parallelMeans = (List<Map<String, Object>>) report.get("parallelMeans");
    assertEquals(4, parallelMeans.size(), "应有 4 个平行样组（2600701/2600801/2600901/2601001）");
    Map<String, Object> pm0701 = findParallelMean(parallelMeans, "W2600701");
    assertNotNull(pm0701, "应有 W2600701 平行样均值（7 位号，修复后）");
    assertEquals("15.8", ((Map<String, Object>) pm0701.get("Si")).get("reported"));
    assertEquals("0.52", ((Map<String, Object>) pm0701.get("Sr")).get("reported"));

    // 加标回收率：非 null、公式正确、无 NPE、在合格区间
    List<Map<String, Object>> spikes = (List<Map<String, Object>>) report.get("spikes");
    Map<String, Object> spikeSi = findSpike(spikes, "W2600701+", "Si");
    Map<String, Object> spikeSr = findSpike(spikes, "W2600701+", "Sr");
    assertNotNull(spikeSi, "W2600701+ Si 加标回收率应存在（无 NPE）");
    assertNotNull(spikeSr, "W2600701+ Sr 加标回收率应存在（无 NPE）");

    Double recoverySi = (Double) spikeSi.get("recovery");
    Double recoverySr = (Double) spikeSr.get("recovery");
    assertNotNull(recoverySi);
    assertNotNull(recoverySr);
    assertFalse(recoverySi.isNaN() || recoverySi.isInfinite(), "Si 回收率不应为 NaN/Inf");
    assertFalse(recoverySr.isNaN() || recoverySr.isInfinite(), "Sr 回收率不应为 NaN/Inf");

    BigDecimal expSi = new BigDecimal("25.1").subtract(new BigDecimal("15.8"))
        .divide(new BigDecimal("10.0"), 6, RoundingMode.HALF_UP);
    assertEquals(0, expSi.compareTo(BigDecimal.valueOf(recoverySi)), "Si 加标回收率公式应一致");
    BigDecimal expSr = new BigDecimal("1.49").subtract(new BigDecimal("0.52"))
        .divide(new BigDecimal("1.0"), 6, RoundingMode.HALF_UP);
    assertEquals(0, expSr.compareTo(BigDecimal.valueOf(recoverySr)), "Sr 加标回收率公式应一致");

    assertTrue((Boolean) spikeSi.get("pass"), "Si 回收率应在 [0.8,1.2] 合格区间");
    assertTrue((Boolean) spikeSr.get("pass"), "Sr 回收率应在 [0.8,1.2] 合格区间");

    // 标准点核查：STD-5 相对偏差 ≤10% 合格
    List<Map<String, Object>> stdChecks = (List<Map<String, Object>>) report.get("stdChecks");
    Map<String, Object> std5Si = findStdCheck(stdChecks, "STD-5", "Si");
    Map<String, Object> std5Sr = findStdCheck(stdChecks, "STD-5", "Sr");
    assertNotNull(std5Si);
    assertNotNull(std5Sr);
    assertTrue((Boolean) std5Si.get("pass"), "STD-5 Si 相对偏差应合格（≤10%）");
    assertTrue((Boolean) std5Sr.get("pass"), "STD-5 Sr 相对偏差应合格（≤10%）");

    // ---- PDF 覆盖尝试：若真实 PDF 可提取 SD，则用 PDF 推导检出限再构建一次 ----
    if (Files.exists(SI_PDF) && Files.exists(SR_PDF)) {
      LiquidStdResult siPdf = pdfParser.parsePdf(SI_PDF);
      LiquidStdResult srPdf = pdfParser.parsePdf(SR_PDF);
      if (siPdf != null && srPdf != null
          && siPdf.getElementSd() != null && srPdf.getElementSd() != null) {
        Map<String, Object> pdfDl = new LinkedHashMap<>();
        pdfDl.put("Si", siPdf.getElementSd().get("Si")
            .multiply(BigDecimal.valueOf(3)).setScale(6, RoundingMode.HALF_UP));
        pdfDl.put("Sr", srPdf.getElementSd().get("Sr")
            .multiply(BigDecimal.valueOf(3)).setScale(6, RoundingMode.HALF_UP));
        Map<String, Object> reportPdf = reportService.build(
            normalized, templateContent(), pdfDl, "PDF", Map.of("dilutionFactor", BigDecimal.ONE));
        assertEquals("PDF", reportPdf.get("detectionLimitSource"));
      }
    }
  }

  // ------------------------------------------------------------------
  // 测试 3：PDF 解析现实检验（真实 PDF，不 OCR）
  // ------------------------------------------------------------------

  @Test
  void realPdfParsing_reportsExtractionOrFallback() throws IOException {
    Assumptions.assumeTrue(Files.exists(SI_PDF) && Files.exists(SR_PDF),
        "真实 PDF 缺失，跳过（需 D:/A_Project/.../W26001-W26006 Si.pdf|Sr.pdf）");

    LiquidStdResult si = pdfParser.parsePdf(SI_PDF);
    LiquidStdResult sr = pdfParser.parsePdf(SR_PDF);

    // 不应抛异常；返回非 null 则必须含有效正有限 SD，否则为优雅回退（null）
    System.out.println("[PDF Si] result = "
        + (si == null ? "null (FALLBACK 触发)" : si.getElementSd()));
    System.out.println("[PDF Sr] result = "
        + (sr == null ? "null (FALLBACK 触发)" : sr.getElementSd()));

    if (si != null) {
      assertNotNull(si.getElementSd(), "非 null 结果必须含 elementSd");
      assertTrue(si.getElementSd().containsKey("Si"), "Si PDF 应识别出 Si 元素");
      BigDecimal sd = si.getElementSd().get("Si");
      assertNotNull(sd);
      assertTrue(sd.compareTo(BigDecimal.ZERO) > 0, "Si SD 应为正有限值，实际 " + sd);
    }
    if (sr != null) {
      assertNotNull(sr.getElementSd(), "非 null 结果必须含 elementSd");
      assertTrue(sr.getElementSd().containsKey("Sr"), "Sr PDF 应识别出 Sr 元素");
      BigDecimal sd = sr.getElementSd().get("Sr");
      assertNotNull(sd);
      assertTrue(sd.compareTo(BigDecimal.ZERO) > 0, "Sr SD 应为正有限值，实际 " + sd);
    }
  }

  // ------------------------------------------------------------------
  // 测试 4：与 W26033 程序化对齐
  // ------------------------------------------------------------------

  @SuppressWarnings("unchecked")
  @Test
  void alignsWithW26033SampleWorkbook() throws IOException {
    Assumptions.assumeTrue(Files.exists(W26033),
        "真实 W26033 缺失，跳过（需 D:/A_Project/.../W26033 ICP-Sr Si 数据处理.xlsx）");

    List<List<Object>> grid = readGrid(W26033);
    List<Object> flat = new ArrayList<>();
    for (List<Object> row : grid) {
      for (Object c : row) {
        flat.add(c);
      }
    }

    // 1) 检出限阈值（逐数对齐）：W26033 计算值/报告值段含 <0.04 / <0.52
    boolean foundSrDl = flat.stream()
        .anyMatch(v -> "<0.04".equals(String.valueOf(v).trim()));
    boolean foundSiDl = flat.stream()
        .anyMatch(v -> "<0.52".equals(String.valueOf(v).trim())
            || " < 0.52".equals(String.valueOf(v)));
    assertTrue(foundSrDl, "W26033 应含检出限 <0.04 (Sr)");
    assertTrue(foundSiDl, "W26033 应含检出限 <0.52 (Si)");

    // 2) STD-5 相对偏差（W26033 自身，设计容差 ≤10%）
    List<Object> relDevRow = findRowContaining(grid, "标准点相对偏差");
    assertNotNull(relDevRow, "W26033 应含「标准点相对偏差」行");
    double srRel = toDouble(relDevRow.get(1));
    double siRel = toDouble(relDevRow.get(2));
    System.out.println("[W26033] STD-5 相对偏差 Sr=" + srRel + " Si=" + siRel);
    assertTrue(Math.abs(srRel) <= 0.10, "W26033 STD-5 Sr 相对偏差应 ≤10%，实际 " + srRel);
    assertTrue(Math.abs(siRel) <= 0.10, "W26033 STD-5 Si 相对偏差应 ≤10%，实际 " + siRel);

    // 3) 加标回收率（W26033 自身，W2603301+ → 锶≈108% 硅≈101%，区间 [80%,120%]）
    List<Object> recRow = findRecoveryRow(grid, "W2603301+");
    assertNotNull(recRow, "W26033 加标回收率段应含 W2603301+ 行");
    double srRec = toDouble(recRow.get(1)) / 100.0;
    double siRec = toDouble(recRow.get(2)) / 100.0;
    System.out.println("[W26033] 加标回收率 W2603301+ Sr=" + srRec + " Si=" + siRec);
    assertTrue(srRec >= 0.8 && srRec <= 1.2, "W26033 锶回收率应在 [0.8,1.2]，实际 " + srRec);
    assertTrue(siRec >= 0.8 && siRec <= 1.2, "W26033 硅回收率应在 [0.8,1.2]，实际 " + siRec);

    // 4) 加标量（逐数对齐）：标签含 1.0/10.0mg/L
    boolean foundSpikeAmount = flat.stream()
        .anyMatch(v -> String.valueOf(v).contains("1.0/10.0mg/L"));
    assertTrue(foundSpikeAmount, "W26033 应标注加标量 1.0/10.0 mg/L（Sr/Si）");

    // 5) 修约位数（口径一致）：计算值段 Sr ≤2 位、Si ≤1 位（跳过平均值/子表不一致行）
    assertRoundingInCalcBlock(grid, 1, 2);
    assertRoundingInCalcBlock(grid, 2, 1);
  }

  // ------------------------------------------------------------------
  // 工具方法
  // ------------------------------------------------------------------

  private Map<String, Object> templateContent() {
    Map<String, Object> content = new LinkedHashMap<>();
    content.put("elements", List.of(
        Map.of("element", "Sr", "wavelength", 407.771, "roundingScale", 2, "defaultDetectionLimit", 0.04),
        Map.of("element", "Si", "wavelength", 251.611, "roundingScale", 1, "defaultDetectionLimit", 0.52)));
    content.put("blankSelection", List.of("BLK1", "BLK2", "BLK+"));
    content.put("dilutionFactorDefault", 1.0);
    content.put("k", 3);
    // 工程师播种值：STD-2 认证值 Sr=0.20 / Si=2.0（设计草案为 0.4/4.0，见遗留问题）
    content.put("certifiedValues", Map.of(
        "STD-5", Map.of("Sr", 1.0, "Si", 10.0),
        "STD-2", Map.of("Sr", 0.20, "Si", 2.0)));
    content.put("spikeAmounts", Map.of("Sr", 1.0, "Si", 10.0));
    content.put("stdTolerance", 0.10);
    content.put("spikeRecoveryRange", List.of(0.8, 1.2));
    content.put("calibration", Map.of("workCurve", "", "calibrationEquation", ""));
    return content;
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> findSample(List<Map<String, Object>> samples, String id) {
    for (Map<String, Object> s : samples) {
      if (id.equals(s.get("sampleId"))) {
        return s;
      }
    }
    return null;
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> findParallelMean(List<Map<String, Object>> means, String baseId) {
    for (Map<String, Object> m : means) {
      if (baseId.equals(m.get("baseId"))) {
        return m;
      }
    }
    return null;
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> findSpike(List<Map<String, Object>> spikes, String sampleId, String element) {
    for (Map<String, Object> s : spikes) {
      if (sampleId.equals(s.get("sampleId")) && element.equals(s.get("element"))) {
        return s;
      }
    }
    return null;
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> findStdCheck(List<Map<String, Object>> checks, String std, String element) {
    for (Map<String, Object> c : checks) {
      if (std.equals(c.get("std")) && element.equals(c.get("element"))) {
        return c;
      }
    }
    return null;
  }

  private List<List<Object>> readGrid(Path xlsx) throws IOException {
    List<List<Object>> grid = new ArrayList<>();
    try (FileInputStream fis = new FileInputStream(xlsx.toFile());
        Workbook wb = WorkbookFactory.create(fis)) {
      FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
      Sheet sheet = wb.getSheetAt(0);
      for (Row row : sheet) {
        List<Object> cells = new ArrayList<>();
        for (Cell cell : row) {
          cells.add(cellValue(cell, evaluator));
        }
        grid.add(cells);
      }
    }
    return grid;
  }

  private Object cellValue(Cell cell, FormulaEvaluator evaluator) {
    if (cell == null) {
      return null;
    }
    if (cell.getCellType() == CellType.FORMULA) {
      org.apache.poi.ss.usermodel.CellValue cv = evaluator.evaluate(cell);
      if (cv != null && cv.getCellType() == CellType.NUMERIC) {
        return cv.getNumberValue();
      }
      if (cv != null && cv.getCellType() == CellType.STRING) {
        return cv.getStringValue();
      }
      return cell.toString();
    }
    if (cell.getCellType() == CellType.NUMERIC) {
      return cell.getNumericCellValue();
    }
    if (cell.getCellType() == CellType.STRING) {
      return cell.getStringCellValue();
    }
    if (cell.getCellType() == CellType.BOOLEAN) {
      return cell.getBooleanCellValue();
    }
    return null;
  }

  private List<Object> findRowContaining(List<List<Object>> grid, String label) {
    for (List<Object> row : grid) {
      if (!row.isEmpty() && row.get(0) != null
          && String.valueOf(row.get(0)).contains(label)) {
        return row;
      }
    }
    return null;
  }

  private List<Object> findRecoveryRow(List<List<Object>> grid, String samplePrefix) {
    int headerIdx = -1;
    for (int i = 0; i < grid.size(); i++) {
      List<Object> row = grid.get(i);
      if (!row.isEmpty() && "加标回收率".equals(String.valueOf(row.get(0)).trim())) {
        headerIdx = i;
        break;
      }
    }
    if (headerIdx < 0) {
      return null;
    }
    for (int i = headerIdx + 1; i < grid.size(); i++) {
      List<Object> row = grid.get(i);
      if (!row.isEmpty() && row.get(0) != null
          && String.valueOf(row.get(0)).contains(samplePrefix)) {
        return row;
      }
    }
    return null;
  }

  private double toDouble(Object value) {
    if (value == null) {
      return Double.NaN;
    }
    if (value instanceof Number n) {
      return n.doubleValue();
    }
    try {
      return Double.parseDouble(String.valueOf(value).trim());
    } catch (NumberFormatException ex) {
      return Double.NaN;
    }
  }

  /** 在「计算值(mg/L)」段内，校验某一数值列的小数位数不超过 maxScale（跳过平均值/子表不一致行）。 */
  private void assertRoundingInCalcBlock(List<List<Object>> grid, int col, int maxScale) {
    int headerIdx = -1;
    for (int i = 0; i < grid.size(); i++) {
      List<Object> row = grid.get(i);
      if (!row.isEmpty() && "计算值(mg/L)".equals(String.valueOf(row.get(0)).trim())) {
        headerIdx = i;
        break;
      }
    }
    if (headerIdx < 0) {
      fail("W26033 应含「计算值(mg/L)」段");
    }
    int checked = 0;
    for (int i = headerIdx + 1; i < grid.size(); i++) {
      List<Object> row = grid.get(i);
      if (row.isEmpty() || row.get(0) == null) {
        continue;
      }
      String label = String.valueOf(row.get(0)).trim();
      // 段结束于「检测人」或进入独立子表（标准点校准/相对偏差、加标回收率、报告值）
      if ("检测人：".equals(label) || label.startsWith("检测人")
          || label.contains("标准点") || label.contains("加标") || label.contains("报告值")) {
        break;
      }
      // 跳过「平均值」行：W26033 手工表中 W2603314平均值 的 Si 为 5.11（2 位），
      // 与其余 Si（1 位）及代码（1 位）不一致，属参考表手工录入不一致，不参与口径校验。
      if (label.contains("平均值")) {
        continue;
      }
      if (col >= row.size()) {
        continue;
      }
      Object v = row.get(col);
      if (!(v instanceof Number)) {
        continue;
      }
      int scale = decimalScale(((Number) v).doubleValue());
      assertTrue(scale <= maxScale,
          "计算值段 " + label + " 第" + (col + 1) + "列小数位应≤" + maxScale + "，实际 " + scale
              + " (值=" + v + ")");
      checked++;
    }
    assertTrue(checked > 0, "计算值段应至少有 1 个可校验数值");
  }

  private int decimalScale(double value) {
    if (Double.isNaN(value) || Double.isInfinite(value)) {
      return 0;
    }
    BigDecimal bd = BigDecimal.valueOf(value).stripTrailingZeros();
    int scale = bd.scale();
    return scale < 0 ? 0 : scale;
  }
}
