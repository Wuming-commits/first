package com.example.labrecords.parser;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

/**
 * ICP-OES（Sr/Si）原始 CSV 解析器。
 *
 * <p>通过 {@code parserKey == "icp_csv"} 命中（实现 {@link Ordered} 且返回
 * {@link Ordered#HIGHEST_PRECEDENCE}），从而在不修改既有 {@code ParserRegistry} /
 * {@code CsvInstrumentFileParser} 的前提下，与按扩展名匹配的 CSV 解析器隔离。
 *
 * <p>输入列（表头）：{@code Sample ID, Line, View, Conc., Units, Date Sample}。
 * 真实仪器导出的 CSV 表头常带尾随空列（如 {@code Sample ID,Line,View,Conc.,Units,Date Sample,,}），
 * 本解析器使用显式表头名单，安全忽略尾随空列，避免 commons-csv 抛 {@code IllegalArgumentException}。
 * 每行仅代表一个元素的测量值，归一化后输出固定字段：
 * {@code sampleId, sampleType, element, wavelength, concentration, unit, dateSample}。
 */
@Component
public class IcpCsvInstrumentFileParser implements InstrumentFileParser, Ordered {

  private static final String PARSER_KEY = "icp_csv";

  private static final Pattern ELEMENT_PATTERN = Pattern.compile("(?i)^(Si|Sr)\\b");
  private static final Pattern WAVELENGTH_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");
  private static final Pattern REPLICATE_SUFFIX = Pattern.compile("\\s*-\\s*\\d+\\s*$");

  @Override
  public int getOrder() {
    return HIGHEST_PRECEDENCE;
  }

  @Override
  public boolean supports(String parserKey, String filename, String contentType) {
    return PARSER_KEY.equals(parserKey);
  }

  @Override
  public List<ParsedRow> parse(Path file, ParseContext context) throws IOException {
    List<ParsedRow> rows = new ArrayList<>();
    // 使用显式表头名单而非从文件读取（.setHeader() 读文件模式会拒绝尾随空列名，
    // 而真实 ICP CSV 表头为 "Sample ID,Line,View,Conc.,Units,Date Sample,," 含两个尾随空列，
    // 会导致 commons-csv 抛出 IllegalArgumentException: A header name is missing）。
    try (Reader reader = Files.newBufferedReader(file, detectCharset(file));
        CSVParser parser = CSVFormat.DEFAULT.builder()
            .setHeader("Sample ID", "Line", "View", "Conc.", "Units", "Date Sample")
            .setSkipHeaderRecord(true)
            .setTrim(true)
            .build()
            .parse(reader)) {
      for (CSVRecord record : parser) {
        Map<String, String> raw = new LinkedHashMap<>();
        if (parser.getHeaderMap() != null) {
          parser.getHeaderMap().keySet().forEach(header -> raw.put(header, record.get(header)));
        }
        rows.add(normalizeRow((int) record.getRecordNumber(), raw));
      }
    }
    return rows;
  }

  /**
   * 探测文件字符集：UTF-8 BOM 或严格 UTF-8 解码通过则按 UTF-8；
   * 否则回退到 GBK（中文 Windows 仪器导出的常见 ANSI 编码，如本批真实样例 CSV）。
   * 不做静默替换，避免数据损坏。
   */
  private static Charset detectCharset(Path file) throws IOException {
    byte[] bytes = Files.readAllBytes(file);
    if (bytes.length >= 3 && bytes[0] == (byte) 0xEF
        && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF) {
      return StandardCharsets.UTF_8;
    }
    CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT);
    try {
      decoder.decode(ByteBuffer.wrap(bytes));
      return StandardCharsets.UTF_8;
    } catch (CharacterCodingException e) {
      return Charset.forName("GBK");
    }
  }

  /** 将单行原始字段归一化为 {@link ParsedRow}。 */
  private ParsedRow normalizeRow(int index, Map<String, String> raw) {
    List<String> warnings = new ArrayList<>();
    Map<String, Object> normalized = new LinkedHashMap<>();

    String sampleId = stripReplicate(raw.get("Sample ID"));
    // 元素符号与波长位于「Line」列（如 "Si 251.611 r"），「View」列为观测方式（如 "Radial"）。
    String line = raw.get("Line");
    String concText = raw.get("Conc.");
    String unit = raw.get("Units");
    String dateSample = raw.get("Date Sample");

    String element = parseElement(line, warnings);
    BigDecimal wavelength = parseWavelength(line);
    String sampleType = classify(sampleId);

    BigDecimal concentration = null;
    if (concText == null || concText.isBlank()) {
      warnings.add("missing concentration for " + sampleId);
    } else {
      try {
        concentration = new BigDecimal(concText.trim());
      } catch (NumberFormatException ex) {
        warnings.add("concentration not numeric: " + concText);
      }
    }

    if (element == null) {
      warnings.add("unrecognized element in line: " + line);
    }
    if (sampleType == null) {
      warnings.add("unrecognized sample type: " + sampleId);
    }

    normalized.put("sampleId", sampleId);
    normalized.put("sampleType", sampleType);
    normalized.put("element", element);
    normalized.put("wavelength", wavelength);
    normalized.put("concentration", concentration);
    normalized.put("unit", unit);
    normalized.put("dateSample", dateSample);

    return new ParsedRow(index, raw, normalized, warnings);
  }

  /** 去掉样品编号末尾的 " - 1" 复制号后缀。 */
  private String stripReplicate(String value) {
    if (value == null) {
      return null;
    }
    return REPLICATE_SUFFIX.matcher(value.trim()).replaceFirst("");
  }

  /** 从 Line 列解析元素符号，归一化为规范大小写 Si / Sr（与下游 IcpReportService 契约一致）。 */
  private String parseElement(String line, List<String> warnings) {
    if (line == null || line.isBlank()) {
      return null;
    }
    Matcher matcher = ELEMENT_PATTERN.matcher(line.trim());
    if (matcher.find()) {
      String matched = matcher.group(1).toUpperCase(Locale.ROOT);
      return "SI".equals(matched) ? "Si" : "Sr";
    }
    return null;
  }

  /** 从 View 列解析波长数值（如 251.611 / 407.771）。 */
  private BigDecimal parseWavelength(String view) {
    if (view == null || view.isBlank()) {
      return null;
    }
    Matcher matcher = WAVELENGTH_PATTERN.matcher(view.trim());
    if (matcher.find()) {
      return new BigDecimal(matcher.group(1));
    }
    return null;
  }

  /**
   * 识别样品类型。
   * 顺序：blank（含 BLK）→ standard（含 STD）→ spike（以 + 结尾）→ parallel（含「平行」）→ sample。
   */
  private String classify(String sampleId) {
    if (sampleId == null || sampleId.isBlank()) {
      return null;
    }
    String upper = sampleId.toUpperCase(Locale.ROOT);
    if (upper.contains("BLK")) {
      return "blank";
    }
    if (upper.contains("STD")) {
      return "standard";
    }
    if (sampleId.trim().endsWith("+")) {
      return "spike";
    }
    if (sampleId.contains("平行")) {
      return "parallel";
    }
    return "sample";
  }
}
