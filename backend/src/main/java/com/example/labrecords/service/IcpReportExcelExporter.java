package com.example.labrecords.service;

import com.example.labrecords.domain.ProcessingResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

/**
 * 将 ICP-OES（Sr/Si）《原始记录表》渲染为多 sheet xlsx，版式对齐 W26033。
 *
 * <p>工作簿结构：
 * <ul>
 *   <li>检测值(mg·L) — 各样品 Sr/Si 实测值（含空白/标准/平行/加标）；</li>
 *   <li>计算值(mg·L) — 空白校正后计算值（含平行样均值行）；</li>
 *   <li>报告值(mg·L) — 仅样品的报告值（低于检出限输出 {@code <DL} 字符串）；</li>
 *   <li>平行样均值 — 各基底平行样均值；</li>
 *   <li>标准点核查 — STD-2 / STD-5 实测 vs 认证、相对偏差与合格判定；</li>
 *   <li>加标回收率 — 加标样品回收率（%）。</li>
 * </ul>
 * 表头区写入方法 / 仪器 / 检出限来源 / 检出限 / 工作曲线 / 校准方程 等元信息。
 */
@Service
public class IcpReportExcelExporter {

  private static final List<String> ELEMENTS = List.of("Sr", "Si");

  private final ObjectMapper objectMapper;

