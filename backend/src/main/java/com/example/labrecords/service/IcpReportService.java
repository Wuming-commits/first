package com.example.labrecords.service;

import com.example.labrecords.dto.IcpReportDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * ICP-OES（Sr/Si）报告构建器：跨行聚合与检出限格式化。
 *
 * <p>本服务承担所有「逐行模板引擎（{@code TemplateProcessor}）无法完成」的计算：
 * <ul>
 *   <li>空白校正 ρ = (ρ1 − ρ0)·f（ρ0 取程序空白均值，非正值/低于检出限按 0 处理，即「空白≈0」）；</li>
 *   <li>检测值 / 计算值 / 报告值，且低于检出限输出 {@code <DL} 字符串；</li>
 *   <li>平行样均值（同一样品与平行样的修约后计算值再平均）；</li>
 *   <li>标准点核查（STD-2 / STD-5 实测 vs 认证值、相对偏差 ≤ 允差）；</li>
 *   <li>加标回收率（(加标计算值 − 本底计算值) / 加标量）。</li>
 * </ul>
 * 输出严格遵循 PRD §7 / 设计文档 §7.2 的 resultJson 结构。
 */
@Service
public class IcpReportService {

  private static final List<String> ELEMENTS = List.of("Sr", "Si");
  private static final int DEFAULT_SCALE_SR = 2;
  private static final int DEFAULT_SCALE_SI = 1;
  private static final BigDecimal DEFAULT_DL_SR = new BigDecimal("0.04");
  private static final BigDecimal DEFAULT_DL_SI = new BigDecimal("0.52");
  private static final BigDecimal ZERO = BigDecimal.ZERO;
  private static final Pattern SAMPLE_NUMBER = Pattern.compile("26\\d{4,}");

  /**
   * 构建 ICP 报告。
   *
   * @param rows               归一化后的解析行（顺序即 CSV 行序）
   * @param templateContent    模板 contentJson（含 elements / certifiedValues / spikeAmounts 等）
   * @param detectionLimit      已解析完成的检出限（按优先级：参数 &gt; PDF &gt; 模板默认），key 为元素
   * @param detectionLimitSource 检出限来源：PARAMETER / PDF / TEMPLATE_FALLBACK
   * @param params             运行参数（可含 instrumentCode / dilutionFactor / k 等）
   */
  public Map<String, Object> build(
      List<Map<String, Object>> rows,
      Map<String, Object> templateContent,
      Map<String, Object> detectionLimit,
      String detectionLimitSource,
      Map<String, Object> params) {
    Map<String, Object> template = templateContent == null ? Map.of() : templateContent;
    Map<String, Object> parameters = params == null ? Map.of() : params;

    int scaleSr = scaleOf(template, "Sr");
    int scaleSi = scaleOf(template, "Si");
    Map<String, Integer> scale = Map.of("Sr", scaleSr, "Si", scaleSi);

    Map<String, BigDecimal> dl = new LinkedHashMap<>();
    for (String element : ELEMENTS) {
      BigDecimal value = detectionLimit == null ? null : toBigDecimal(detectionLimit.get(element));
      dl.put(element, value != null ? value : defaultDl(template, element));
    }

    BigDecimal f = toBigDecimal(parameters.get("dilutionFactor"));
    if (f == null) {
      f = toBigDecimal(template.get("dilutionFactorDefault"));
    }
    if (f == null) {
      f = BigDecimal.ONE;
    }

    // ---- 1. 按 sampleId 归并（保留原始顺序） ----
    Map<String, Map<String, Object>> sampleMap = new LinkedHashMap<>();
    for (Map<String, Object> row : rows) {
      String sampleId = String.valueOf(row.get("sampleId"));
      String type = String.valueOf(row.get("sampleType"));
      String element = String.valueOf(row.get("element"));
      BigDecimal measured = toBigDecimal(row.get("concentration"));
      Map<String, Object> entry = sampleMap.computeIfAbsent(sampleId,
          k -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", type);
            return m;
          });
      entry.put("type", type);
      entry.put(element, measured);
    }

