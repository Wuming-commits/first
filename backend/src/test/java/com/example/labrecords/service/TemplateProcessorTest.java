package com.example.labrecords.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TemplateProcessorTest {
  private final TemplateProcessor processor = new TemplateProcessor();

  @Test
  void appliesBlankCorrectionCalibrationRoundingAndAbnormalJudgement() {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("sample_code", "S-001");
    row.put("absorbance", new BigDecimal("0.457"));
    row.put("blank", new BigDecimal("0.012"));
    row.put("unit", "AU");

    Map<String, Object> parameters = new LinkedHashMap<>();
    parameters.put("calibrationFactor", 2);
    parameters.put("concentrationLimit", 0.5);
    parameters.put("roundingScale", 3);

    Map<String, Object> template = new LinkedHashMap<>();
    template.put("parameters", parameters);
    template.put("formulas", Map.of("concentration", "(absorbance - blank) * calibrationFactor"));

    Map<String, Object> result = processor.process(List.of(row), template, Map.of());
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> rows = (List<Map<String, Object>>) result.get("rows");
    @SuppressWarnings("unchecked")
    Map<String, Object> summary = (Map<String, Object>) result.get("summary");

    assertThat(rows).hasSize(1);
    assertThat(rows.get(0).get("corrected_absorbance")).isEqualTo(new BigDecimal("0.445"));
    assertThat(rows.get(0).get("concentration")).isEqualTo(new BigDecimal("0.890"));
    assertThat(rows.get(0).get("abnormal")).isEqualTo(true);
    assertThat(summary.get("abnormalCount")).isEqualTo(1);
  }
}
