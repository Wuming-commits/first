package com.example.labrecords;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.labrecords.domain.ProcessingResult;
import com.example.labrecords.parser.IcpCsvInstrumentFileParser;
import com.example.labrecords.parser.LiquidStdResult;
import com.example.labrecords.parser.ParsedRow;
import com.example.labrecords.parser.ReferenceDataPdfParser;
import com.example.labrecords.service.IcpReportExcelExporter;
import com.example.labrecords.service.IcpReportService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/**
 * ICP-OES（Sr/Si）链路自测：在没有样例文件的前提下，用合成数据覆盖
 * CSV 解析 → 跨行聚合/检出限格式化 → PDF 解析回退 → xlsx 导出 全链路。
 *
 * <p>合成数据刻意贴合 W26007–W26010（CSV）与 W26001–W26006（PDF）的字段与数值结构。
 */
class IcpPipelineSelfTest {

  private static final List<String> SAMPLE_IDS = List.of(
      "W26007-ICP(Sr Si)-BLK1", "W26007-ICP(Sr Si)-BLK2", "W26007-ICP(Sr Si)-BLK+",
      "STD-2", "STD-5", "S2600701", "W2600701平行样", "W2600701+",
      "W2600801", "W2600802", "W2600901", "W2601001", "W2601002");

  private Map<String, BigDecimal> conc(String element, String id) {
    // 元素 → 样品 → 浓度(mg/L)，贴近 W26007–W26010
    Map<String, BigDecimal> table = new LinkedHashMap<>();
    if ("Si".equals(element)) {
      table.put("W26007-ICP(Sr Si)-BLK1", new BigDecimal("-0.02"));
      table.put("W26007-ICP(Sr Si)-BLK2", new BigDecimal("0.01"));
      table.put("W26007-ICP(Sr Si)-BLK+", new BigDecimal("0.52"));
      table.put("STD-2", new BigDecimal("2.0"));
      table.put("STD-5", new BigDecimal("10.05"));
      table.put("S2600701", new BigDecimal("3.4"));
      table.put("W2600701平行样", new BigDecimal("3.5"));
      table.put("W2600701+", new BigDecimal("13.4"));
      table.put("W2600801", new BigDecimal("5.1"));
      table.put("W2600802", new BigDecimal("5.3"));
      table.put("W2600901", new BigDecimal("0.3"));
      table.put("W2601001", new BigDecimal("7.2"));
      table.put("W2601002", new BigDecimal("7.4"));
    } else {
      table.put("W26007-ICP(Sr Si)-BLK1", new BigDecimal("0.001"));
      table.put("W26007-ICP(Sr Si)-BLK2", new BigDecimal("0.002"));
      table.put("W26007-ICP(Sr Si)-BLK+", new BigDecimal("0.04"));
      table.put("STD-2", new BigDecimal("0.20"));
      table.put("STD-5", new BigDecimal("1.02"));
      table.put("S2600701", new BigDecimal("0.12"));
      table.put("W2600701平行样", new BigDecimal("0.13"));
      table.put("W2600701+", new BigDecimal("1.12"));
      table.put("W2600801", new BigDecimal("0.21"));
      table.put("W2600802", new BigDecimal("0.22"));
      table.put("W2600901", new BigDecimal("0.03"));
      table.put("W2601001", new BigDecimal("0.31"));
      table.put("W2601002", new BigDecimal("0.33"));
    }
    return table;
  }

  private String buildCsv() {
    StringBuilder sb = new StringBuilder();
    sb.append("Sample ID,Line,View,Conc.,Units,Date Sample,,\n");
    Map<String, BigDecimal> si = conc("Si", "");
    Map<String, BigDecimal> sr = conc("Sr", "");
    for (String id : SAMPLE_IDS) {
      // Si 行
      sb.append(id).append(" - 1,Si 251.611 r,Radial,")
          .append(si.get(id)).append(",mg/L,29 Jan 2026 10:41:20,,\n");
      // Sr 行
      sb.append(id).append(" - 1,Sr 407.771 r,Radial,")
          .append(sr.get(id)).append(",mg/L,29 Jan 2026 10:41:20,,\n");
    }
    return sb.toString();
  }

