package com.example.labrecords;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.labrecords.parser.IcpCsvInstrumentFileParser;
import com.example.labrecords.parser.ParseContext;
import com.example.labrecords.parser.ParsedRow;
import com.example.labrecords.service.IcpReportService;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 真实验收回归测试：覆盖真实样例数据验收暴露的两个源码缺陷（见 software-qa-engineer 验收报告）。
 *
 * <p>因真实样例文件（W26007–W26010 CSV / W26001–W26006 PDF / W26033 xlsx）未入库，
 * 此处用刻意复现缺陷触发条件的<b>合成文件</b>做等价回归，保证在主干 CI 中可稳定跑绿：
 * <ul>
 *   <li>Bug 1（编码）：真实仪器 CSV 为 GBK 编码，原硬编码 UTF-8 会抛
 *       {@code MalformedInputException} 读不到数据；修复后 {@code detectCharset} 自动回退 GBK。</li>
 *   <li>Bug 2（样品号截断）：原正则 {@code 26\\d{4}} 把 7 位样品号（2600701…）截断为 6 位，
 *       导致平行样错误合并、baseId 错算；修复后正则 {@code 26\\d{4,}} 保留完整 7 位。</li>
 * </ul>
 */
class IcpRealDataVerificationTest {

  private static final ParseContext CTX = new ParseContext("ICP-OES-001", "ICP_OES");

  private Path writeCsv(Charset charset, String... lines) throws IOException {
    StringBuilder sb = new StringBuilder();
    for (String line : lines) {
      sb.append(line).append("\n");
    }
    Path csv = Files.createTempFile("icp-real-", ".csv");
    Files.write(csv, sb.toString().getBytes(charset));
    return csv;
  }

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> parseToNormalized(Path csv) throws IOException {
    IcpCsvInstrumentFileParser parser = new IcpCsvInstrumentFileParser();
    List<Map<String, Object>> result = new ArrayList<>();
    for (ParsedRow r : parser.parse(csv, CTX)) {
      result.add((Map<String, Object>) r.normalizedFields());
    }
    return result;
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

  // Bug 1：GBK 编码的真实仪器 CSV 必须能被解析（原实现抛 MalformedInputException）。
  @Test
  void gbkEncodedCsvParsesWithoutMalformedInput() throws IOException {
    Path csv = writeCsv(Charset.forName("GBK"),
        "Sample ID,Line,View,Conc.,Units,Date Sample,,",
        "W26007样品A - 1,Si 251.611 r,Radial,3.4,mg/L,29 Jan 2026 10:41:20,,",
        "W26007平行样 - 1,Sr 407.771 r,Radial,0.12,mg/L,29 Jan 2026 10:41:20,,");
    List<Map<String, Object>> rows = parseToNormalized(csv);
    assertEquals(2, rows.size());

    Map<String, Object> si = rows.get(0);
    assertEquals("Si", si.get("element"));
    assertEquals("W26007样品A", si.get("sampleId"));
    assertEquals("sample", si.get("sampleType"));

    Map<String, Object> sr = rows.get(1);
    assertEquals("Sr", sr.get("element"));
    assertEquals("W26007平行样", sr.get("sampleId"));
    assertEquals("parallel", sr.get("sampleType"));
    assertEquals(0, new BigDecimal(String.valueOf(sr.get("concentration"))).compareTo(new BigDecimal("0.12")));
  }

  // Bug 1 回归：UTF-8（含 BOM）仍应正常解析，不被误判为 GBK。
  @Test
  void utf8BomCsvParses() throws IOException {
    String body = "Sample ID,Line,View,Conc.,Units,Date Sample,,\n"
        + "W2600701 - 1,Si 251.611 r,Radial,3.4,mg/L,29 Jan 2026 10:41:20,,\n";
    byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    Path csv = Files.createTempFile("icp-utf8bom-", ".csv");
    Files.write(csv, concat(bom, body.getBytes(StandardCharsets.UTF_8)));

    List<Map<String, Object>> rows = parseToNormalized(csv);
    assertEquals(1, rows.size());
    assertEquals("Si", rows.get(0).get("element"));
    assertEquals("W2600701", rows.get(0).get("sampleId"));
  }

  // Bug 2：7 位样品号（2600701）不应被截断，平行样均值须正确（baseId=W2600701，均值=3.6）。
  @Test
  void sevenDigitSampleNumberParallelMeanCorrect() throws IOException {
    Path csv = writeCsv(StandardCharsets.UTF_8,
        "Sample ID,Line,View,Conc.,Units,Date Sample,,",
        "W2600701 - 1,Si 251.611 r,Radial,3.4,mg/L,29 Jan 2026 10:41:20,,",
        "W2600701平行样 - 1,Si 251.611 r,Radial,3.8,mg/L,29 Jan 2026 10:41:20,,");
    List<Map<String, Object>> rows = parseToNormalized(csv);

    IcpReportService service = new IcpReportService();
    Map<String, Object> report = service.build(rows, templateContent(),
        Map.of("Sr", new BigDecimal("0.04"), "Si", new BigDecimal("0.52")),
        "TEMPLATE_FALLBACK", Map.of("dilutionFactor", 1));

    @SuppressWarnings("unchecked")
    List<Map<String, Object>> parallelMeans =
        (List<Map<String, Object>>) report.get("parallelMeans");
    assertEquals(1, parallelMeans.size());
    Map<String, Object> pm = parallelMeans.get(0);
    assertEquals("W2600701", pm.get("baseId"));
    Map<String, Object> si = (Map<String, Object>) pm.get("Si");
    assertNotNull(si);
    assertEquals("3.6", si.get("reported"));
  }

  // Bug 2 回归：不同 7 位样品号须各自成组，不可错误合并为同一组（baseId 错为 W260070）。
  @Test
  void distinctSevenDigitSamplesNotMerged() throws IOException {
    Path csv = writeCsv(StandardCharsets.UTF_8,
        "Sample ID,Line,View,Conc.,Units,Date Sample,,",
        "W2600701 - 1,Si 251.611 r,Radial,3.4,mg/L,29 Jan 2026 10:41:20,,",
        "W2600701平行样 - 1,Si 251.611 r,Radial,3.8,mg/L,29 Jan 2026 10:41:20,,",
        "W2600702 - 1,Si 251.611 r,Radial,5.1,mg/L,29 Jan 2026 10:41:20,,",
        "W2600702平行样 - 1,Si 251.611 r,Radial,5.3,mg/L,29 Jan 2026 10:41:20,,");
    List<Map<String, Object>> rows = parseToNormalized(csv);

    IcpReportService service = new IcpReportService();
    Map<String, Object> report = service.build(rows, templateContent(),
        Map.of("Sr", new BigDecimal("0.04"), "Si", new BigDecimal("0.52")),
        "TEMPLATE_FALLBACK", Map.of("dilutionFactor", 1));

    @SuppressWarnings("unchecked")
    List<Map<String, Object>> parallelMeans =
        (List<Map<String, Object>>) report.get("parallelMeans");
    assertEquals(2, parallelMeans.size());
    assertTrue(parallelMeans.stream().anyMatch(p -> "W2600701".equals(p.get("baseId"))));
    assertTrue(parallelMeans.stream().anyMatch(p -> "W2600702".equals(p.get("baseId"))));
  }

  private static byte[] concat(byte[] a, byte[] b) {
    byte[] out = new byte[a.length + b.length];
    System.arraycopy(a, 0, out, 0, a.length);
    System.arraycopy(b, 0, out, a.length, b.length);
    return out;
  }
}
