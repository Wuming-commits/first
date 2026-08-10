package com.example.labrecords.parser;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * 液相标准差 PDF 解析器（仅读取表格文本，忽略矢量直线图）。
 *
 * <p>使用 pdfbox 的 {@link PDFTextStripper} 提取纯文本。ICP 液相标准差 PDF 的表格为文字，
 * 而直线图是矢量图形、无文本内容，因此 {@code getText()} 天然只读到表格、自动忽略图形，
 * 符合「PDF 仅读取表格数据」的用户硬约束。扫描型（图片）PDF 提取不到有效数字 → 返回 {@code null}，
 * 触发模板默认检出限回退。
 *
 * <p>检出限推导：PDF 给出各标准点的 %RSD（相对标准偏差），取最低非零浓度标准点（STD-2）作为
 * 方法在低浓度下的相对精密度代表，液相标准差 {@code SD = %RSD / 100 × C(STD-2)}，
 * 检出限由调用方按 {@code k × SD} 计算（默认 k=3）。
 */
@Component
public class ReferenceDataPdfParser {

  private static final int DEFAULT_K = 3;

  private static final Pattern ELEMENT_SI = Pattern.compile("251\\.611");
  private static final Pattern ELEMENT_SR = Pattern.compile("407\\.771");
  private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");
  private static final Pattern RSD = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*%");

  /** 解析液相标准差 PDF；解析失败或无有效数字时返回 {@code null}。 */
  public LiquidStdResult parsePdf(Path path) {
    String fileName = path.getFileName() == null ? "" : path.getFileName().toString();
    try {
      String text = extractText(path);
      if (text == null || text.isBlank()) {
        return null;
      }
      String element = detectElement(text);
      if (element == null) {
        return null;
      }
      BigDecimal sd = extractRepresentativeSd(text);
      if (sd == null) {
        return null;
      }
      Map<String, BigDecimal> elementSd = new LinkedHashMap<>();
      elementSd.put(element, sd);
      return new LiquidStdResult(elementSd, DEFAULT_K, fileName, false);
    } catch (Exception ex) {
      return null;
    }
  }

  private String extractText(Path path) throws IOException {
    if (!Files.exists(path)) {
      return null;
    }
    try (PDDocument document = Loader.loadPDF(path.toFile())) {
      PDFTextStripper stripper = new PDFTextStripper();
      return stripper.getText(document);
    }
  }

  private String detectElement(String text) {
    if (ELEMENT_SI.matcher(text).find()) {
      return "Si";
    }
    if (ELEMENT_SR.matcher(text).find()) {
      return "Sr";
    }
    return null;
  }

  /**
   * 提取最低非零浓度标准点（STD-2）对应的液相标准偏差 SD = %RSD / 100 × C(STD-2)。
   * 无法定位 %RSD 或浓度列时返回 {@code null}（触发回退）。
   */
  private BigDecimal extractRepresentativeSd(String text) {
    List<BigDecimal> concentrations = extractSectionNumbers(text, "Conc.", "Calc.");
    List<BigDecimal> rsds = extractRsdNumbers(text);
    if (concentrations.size() < 2 || rsds.isEmpty()) {
      return null;
    }
    // concentrations[0] 为 STD-1（浓度 0），[1] 起为 STD-2…
    // rsds 与 STD-2… 一一对应。
    BigDecimal baseConc = concentrations.get(1);
    if (baseConc.signum() <= 0 || rsds.get(0).signum() <= 0) {
      return null;
    }
    return rsds.get(0)
        .divide(BigDecimal.valueOf(100), 10, java.math.RoundingMode.HALF_UP)
        .multiply(baseConc);
  }

  /** 提取 [startMarker, endMarker) 区间内的所有数值。 */
  private List<BigDecimal> extractSectionNumbers(String text, String startMarker, String endMarker) {
    List<BigDecimal> numbers = new ArrayList<>();
    String[] lines = text.split("\\r?\\n");
    boolean inSection = false;
    for (String line : lines) {
      String trimmed = line.trim();
      if (trimmed.equalsIgnoreCase(startMarker)) {
        inSection = true;
        continue;
      }
      if (inSection && trimmed.equalsIgnoreCase(endMarker)) {
        break;
      }
      if (inSection) {
        Matcher matcher = NUMBER.matcher(trimmed);
        while (matcher.find()) {
          numbers.add(new BigDecimal(matcher.group()));
        }
      }
    }
    return numbers;
  }

  /** 提取所有以 "%" 结尾的 %RSD 数值（保留出现顺序）。 */
  private List<BigDecimal> extractRsdNumbers(String text) {
    List<BigDecimal> rsds = new ArrayList<>();
    Matcher matcher = RSD.matcher(text);
    while (matcher.find()) {
      rsds.add(new BigDecimal(matcher.group(1)));
    }
    return rsds;
  }
}