  private Map<String, Object> templateContent() {
    Map<String, Object> content = new LinkedHashMap<>();
    content.put("elements", List.of(
        Map.of("element", "Sr", "wavelength", 407.771, "roundingScale", 2, "defaultDetectionLimit", 0.04),
        Map.of("element", "Si", "wavelength", 251.611, "roundingScale", 1, "defaultDetectionLimit", 0.52)));
    content.put("blankSelection", List.of("BLK1", "BLK2", "BLK+"));
    content.put("dilutionFactorDefault", 1.0);
    content.put("k", 3);
    content.put("certifiedValues", Map.of(
        "STD-5", Map.of("Sr", 1.0, "Si", 10.0),
        "STD-2", Map.of("Sr", 0.20, "Si", 2.0)));
    content.put("spikeAmounts", Map.of("Sr", 1.0, "Si", 10.0));
    content.put("stdTolerance", 0.10);
    content.put("spikeRecoveryRange", List.of(0.8, 1.2));
    content.put("calibration", Map.of("workCurve", "", "calibrationEquation", ""));
    return content;
  }

  private Map<String, Object> findSample(List<Map<String, Object>> samples, String id) {
    for (Map<String, Object> s : samples) {
      if (id.equals(s.get("sampleId"))) {
        return s;
      }
    }
    return null;
  }

  @Test
  void csvParserSplitsElementSampleTypeWavelengthConcentration() throws IOException {
    Path csv = Files.createTempFile("icp-", ".csv");
    Files.writeString(csv, buildCsv(), StandardCharsets.UTF_8);

    IcpCsvInstrumentFileParser parser = new IcpCsvInstrumentFileParser();
    List<ParsedRow> rows = parser.parse(csv, new com.example.labrecords.parser.ParseContext("ICP-OES-001", "ICP_OES"));

    assertEquals(SAMPLE_IDS.size() * 2, rows.size(), "应有 样品数×2 行");

    Map<String, ParsedRow> byKey = new LinkedHashMap<>();
    for (ParsedRow r : rows) {
      byKey.put(String.valueOf(r.normalizedFields().get("sampleId")) + "|"
          + r.normalizedFields().get("element"), r);
    }

    ParsedRow blk = byKey.get("W26007-ICP(Sr Si)-BLK1|Si");
    assertEquals("blank", blk.normalizedFields().get("sampleType"));
    assertEquals("Si", blk.normalizedFields().get("element"));

    ParsedRow std = byKey.get("STD-5|Sr");
    assertEquals("standard", std.normalizedFields().get("sampleType"));
    assertEquals(new BigDecimal("1.02"), blk == null ? null : std.normalizedFields().get("concentration"));

    ParsedRow parallel = byKey.get("W2600701平行样|Si");
    assertEquals("parallel", parallel.normalizedFields().get("sampleType"));

    ParsedRow spike = byKey.get("W2600701+|Sr");
    assertEquals("spike", spike.normalizedFields().get("sampleType"));

    ParsedRow sample = byKey.get("S2600701|Si");
    assertEquals("sample", sample.normalizedFields().get("sampleType"));
    assertEquals(new BigDecimal("3.4"), sample.normalizedFields().get("concentration"));
  }