    // ---- 2. 空白均值 ρ0（程序空白，排除加标空白 BLK+） ----
    Map<String, BigDecimal> rho0 = new LinkedHashMap<>();
    for (String element : ELEMENTS) {
      List<BigDecimal> values = new ArrayList<>();
      for (Map.Entry<String, Map<String, Object>> e : sampleMap.entrySet()) {
        Map<String, Object> entry = e.getValue();
        if ("blank".equals(entry.get("type")) && !e.getKey().contains("+")) {
          BigDecimal m = toBigDecimal(entry.get(element));
          if (m != null) {
            values.add(m);
          }
        }
      }
      BigDecimal mean = average(values);
      BigDecimal limit = dl.get(element);
      BigDecimal r = mean;
      if (r == null || r.signum() <= 0 || r.compareTo(limit) < 0) {
        r = ZERO;
      }
      rho0.put(element, r);
    }

    // ---- 3. 计算值 / 报告值（逐 sampleId·元素） ----
    for (Map<String, Object> entry : sampleMap.values()) {
      for (String element : ELEMENTS) {
        BigDecimal measured = toBigDecimal(entry.get(element));
        BigDecimal calculated = null;
        String reported = "";
        boolean below = false;
        if (measured != null) {
          calculated = measured.subtract(rho0.get(element)).multiply(f)
              .setScale(scale.get(element), RoundingMode.HALF_UP);
          BigDecimal limit = dl.get(element);
          below = calculated.abs().compareTo(limit) < 0;
          // 低于检出限：显示 DL 自身自然精度（如 0.52 → "<0.52"），不按元素修约位数截断。
          reported = below ? "<" + formatLimit(limit) : format(calculated, scale.get(element));
        }
        entry.put("calc_" + element, calculated);
        entry.put("rep_" + element, reported);
        entry.put("below_" + element, below);
      }
    }

    // ---- 4. 样品条目（保留原始顺序） ----
    List<IcpReportDto.SampleEntry> samples = new ArrayList<>();
    for (Map.Entry<String, Map<String, Object>> e : sampleMap.entrySet()) {
      Map<String, Object> entry = e.getValue();
      samples.add(new IcpReportDto.SampleEntry(
          e.getKey(),
          String.valueOf(entry.get("type")),
          elementValue(entry, "Sr", scale.get("Sr")),
          elementValue(entry, "Si", scale.get("Si"))));
    }

    // ---- 5. 平行样均值 ----
    List<IcpReportDto.ParallelMean> parallelMeans = buildParallelMeans(sampleMap, scale);

    // ---- 6. 标准点核查 ----
    List<IcpReportDto.StdCheck> stdChecks = buildStdChecks(rows, template);

    // ---- 7. 加标回收率（样品加标，本底为样品） ----
    List<IcpReportDto.Spike> spikes = buildSpikes(sampleMap, template);

    // ---- 7b. 空白加标回收率（BLK+，本底为未加标空白 BLK1/BLK2） ----
    List<IcpReportDto.Spike> blankSpikes = buildBlankSpikes(sampleMap, template);

    // ---- 8. 元信息 ----
    Map<String, Object> metadata = buildMetadata(template, scale, f, dl);