  public IcpReportExcelExporter(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  /** 导出《原始记录表》为 xlsx 字节流。 */
  public byte[] export(ProcessingResult result) throws IOException {
    Map<String, Object> report = objectMapper.readValue(result.getResultJson(), Map.class);
    try (Workbook workbook = new XSSFWorkbook()) {
      CellStyle titleStyle = buildTitleStyle(workbook);
      CellStyle headerStyle = buildHeaderStyle(workbook);
      CellStyle redStyle = buildRedStyle(workbook);
      CellStyle sectionStyle = buildSectionStyle(workbook);

      buildDetectedSheet(workbook, report, titleStyle, headerStyle, sectionStyle);
      buildCalculatedSheet(workbook, report, titleStyle, headerStyle, sectionStyle, redStyle);
      buildReportedSheet(workbook, report, titleStyle, headerStyle, sectionStyle, redStyle);
      buildParallelMeanSheet(workbook, report, headerStyle, sectionStyle, redStyle);
      buildStdCheckSheet(workbook, report, headerStyle, sectionStyle, redStyle);
      buildSpikeSheet(workbook, report, headerStyle, sectionStyle, redStyle);

      ByteArrayOutputStream out = new ByteArrayOutputStream();
      workbook.write(out);
      return out.toByteArray();
    }
  }

  // ---------------- 各 sheet 构建 ----------------

  @SuppressWarnings("unchecked")
  private void buildDetectedSheet(Workbook wb, Map<String, Object> report, CellStyle titleStyle,
      CellStyle headerStyle, CellStyle sectionStyle) {
    Sheet sheet = wb.createSheet("检测值(mg·L)");
    int rowIdx = writeReportHeader(sheet, report, titleStyle);
    writeSectionTitle(sheet, rowIdx, "一、检测值（实测浓度，mg/L）", sectionStyle);
    rowIdx++;

    Row header = sheet.createRow(rowIdx++);
    String[] head = {"样品编号", "类型", "Sr", "Si"};
    for (int i = 0; i < head.length; i++) {
      header.createCell(i).setCellValue(head[i]);
      header.getCell(i).setCellStyle(headerStyle);
    }

    List<Map<String, Object>> samples = (List<Map<String, Object>>) report.getOrDefault("samples", List.of());
    for (Map<String, Object> sample : samples) {
      Row row = sheet.createRow(rowIdx++);
      row.createCell(0).setCellValue(str(sample.get("sampleId")));
      row.createCell(1).setCellValue(str(sample.get("type")));
      Map<String, Object> sr = asMap(sample.get("Sr"));
      Map<String, Object> si = asMap(sample.get("Si"));
      row.createCell(2).setCellValue(numericOrDash(sr == null ? null : sr.get("measured")));
      row.createCell(3).setCellValue(numericOrDash(si == null ? null : si.get("measured")));
    }
    autoSize(sheet, 4);
  }

  @SuppressWarnings("unchecked")
  private void buildCalculatedSheet(Workbook wb, Map<String, Object> report, CellStyle titleStyle,
      CellStyle headerStyle, CellStyle sectionStyle, CellStyle redStyle) {
    Sheet sheet = wb.createSheet("计算值(mg·L)");
    int rowIdx = writeReportHeader(sheet, report, titleStyle);
    writeSectionTitle(sheet, rowIdx, "二、计算值（空白校正后，mg/L）", sectionStyle);
    rowIdx++;

    Row header = sheet.createRow(rowIdx++);
    String[] head = {"样品编号", "类型", "Sr", "Si"};
    for (int i = 0; i < head.length; i++) {
      header.createCell(i).setCellValue(head[i]);
      header.getCell(i).setCellStyle(headerStyle);
    }

    List<Map<String, Object>> samples = (List<Map<String, Object>>) report.getOrDefault("samples", List.of());
    for (Map<String, Object> sample : samples) {
      Row row = sheet.createRow(rowIdx++);
      row.createCell(0).setCellValue(str(sample.get("sampleId")));
      row.createCell(1).setCellValue(str(sample.get("type")));
      Map<String, Object> sr = asMap(sample.get("Sr"));
      Map<String, Object> si = asMap(sample.get("Si"));
      fillCalcCell(row, 2, sr, redStyle);
      fillCalcCell(row, 3, si, redStyle);
    }

    List<Map<String, Object>> parallelMeans =
        (List<Map<String, Object>>) report.getOrDefault("parallelMeans", List.of());
    if (!parallelMeans.isEmpty()) {
      writeSectionTitle(sheet, rowIdx, "平行样均值", sectionStyle);
      rowIdx++;
      for (Map<String, Object> pm : parallelMeans) {
        Row row = sheet.createRow(rowIdx++);
        row.createCell(0).setCellValue(str(pm.get("baseId")));
        row.createCell(1).setCellValue("平行样均值");
        Map<String, Object> sr = asMap(pm.get("Sr"));
        Map<String, Object> si = asMap(pm.get("Si"));
        fillCalcCell(row, 2, sr, redStyle);
        fillCalcCell(row, 3, si, redStyle);
      }
    }
    autoSize(sheet, 4);
  }

  @SuppressWarnings("unchecked")
  private void buildReportedSheet(Workbook wb, Map<String, Object> report, CellStyle titleStyle,
      CellStyle headerStyle, CellStyle sectionStyle, CellStyle redStyle) {
    Sheet sheet = wb.createSheet("报告值(mg·L)");
    int rowIdx = writeReportHeader(sheet, report, titleStyle);
    writeSectionTitle(sheet, rowIdx, "三、报告值（低于检出限以 <DL 表示，mg/L）", sectionStyle);
    rowIdx++;

    Row header = sheet.createRow(rowIdx++);
    String[] head = {"样品编号", "Sr", "Si"};
    for (int i = 0; i < head.length; i++) {
      header.createCell(i).setCellValue(head[i]);
      header.getCell(i).setCellStyle(headerStyle);
    }

    List<Map<String, Object>> samples = (List<Map<String, Object>>) report.getOrDefault("samples", List.of());
    for (Map<String, Object> sample : samples) {
      String type = str(sample.get("type"));
      if (!"sample".equals(type)) {
        continue;
      }
      Row row = sheet.createRow(rowIdx++);
      row.createCell(0).setCellValue(str(sample.get("sampleId")));
      Map<String, Object> sr = asMap(sample.get("Sr"));
      Map<String, Object> si = asMap(sample.get("Si"));
      fillReportedCell(row, 1, sr, redStyle);
      fillReportedCell(row, 2, si, redStyle);
    }
    autoSize(sheet, 3);
  }

  @SuppressWarnings("unchecked")
  private void buildParallelMeanSheet(Workbook wb, Map<String, Object> report, CellStyle headerStyle,
      CellStyle sectionStyle, CellStyle redStyle) {
    Sheet sheet = wb.createSheet("平行样均值");
    writeSectionTitle(sheet, 0, "平行样均值（mg/L）", sectionStyle);
    int rowIdx = 1;
    Row header = sheet.createRow(rowIdx++);
    String[] head = {"基底编号", "Sr", "Si"};
    for (int i = 0; i < head.length; i++) {
      header.createCell(i).setCellValue(head[i]);
      header.getCell(i).setCellStyle(headerStyle);
    }
    List<Map<String, Object>> parallelMeans =
        (List<Map<String, Object>>) report.getOrDefault("parallelMeans", List.of());
    for (Map<String, Object> pm : parallelMeans) {
      Row row = sheet.createRow(rowIdx++);
      row.createCell(0).setCellValue(str(pm.get("baseId")));
      Map<String, Object> sr = asMap(pm.get("Sr"));
      Map<String, Object> si = asMap(pm.get("Si"));
      fillCalcCell(row, 1, sr, redStyle);
      fillCalcCell(row, 2, si, redStyle);
    }
    autoSize(sheet, 3);
  }

  @SuppressWarnings("unchecked")
  private void buildStdCheckSheet(Workbook wb, Map<String, Object> report, CellStyle headerStyle,
      CellStyle sectionStyle, CellStyle redStyle) {
    Sheet sheet = wb.createSheet("标准点核查");
    writeSectionTitle(sheet, 0, "标准点核查（实测 vs 认证，相对偏差 ≤ 允差 合格）", sectionStyle);
    int rowIdx = 1;
    Row header = sheet.createRow(rowIdx++);
    String[] head = {"标准点", "元素", "测定值(mg/L)", "认证值(mg/L)", "相对偏差(%)", "合格", "允差"};
    for (int i = 0; i < head.length; i++) {
      header.createCell(i).setCellValue(head[i]);
      header.getCell(i).setCellStyle(headerStyle);
    }
    List<Map<String, Object>> stdChecks =
        (List<Map<String, Object>>) report.getOrDefault("stdChecks", List.of());
    for (Map<String, Object> check : stdChecks) {
      Row row = sheet.createRow(rowIdx++);
      row.createCell(0).setCellValue(str(check.get("std")));
      row.createCell(1).setCellValue(str(check.get("element")));
      row.createCell(2).setCellValue(numericOrDash(check.get("measured")));
      row.createCell(3).setCellValue(numericOrDash(check.get("certified")));
      row.createCell(4).setCellValue(formatPercent(check.get("relDev")));
      boolean pass = Boolean.TRUE.equals(check.get("pass"));
      Cell passCell = row.createCell(5);
      passCell.setCellValue(pass ? "合格" : "不合格");
      passCell.setCellStyle(redStyle);
      row.createCell(6).setCellValue(formatPercent(check.get("tolerance")));
    }
    autoSize(sheet, 7);
  }

  @SuppressWarnings("unchecked")
  private void buildSpikeSheet(Workbook wb, Map<String, Object> report, CellStyle headerStyle,
      CellStyle sectionStyle, CellStyle redStyle) {
    Sheet sheet = wb.createSheet("加标回收率");
    writeSectionTitle(sheet, 0, "加标回收率（回收率 = (加标计算值 − 本底计算值) / 加标量）", sectionStyle);
    int rowIdx = 1;
    Row header = sheet.createRow(rowIdx++);
    String[] head = {"样品编号", "元素", "加标计算值(mg/L)", "回收率(%)", "合格"};
    for (int i = 0; i < head.length; i++) {
      header.createCell(i).setCellValue(head[i]);
      header.getCell(i).setCellStyle(headerStyle);
    }
    List<Map<String, Object>> spikes = (List<Map<String, Object>>) report.getOrDefault("spikes", List.of());
    for (Map<String, Object> spike : spikes) {
      Row row = sheet.createRow(rowIdx++);
      row.createCell(0).setCellValue(str(spike.get("sampleId")));
      row.createCell(1).setCellValue(str(spike.get("element")));
      row.createCell(2).setCellValue(numericOrDash(spike.get("spiked")));
      row.createCell(3).setCellValue(formatPercent(spike.get("recovery")));
      boolean pass = Boolean.TRUE.equals(spike.get("pass"));
      Cell passCell = row.createCell(4);
      passCell.setCellValue(pass ? "合格" : "不合格");
      passCell.setCellStyle(redStyle);
    }

    // 空白加标回收率（BLK+）
    List<Map<String, Object>> blankSpikes =
        (List<Map<String, Object>>) report.getOrDefault("blankSpikes", List.of());
    if (!blankSpikes.isEmpty()) {
      writeSectionTitle(sheet, rowIdx++, "空白加标回收率", sectionStyle);
      for (Map<String, Object> spike : blankSpikes) {
        Row row = sheet.createRow(rowIdx++);
        row.createCell(0).setCellValue(str(spike.get("sampleId")));
        row.createCell(1).setCellValue(str(spike.get("element")));
        row.createCell(2).setCellValue(numericOrDash(spike.get("spiked")));
        row.createCell(3).setCellValue(formatPercent(spike.get("recovery")));
        boolean pass = Boolean.TRUE.equals(spike.get("pass"));
        Cell passCell = row.createCell(4);
        passCell.setCellValue(pass ? "合格" : "不合格");
        passCell.setCellStyle(redStyle);
      }
    }
    autoSize(sheet, 5);
  }

  // ---------------- 工具方法 ----------------

  @SuppressWarnings("unchecked")
  private int writeReportHeader(Sheet sheet, Map<String, Object> report, CellStyle titleStyle) {
    Object method = report.get("method");
    Object instrument = report.get("instrument");
    Object source = report.get("detectionLimitSource");
    Object dl = report.get("detectionLimit");
    Object metadata = report.get("metadata");

    int rowIdx = 0;
    Row title = sheet.createRow(rowIdx++);
    title.createCell(0).setCellValue("ICP-OES（Sr/Si）原始记录表");
    title.getCell(0).setCellStyle(titleStyle);

    Row meta = sheet.createRow(rowIdx++);
    Map<String, Object> dlMap = dl instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    Map<String, Object> metaMap = metadata instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    meta.createCell(0).setCellValue(String.format(
        "方法: %s | 仪器: %s | 检出限来源: %s | 检出限 Sr=%s Si=%s",
        str(method), str(instrument), str(source),
        str(dlMap.get("Sr")), str(dlMap.get("Si"))));

    Row calib = sheet.createRow(rowIdx++);
    calib.createCell(0).setCellValue(String.format(
        "工作曲线: %s | 校准方程: %s | k=%s | 稀释倍数=%s",
        str(metaMap.get("workCurve")), str(metaMap.get("calibrationEquation")),
        str(metaMap.get("k")), str(metaMap.get("dilutionFactor"))));
    return rowIdx;
  }

  private void writeSectionTitle(Sheet sheet, int rowIdx, String text, CellStyle style) {
    Row row = sheet.createRow(rowIdx);
    row.createCell(0).setCellValue(text);
    row.getCell(0).setCellStyle(style);
  }

  @SuppressWarnings("unchecked")
  private void fillCalcCell(Row row, int col, Map<String, Object> element, CellStyle redStyle) {
    if (element == null) {
      row.createCell(col).setCellValue("-");
      return;
    }
    boolean below = Boolean.TRUE.equals(element.get("belowDetection"));
    if (below) {
      Cell cell = row.createCell(col);
      cell.setCellValue(str(element.get("reported")));
      cell.setCellStyle(redStyle);
    } else {
      row.createCell(col).setCellValue(numericOrDash(element.get("calculated")));
    }
  }

  @SuppressWarnings("unchecked")
  private void fillReportedCell(Row row, int col, Map<String, Object> element, CellStyle redStyle) {
    if (element == null) {
      row.createCell(col).setCellValue("-");
      return;
    }
    boolean below = Boolean.TRUE.equals(element.get("belowDetection"));
    Cell cell = row.createCell(col);
    cell.setCellValue(str(element.get("reported")));
    if (below) {
      cell.setCellStyle(redStyle);
    }
  }

  private Map<String, Object> asMap(Object value) {
    if (value instanceof Map<?, ?> map) {
      @SuppressWarnings("unchecked")
      Map<String, Object> typed = (Map<String, Object>) map;
      return typed;
    }
    return null;
  }

  private String str(Object value) {
    return value == null ? "" : String.valueOf(value);
  }

  private String numericOrDash(Object value) {
    BigDecimal bd = toBigDecimal(value);
    if (bd == null) {
      return "-";
    }
    return bd.stripTrailingZeros().toPlainString();
  }

  private String formatPercent(Object value) {
    BigDecimal bd = toBigDecimal(value);
    if (bd == null) {
      return "-";
    }
    return bd.multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP).toPlainString() + "%";
  }