  @SuppressWarnings("unchecked")
  @Test
  void reportWithTemplateDefaultDl() throws IOException {
    Path csv = Files.createTempFile("icp-", ".csv");
    Files.writeString(csv, buildCsv(), StandardCharsets.UTF_8);
    IcpCsvInstrumentFileParser parser = new IcpCsvInstrumentFileParser();
    List<ParsedRow> rows = parser.parse(csv, new com.example.labrecords.parser.ParseContext("ICP-OES-001", "ICP_OES"));

    List<Map<String, Object>> normalized = new ArrayList<>();
    for (ParsedRow r : rows) {
      normalized.add((Map<String, Object>) r.normalizedFields());
    }

    Map<String, Object> detectionLimit = Map.of("Sr", new BigDecimal("0.04"), "Si", new BigDecimal("0.52"));
    IcpReportService service = new IcpReportService();
    Map<String, Object> report = service.build(
        normalized, templateContent(), detectionLimit, "TEMPLATE_FALLBACK", Map.of("dilutionFactor", 1));

    // 空白≈0
    Map<String, Object> blank = (Map<String, Object>) report.get("blank");
    assertEquals(BigDecimal.ZERO, blank.get("Sr"));
    assertEquals(BigDecimal.ZERO, blank.get("Si"));

    List<Map<String, Object>> samples = (List<Map<String, Object>>) report.get("samples");

    // 正常样品
    Map<String, Object> s2600701 = findSample(samples, "S2600701");
    Map<String, Object> s2600701Sr = (Map<String, Object>) s2600701.get("Sr");
    assertEquals("0.12", s2600701Sr.get("reported"));
    Map<String, Object> s2600701Si = (Map<String, Object>) s2600701.get("Si");
    assertEquals("3.4", s2600701Si.get("reported"));

    // 低于检出限 → <DL 字符串
    Map<String, Object> low = findSample(samples, "W2600901");
    Map<String, Object> lowSr = (Map<String, Object>) low.get("Sr");
    Map<String, Object> lowSi = (Map<String, Object>) low.get("Si");
    assertTrue((Boolean) lowSr.get("belowDetection"));
    assertEquals("<0.04", lowSr.get("reported"));
    assertTrue((Boolean) lowSi.get("belowDetection"));
    assertEquals("<0.52", lowSi.get("reported"));

    // 平行样均值
    List<Map<String, Object>> parallelMeans = (List<Map<String, Object>>) report.get("parallelMeans");
    assertEquals(1, parallelMeans.size());
    Map<String, Object> pm = parallelMeans.get(0);
    assertEquals("W2600701", pm.get("baseId"));
    assertEquals("0.13", ((Map<String, Object>) pm.get("Sr")).get("reported"));
    assertEquals("3.5", ((Map<String, Object>) pm.get("Si")).get("reported"));

    // 标准点核查
    List<Map<String, Object>> stdChecks = (List<Map<String, Object>>) report.get("stdChecks");
    Map<String, Object> std2Sr = stdChecks.stream()
        .filter(c -> "STD-2".equals(c.get("std")) && "Sr".equals(c.get("element"))).findFirst().orElseThrow();
    assertEquals(0, new BigDecimal(String.valueOf(std2Sr.get("relDev"))).compareTo(BigDecimal.ZERO));
    assertTrue((Boolean) std2Sr.get("pass"));
    Map<String, Object> std5Si = stdChecks.stream()
        .filter(c -> "STD-5".equals(c.get("std")) && "Si".equals(c.get("element"))).findFirst().orElseThrow();
    assertEquals(0, new BigDecimal(String.valueOf(std5Si.get("relDev"))).compareTo(new BigDecimal("0.005")));
    assertTrue((Boolean) std5Si.get("pass"));

    // 加标回收率
    List<Map<String, Object>> spikes = (List<Map<String, Object>>) report.get("spikes");
    Map<String, Object> spikeSr = spikes.stream()
        .filter(c -> "W2600701+".equals(c.get("sampleId")) && "Sr".equals(c.get("element"))).findFirst().orElseThrow();
    assertEquals(0, Double.compare(1.0, (Double) spikeSr.get("recovery")));
    assertTrue((Boolean) spikeSr.get("pass"));
  }

