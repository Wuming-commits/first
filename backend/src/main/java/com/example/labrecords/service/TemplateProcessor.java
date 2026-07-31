package com.example.labrecords.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class TemplateProcessor {
  public Map<String, Object> process(
      List<Map<String, Object>> normalizedRows,
      Map<String, Object> templateContent,
      Map<String, Object> runtimeParameters) {
    Map<String, Object> mergedParameters = new LinkedHashMap<>();
    Object templateParameters = templateContent.get("parameters");
    if (templateParameters instanceof Map<?, ?> map) {
      map.forEach((key, value) -> mergedParameters.put(String.valueOf(key), value));
    }
    if (runtimeParameters != null) {
      mergedParameters.putAll(runtimeParameters);
    }

    BigDecimal factor = decimal(mergedParameters.getOrDefault("calibrationFactor", 1));
    BigDecimal limit = decimal(mergedParameters.getOrDefault("concentrationLimit", 1));
    int scale = integer(mergedParameters.getOrDefault("roundingScale", 3));

    List<Map<String, Object>> rows = new ArrayList<>();
    int abnormalCount = 0;
    for (Map<String, Object> row : normalizedRows) {
      BigDecimal absorbance = decimal(row.get("absorbance"));
      BigDecimal blank = decimal(row.get("blank"));
      BigDecimal corrected = absorbance.subtract(blank).setScale(scale, RoundingMode.HALF_UP);
      BigDecimal concentration = corrected.multiply(factor).setScale(scale, RoundingMode.HALF_UP);
      boolean abnormal = corrected.compareTo(BigDecimal.ZERO) < 0 || concentration.compareTo(limit) > 0;
      abnormalCount += abnormal ? 1 : 0;

      Map<String, Object> output = new LinkedHashMap<>();
      output.put("sample_code", row.get("sample_code"));
      output.put("corrected_absorbance", corrected);
      output.put("concentration", concentration);
      output.put("unit", row.getOrDefault("unit", "AU"));
      output.put("abnormal", abnormal);
      output.put("source", row);
      rows.add(output);
    }

    Map<String, Object> summary = new LinkedHashMap<>();
    summary.put("rowCount", rows.size());
    summary.put("normalCount", rows.size() - abnormalCount);
    summary.put("abnormalCount", abnormalCount);

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("parameters", mergedParameters);
    result.put("formulas", templateContent.getOrDefault("formulas", Map.of()));
    result.put("rows", rows);
    result.put("summary", summary);
    return result;
  }

  private BigDecimal decimal(Object value) {
    if (value == null || value.toString().isBlank()) {
      return BigDecimal.ZERO;
    }
    if (value instanceof BigDecimal bigDecimal) {
      return bigDecimal;
    }
    if (value instanceof Number number) {
      return new BigDecimal(number.toString());
    }
    return new BigDecimal(value.toString().trim());
  }

  private int integer(Object value) {
    if (value instanceof Number number) {
      return number.intValue();
    }
    return Integer.parseInt(String.valueOf(value));
  }
}