  private BigDecimal toBigDecimal(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof BigDecimal bigDecimal) {
      return bigDecimal;
    }
    if (value instanceof Number number) {
      return BigDecimal.valueOf(number.doubleValue());
    }
    if (value instanceof String s && !s.isBlank()) {
      try {
        return new BigDecimal(s.trim());
      } catch (NumberFormatException ex) {
        return null;
      }
    }
    return null;
  }

  private void autoSize(Sheet sheet, int columns) {
    for (int i = 0; i < columns; i++) {
      sheet.autoSizeColumn(i);
    }
  }

  private CellStyle buildTitleStyle(Workbook wb) {
    CellStyle style = wb.createCellStyle();
    Font font = wb.createFont();
    font.setBold(true);
    font.setFontHeightInPoints((short) 16);
    font.setColor(IndexedColors.DARK_BLUE.getIndex());
    style.setFont(font);
    return style;
  }

  private CellStyle buildHeaderStyle(Workbook wb) {
    CellStyle style = wb.createCellStyle();
    Font font = wb.createFont();
    font.setBold(true);
    font.setColor(IndexedColors.WHITE.getIndex());
    style.setFont(font);
    style.setFillForegroundColor(IndexedColors.TEAL.getIndex());
    style.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
    return style;
  }

  private CellStyle buildRedStyle(Workbook wb) {
    CellStyle style = wb.createCellStyle();
    Font font = wb.createFont();
    font.setColor(IndexedColors.RED.getIndex());
    font.setBold(true);
    style.setFont(font);
    return style;
  }

  private CellStyle buildSectionStyle(Workbook wb) {
    CellStyle style = wb.createCellStyle();
    Font font = wb.createFont();
    font.setBold(true);
    font.setColor(IndexedColors.DARK_GREEN.getIndex());
    style.setFont(font);
    return style;
  }
}