    IcpReportDto.Report report = new IcpReportDto.Report(
        stringOr(template.get("methodName"), "ICP_OES"),
        stringOr(parameters.get("instrumentCode"), "ICP-OES-001"),
        detectionLimitSource,
        dl,
        rho0,
        samples,
        parallelMeans,
        stdChecks,
        spikes,
        blankSpikes,
        metadata);
    return report.toMap();
  }

  private IcpReportDto.ElementValue elementValue(Map<String, Object> entry, String element, int scale) {
    BigDecimal measured = toBigDecimal(entry.get(element));
    if (measured == null) {
      return null;
    }
    BigDecimal calculated = toBigDecimal(entry.get("calc_" + element));
    String reported = String.valueOf(entry.get("rep_" + element));
    boolean below = Boolean.TRUE.equals(entry.get("below_" + element));
    return new IcpReportDto.ElementValue(measured, calculated, reported, below);
  }

  private List<IcpReportDto.ParallelMean> buildParallelMeans(
      Map<String, Map<String, Object>> sampleMap, Map<String, Integer> scale) {
    // 按样品号分组
    Map<String, List<Map<String, Object>>> byNumber = new LinkedHashMap<>();
    for (Map.Entry<String, Map<String, Object>> e : sampleMap.entrySet()) {
      String number = extractNumber(e.getKey());
      if (number == null) {
        continue;
      }
      byNumber.computeIfAbsent(number, k -> new ArrayList<>()).add(e.getValue());
    }
    List<IcpReportDto.ParallelMean> result = new ArrayList<>();
    for (Map.Entry<String, List<Map<String, Object>>> e : byNumber.entrySet()) {
      List<Map<String, Object>> group = e.getValue();
      boolean hasParallel = group.stream().anyMatch(g -> "parallel".equals(g.get("type")));
      if (!hasParallel) {
        continue;
      }
      String baseId = "W" + e.getKey();
      // 平行样均值仅对本底(sample)与平行样(parallel)求均值，加标(spike)不参与
      List<Map<String, Object>> replicates = group.stream()
          .filter(g -> !"spike".equals(g.get("type")))
          .toList();
      Map<String, Object> srMean = averageCalculated(replicates, "Sr", scale.get("Sr"));
      Map<String, Object> siMean = averageCalculated(replicates, "Si", scale.get("Si"));
      result.add(new IcpReportDto.ParallelMean(
          baseId,
          meanElementValue(srMean, scale.get("Sr")),
          meanElementValue(siMean, scale.get("Si"))));
    }
    return result;
  }

  /** 计算同组（本底 + 平行样）修约后计算值的均值。 */
  private Map<String, Object> averageCalculated(List<Map<String, Object>> group, String element, int scale) {
    List<BigDecimal> values = new ArrayList<>();
    for (Map<String, Object> g : group) {
      BigDecimal c = toBigDecimal(g.get("calc_" + element));
      if (c != null) {
        values.add(c);
      }
    }
    BigDecimal mean = average(values);
    Map<String, Object> map = new LinkedHashMap<>();
    if (mean != null) {
      mean = mean.setScale(scale, RoundingMode.HALF_UP);
    }
    map.put("mean", mean);
    return map;
  }

  private IcpReportDto.ElementValue meanElementValue(Map<String, Object> meanMap, int scale) {
    BigDecimal mean = toBigDecimal(meanMap.get("mean"));
    if (mean == null) {
      return null;
    }
    return new IcpReportDto.ElementValue(null, mean, format(mean, scale), false);
  }

  @SuppressWarnings("unchecked")
  private List<IcpReportDto.StdCheck> buildStdChecks(List<Map<String, Object>> rows, Map<String, Object> template) {
    List<IcpReportDto.StdCheck> result = new ArrayList<>();
    Object certifiedObj = template.get("certifiedValues");
    if (!(certifiedObj instanceof Map<?, ?> certified)) {
      return result;
    }
    double tolerance = toDouble(template.get("stdTolerance"), 0.10);
    for (Map.Entry<String, Object> stdEntry : ((Map<String, Object>) certified).entrySet()) {
      String std = stdEntry.getKey();
      Object elemObj = stdEntry.getValue();
      if (!(elemObj instanceof Map<?, ?> elemMap)) {
        continue;
      }
      Map<String, Object> elements = (Map<String, Object>) elemMap;
      for (String element : ELEMENTS) {
        List<BigDecimal> measuredList = new ArrayList<>();
        for (Map<String, Object> row : rows) {
          String sampleId = String.valueOf(row.get("sampleId")).toUpperCase(Locale.ROOT);
          if (sampleId.contains(std.toUpperCase(Locale.ROOT))
              && element.equals(String.valueOf(row.get("element")))) {
            BigDecimal m = toBigDecimal(row.get("concentration"));
            if (m != null) {
              measuredList.add(m);
            }
          }
        }
        if (measuredList.isEmpty()) {
          continue;
        }
        BigDecimal measured = average(measuredList);
        BigDecimal certifiedValue = toBigDecimal(elements.get(element));
        if (certifiedValue == null || certifiedValue.signum() == 0) {
          continue;
        }
        BigDecimal relDev = measured.subtract(certifiedValue)
            .divide(certifiedValue, 6, RoundingMode.HALF_UP);
        boolean pass = relDev.abs().compareTo(BigDecimal.valueOf(tolerance)) <= 0;
        result.add(new IcpReportDto.StdCheck(
            std, element, measured, certifiedValue, relDev, pass, tolerance));
      }
    }
    return result;
  }

  @SuppressWarnings("unchecked")
  private List<IcpReportDto.Spike> buildSpikes(
      Map<String, Map<String, Object>> sampleMap, Map<String, Object> template) {
    List<IcpReportDto.Spike> result = new ArrayList<>();
    Object spikeObj = template.get("spikeAmounts");
    Map<String, Object> spikeAmounts = spikeObj instanceof Map<?, ?> m
        ? (Map<String, Object>) m : Map.of();
    List<BigDecimal> range = toBigDecimalList(template.get("spikeRecoveryRange"));
    BigDecimal low = range.size() >= 2 ? range.get(0) : new BigDecimal("0.8");
    BigDecimal high = range.size() >= 2 ? range.get(1) : new BigDecimal("1.2");

    for (Map.Entry<String, Map<String, Object>> e : sampleMap.entrySet()) {
      Map<String, Object> entry = e.getValue();
      if (!"spike".equals(entry.get("type"))) {
        continue;
      }
      String sampleId = e.getKey();
      String number = extractNumber(sampleId);
      for (String element : ELEMENTS) {
        BigDecimal spikeCalc = toBigDecimal(entry.get("calc_" + element));
        BigDecimal amount = toBigDecimal(spikeAmounts.get(element));
        if (spikeCalc == null || amount == null || amount.signum() == 0) {
          continue;
        }
        BigDecimal baseCalc = findBaseCalculated(sampleMap, number, element);
        if (baseCalc == null) {
          continue;
        }
        BigDecimal recovery = spikeCalc.subtract(baseCalc).divide(amount, 6, RoundingMode.HALF_UP);
        boolean pass = recovery.compareTo(low) >= 0 && recovery.compareTo(high) <= 0;
        result.add(new IcpReportDto.Spike(sampleId, element, spikeCalc, recovery.doubleValue(), pass));
      }
    }
    return result;
  }

  /**
   * 空白加标回收率（BLK+）：与样品加标使用同一公式
   * recovery = (加标空白计算值 − 未加标空白均值) / 加标量。
   *
   * <p>本底取「未加标空白」（type=blank 且 sampleId 不含 "+"，即 BLK1/BLK2）各元素 calc_ 的均值；
   * 与 {@link #buildSpikes} 的区别仅在本底是空白而非样品，故单列方法、不改动既有 buildSpikes。
   */
  @SuppressWarnings("unchecked")
  private List<IcpReportDto.Spike> buildBlankSpikes(
      Map<String, Map<String, Object>> sampleMap, Map<String, Object> template) {
    List<IcpReportDto.Spike> result = new ArrayList<>();
    Object spikeObj = template.get("spikeAmounts");
    Map<String, Object> spikeAmounts = spikeObj instanceof Map<?, ?> m
        ? (Map<String, Object>) m : Map.of();
    List<BigDecimal> range = toBigDecimalList(template.get("spikeRecoveryRange"));
    BigDecimal low = range.size() >= 2 ? range.get(0) : new BigDecimal("0.8");
    BigDecimal high = range.size() >= 2 ? range.get(1) : new BigDecimal("1.2");

    // 未加标空白（BLK1/BLK2）的 per-element calc_ 均值 → baseCalc（无则记 0）
    Map<String, BigDecimal> baseCalc = new LinkedHashMap<>();
    for (String element : ELEMENTS) {
      List<BigDecimal> values = new ArrayList<>();
      for (Map.Entry<String, Map<String, Object>> e : sampleMap.entrySet()) {
        Map<String, Object> entry = e.getValue();
        if ("blank".equals(entry.get("type")) && !e.getKey().contains("+")) {
          BigDecimal c = toBigDecimal(entry.get("calc_" + element));
          if (c != null) {
            values.add(c);
          }
        }
      }
      BigDecimal mean = average(values);
      baseCalc.put(element, mean != null ? mean : ZERO);
    }

    // 加标空白（BLK+）：逐样品·元素计算回收率（空白本底）
    for (Map.Entry<String, Map<String, Object>> e : sampleMap.entrySet()) {
      Map<String, Object> entry = e.getValue();
      if (!"blank".equals(entry.get("type")) || !e.getKey().contains("+")) {
        continue;
      }
      String sampleId = e.getKey();
      for (String element : ELEMENTS) {
        BigDecimal blkPlusCalc = toBigDecimal(entry.get("calc_" + element));
        BigDecimal amount = toBigDecimal(spikeAmounts.get(element));
        if (blkPlusCalc == null || amount == null || amount.signum() == 0) {
          continue;
        }
        BigDecimal base = baseCalc.get(element); // 已保证非 null（ZERO 兜底）
        BigDecimal recovery = blkPlusCalc.subtract(base).divide(amount, 6, RoundingMode.HALF_UP);
        boolean pass = recovery.compareTo(low) >= 0 && recovery.compareTo(high) <= 0;
        result.add(new IcpReportDto.Spike(sampleId, element, blkPlusCalc, recovery.doubleValue(), pass, "blank"));
      }
    }
    return result;
  }

  private BigDecimal findBaseCalculated(
      Map<String, Map<String, Object>> sampleMap, String number, String element) {
    BigDecimal fromSample = null;
    BigDecimal fromParallel = null;
    for (Map.Entry<String, Map<String, Object>> e : sampleMap.entrySet()) {
      Map<String, Object> entry = e.getValue();
      String entryNumber = extractNumber(e.getKey());
      if (entryNumber == null || !entryNumber.equals(number)) {
        continue;
      }
      if ("sample".equals(entry.get("type"))) {
        BigDecimal c = toBigDecimal(entry.get("calc_" + element));
        if (c != null) {
          fromSample = c;
        }
      } else if ("parallel".equals(entry.get("type"))) {
        BigDecimal c = toBigDecimal(entry.get("calc_" + element));
        if (c != null) {
          fromParallel = c;
        }
      }
    }
    return fromSample != null ? fromSample : fromParallel;
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> buildMetadata(
      Map<String, Object> template, Map<String, Integer> scale, BigDecimal f, Map<String, BigDecimal> dl) {
    Map<String, Object> metadata = new LinkedHashMap<>();
    Object calibrationObj = template.get("calibration");
    Map<String, Object> calibration = calibrationObj instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    metadata.put("workCurve", calibration.getOrDefault("workCurve", ""));
    metadata.put("calibrationEquation", calibration.getOrDefault("calibrationEquation", ""));
    metadata.put("k", toBigDecimal(template.get("k"), 3).intValue());
    metadata.put("dilutionFactor", f);
    metadata.put("roundingScale", scale);
    metadata.put("defaultDetectionLimit", Map.of("Sr", defaultDl(template, "Sr"), "Si", defaultDl(template, "Si")));
    metadata.put("certifiedValues", template.getOrDefault("certifiedValues", Map.of()));
    metadata.put("spikeAmounts", template.getOrDefault("spikeAmounts", Map.of()));
    metadata.put("blankSelection", template.getOrDefault("blankSelection", List.of("BLK1", "BLK2", "BLK+")));
    metadata.put("detectionLimit", dl);
    return metadata;
  }

  // ---------------- 工具方法 ----------------

  private int scaleOf(Map<String, Object> template, String element) {
    Map<String, Object> cfg = elementConfig(template, element);
    if (cfg != null) {
      Integer s = toInt(cfg.get("roundingScale"));
      if (s != null) {
        return s;
      }
    }
    return "Sr".equals(element) ? DEFAULT_SCALE_SR : DEFAULT_SCALE_SI;
  }

  private BigDecimal defaultDl(Map<String, Object> template, String element) {
    Map<String, Object> cfg = elementConfig(template, element);
    if (cfg != null) {
      BigDecimal d = toBigDecimal(cfg.get("defaultDetectionLimit"));
      if (d != null) {
        return d;
      }
    }
    return "Sr".equals(element) ? DEFAULT_DL_SR : DEFAULT_DL_SI;
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> elementConfig(Map<String, Object> template, String element) {
    Object elementsObj = template.get("elements");
    if (elementsObj instanceof List<?> list) {
      for (Object o : list) {
        if (o instanceof Map<?, ?> m) {
          Map<String, Object> map = (Map<String, Object>) m;
          if (element.equals(String.valueOf(map.get("element")))) {
            return map;
          }
        }
      }
    }
    return null;
  }

  private String extractNumber(String id) {
    if (id == null) {
      return null;
    }
    Matcher matcher = SAMPLE_NUMBER.matcher(id);
    return matcher.find() ? matcher.group() : null;
  }

  private BigDecimal average(List<BigDecimal> values) {
    if (values == null || values.isEmpty()) {
      return null;
    }
    BigDecimal sum = ZERO;
    for (BigDecimal v : values) {
      sum = sum.add(v);
    }
    return sum.divide(BigDecimal.valueOf(values.size()), 10, RoundingMode.HALF_UP);
  }

  /** 数值格式化：修约到指定位数并去除多余的尾随零（如 12.0 → "12"）。 */
  private String format(BigDecimal value, int scale) {
    if (value == null) {
      return "";
    }
    return value.setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
  }

  /** 检出限格式化：按自然精度显示（不强制元素修约位数），如 0.52 → "0.52"、0.04 → "0.04"。 */
  private String formatLimit(BigDecimal value) {
    if (value == null) {
      return "";
    }
    return value.stripTrailingZeros().toPlainString();
  }

  private BigDecimal toBigDecimal(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof BigDecimal bigDecimal) {
      return bigDecimal;
    }
    if (value instanceof Number number) {
      return new BigDecimal(number.toString());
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

  private BigDecimal toBigDecimal(Object value, double fallback) {
    BigDecimal result = toBigDecimal(value);
    return result != null ? result : BigDecimal.valueOf(fallback);
  }

  private Integer toInt(Object value) {
    BigDecimal bd = toBigDecimal(value);
    return bd != null ? bd.intValue() : null;
  }

  private double toDouble(Object value, double fallback) {
    BigDecimal bd = toBigDecimal(value);
    return bd != null ? bd.doubleValue() : fallback;
  }

  @SuppressWarnings("unchecked")
  private List<BigDecimal> toBigDecimalList(Object value) {
    List<BigDecimal> result = new ArrayList<>();
    if (value instanceof List<?> list) {
      for (Object o : list) {
        BigDecimal bd = toBigDecimal(o);
        if (bd != null) {
          result.add(bd);
        }
      }
    }
    return result;
  }

  private String stringOr(Object value, String fallback) {
    return value == null ? fallback : String.valueOf(value);
  }
}