  @SuppressWarnings("unchecked")
  @Test
  void blankSpikeRecoveryPresentWithKindBlankAndFiniteRecovery() throws IOException {
    Path csv = Files.createTempFile("icp-", ".csv");
    Files.writeString(csv, buildCsv(), StandardCharsets.UTF_8);
    IcpCsvInstrumentFileParser parser = new IcpCsvInstrumentFileParser();
    List<ParsedRow> rows = parser.parse(csv, new com.example.labrecords.parser.ParseContext("ICP-OES-001", "ICP_OES"));
    List<Map<String, Object>> normalized = new ArrayList<>();
    for (ParsedRow r : rows) {
      normalized.add((Map<String, Object>) r.normalizedFields());
    }
    Map<String, Object> detectionLimit = Map.of("Sr", new BigDecimal("0.04"), "Si", new BigDecimal("0.52"));
    IcpReportService service = new IcpReportService();
    Map<String, Object> report = service.build(
        normalized, templateContent(), detectionLimit, "TEMPLATE_FALLBACK", Map.of("dilutionFactor", 1));

    List<Map<String, Object>> blankSpikes = (List<Map<String, Object>>) report.get("blankSpikes");
    assertNotNull(blankSpikes, "blankSpikes 不应为 null");
    assertFalse(blankSpikes.isEmpty(), "存在 BLK+ 时应产出 blankSpikes 条目");

    Map<String, Object> blankSi = blankSpikes.stream()
        .filter(c -> "W26007-ICP(Sr Si)-BLK+".equals(c.get("sampleId")) && "Si".equals(c.get("element")))
        .findFirst().orElse(null);
    assertNotNull(blankSi, "BLK+ 的 Si 空白加标回收率应存在");
    assertEquals("blank", blankSi.get("kind"), "kind 应为 blank");
    Double recovery = (Double) blankSi.get("recovery");
    assertNotNull(recovery, "回收率不应为 null");
    assertFalse(recovery.isNaN() || recovery.isInfinite(),
        "空白加标回收率应有限（标准公式 (加标空白−空白本底)/加标量，非硬编码）");
  }

  @SuppressWarnings("unchecked")
  @Test
  void reportWithPdfDerivedDlUsesPdfSourceAndOverridesDefaults() throws IOException {
    Path csv = Files.createTempFile("icp-", ".csv");
    Files.writeString(csv, buildCsv(), StandardCharsets.UTF_8);
    IcpCsvInstrumentFileParser parser = new IcpCsvInstrumentFileParser();
    List<ParsedRow> rows = parser.parse(csv, new com.example.labrecords.parser.ParseContext("ICP-OES-001", "ICP_OES"));
    List<Map<String, Object>> normalized = new ArrayList<>();
    for (ParsedRow r : rows) {
      normalized.add((Map<String, Object>) r.normalizedFields());
    }

    // 模拟 process 由 PDF 推导的检出限（Si SD=0.02→DL=0.06, Sr SD=0.0016→DL=0.0048）
    Map<String, Object> detectionLimit = Map.of("Sr", new BigDecimal("0.0048"), "Si", new BigDecimal("0.06"));
    IcpReportService service = new IcpReportService();
    Map<String, Object> report = service.build(
        normalized, templateContent(), detectionLimit, "PDF", Map.of("dilutionFactor", 1));

    assertEquals("PDF", report.get("detectionLimitSource"));
    Map<String, Object> dl = (Map<String, Object>) report.get("detectionLimit");
    assertEquals(0, new BigDecimal(String.valueOf(dl.get("Si"))).compareTo(new BigDecimal("0.06")));
    assertEquals(0, new BigDecimal(String.valueOf(dl.get("Sr"))).compareTo(new BigDecimal("0.0048")));

    // 此时 W2600901 高于 PDF 检出限，不再输出 <DL
    List<Map<String, Object>> samples = (List<Map<String, Object>>) report.get("samples");
    Map<String, Object> low = findSample(samples, "W2600901");
    Map<String, Object> lowSi = (Map<String, Object>) low.get("Si");
    assertEquals(false, lowSi.get("belowDetection"));
    assertEquals("0.3", lowSi.get("reported"));
  }

  @Test
  void pdfParserExtractsSdAndFallsBackOnMissingTable() throws IOException {
    ReferenceDataPdfParser parser = new ReferenceDataPdfParser();

    Path siPdf = writeLiquidStdPdf("Si", "251.611", new BigDecimal("2.0"), new BigDecimal("1.0"));
    LiquidStdResult si = parser.parsePdf(siPdf);
    assertNotNull(si);
    assertEquals("Si", si.getElementSd().keySet().iterator().next());
    assertEquals(0, si.getElementSd().get("Si").compareTo(new BigDecimal("0.02")));

    Path srPdf = writeLiquidStdPdf("Sr", "407.771", new BigDecimal("0.2"), new BigDecimal("0.8"));
    LiquidStdResult sr = parser.parsePdf(srPdf);
    assertNotNull(sr);
    assertEquals("Sr", sr.getElementSd().keySet().iterator().next());
    assertEquals(0, sr.getElementSd().get("Sr").compareTo(new BigDecimal("0.0016")));

    // 无表格文字 / 无元素波长 → 回退 null
    Path blank = Files.createTempFile("scanned-", ".pdf");
    try (PDDocument doc = new PDDocument()) {
      PDPage page = new PDPage();
      doc.addPage(page);
      try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
        cs.beginText();
        cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        cs.newLineAtOffset(50, 700);
        cs.showText("This is a scanned page with no numeric table.");
        cs.endText();
      }
      doc.save(blank.toFile());
    }
    assertNull(parser.parsePdf(blank), "无表格文字的 PDF 应回退为 null");
  }

  @SuppressWarnings("unchecked")
  @Test
  void excelExportProducesMultiSheetWorkbook() throws IOException {
    Path csv = Files.createTempFile("icp-", ".csv");
    Files.writeString(csv, buildCsv(), StandardCharsets.UTF_8);
    IcpCsvInstrumentFileParser parser = new IcpCsvInstrumentFileParser();
    List<ParsedRow> rows = parser.parse(csv, new com.example.labrecords.parser.ParseContext("ICP-OES-001", "ICP_OES"));
    List<Map<String, Object>> normalized = new ArrayList<>();
    for (ParsedRow r : rows) {
      normalized.add((Map<String, Object>) r.normalizedFields());
    }
    Map<String, Object> detectionLimit = Map.of("Sr", new BigDecimal("0.04"), "Si", new BigDecimal("0.52"));
    IcpReportService service = new IcpReportService();
    Map<String, Object> report = service.build(
        normalized, templateContent(), detectionLimit, "TEMPLATE_FALLBACK", Map.of("dilutionFactor", 1));

    ProcessingResult result = new ProcessingResult();
    result.setResultJson(new ObjectMapper().writeValueAsString(report));

    IcpReportExcelExporter exporter = new IcpReportExcelExporter(new ObjectMapper());
    byte[] bytes = exporter.export(result);
    assertNotNull(bytes);
    assertTrue(bytes.length > 0);

    try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
      assertTrue(containsSheet(wb, "检测值(mg·L)"), "应有 检测值 sheet");
      assertTrue(containsSheet(wb, "计算值(mg·L)"), "应有 计算值 sheet");
      assertTrue(containsSheet(wb, "报告值(mg·L)"), "应有 报告值 sheet");
      assertTrue(containsSheet(wb, "平行样均值"), "应有 平行样均值 sheet");
      assertTrue(containsSheet(wb, "标准点核查"), "应有 标准点核查 sheet");
      assertTrue(containsSheet(wb, "加标回收率"), "应有 加标回收率 sheet");
    }
  }

  private boolean containsSheet(XSSFWorkbook wb, String name) {
    for (int i = 0; i < wb.getNumberOfSheets(); i++) {
      if (name.equals(wb.getSheetName(i))) {
        return true;
      }
    }
    return false;
  }

  /** 用 PDFBox 写一个可被 PDFTextStripper 读取的液相标准差 PDF（含 Conc./Calc. 段与 %RSD）。 */
  private Path writeLiquidStdPdf(String element, String wavelength, BigDecimal std2Conc, BigDecimal rsd)
      throws IOException {
    Path pdf = Files.createTempFile("liquid-std-", ".pdf");
    try (PDDocument doc = new PDDocument()) {
      PDPage page = new PDPage();
      doc.addPage(page);
      try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
        PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        cs.beginText();
        cs.setFont(font, 12);
        cs.newLineAtOffset(50, 720);
        cs.showText("ICP Liquid Standard Deviation " + element + " " + wavelength);
        cs.newLineAtOffset(0, -20);
        cs.showText("Conc.");
        cs.newLineAtOffset(0, -20);
        cs.showText("0.0");
        cs.newLineAtOffset(0, -20);
        cs.showText(std2Conc.toPlainString());
        cs.newLineAtOffset(0, -20);
        cs.showText("5.0");
        cs.newLineAtOffset(0, -20);
        cs.showText("Calc.");
        cs.newLineAtOffset(0, -20);
        cs.showText("RSD " + rsd.toPlainString() + "%");
        cs.endText();
      }
      doc.save(pdf.toFile());
    }
    return pdf;
  }
}
