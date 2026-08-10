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
  void executesTemplateFormulasWithRoundingAndAbnormalJudgement() {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("sample_code", "S-001");
    row.put("absorbance", new BigDecimal("0.457"));
    row.put("blank", new BigDecimal("0.012"));
    row.put("unit", "AU");

    Map<String, Object> parameters = new LinkedHashMap<>();
    parameters.put("calibrationFactor", 2);
    parameters.put("concentrationLimit", 0.5);
    parameters.put("roundingScale", 3);

    Map<String, Object> formulas = new LinkedHashMap<>();
    formulas.put("corrected_absorbance", "absorbance - blank");
    formulas.put("concentration", "corrected_absorbance * calibrationFactor");

    Map<String, Object> template = new LinkedHashMap<>();
    template.put("parameters", parameters);
    template.put("formulas", formulas);
    template.put("outputFields", List.of("sample_code", "corrected_absorbance", "concentration", "unit", "abnormal"));
    template.put("steps", List.of("field_filter", "blank_correction", "calibration", "rounding", "abnormal_judgement"));
    template.put("abnormalExpression", "corrected_absorbance < 0 || concentration > concentrationLimit");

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

  @Test
  void appliesOptionalUnitConversionBeforeFormulas() {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("sample_code", "S-002");
    row.put("absorbance", new BigDecimal("0.200"));
    row.put("blank", new BigDecimal("0.000"));
    row.put("unit", "mA");

    Map<String, Object> parameters = new LinkedHashMap<>();
    parameters.put("calibrationFactor", 1);
    parameters.put("concentrationLimit", 100);
    parameters.put("roundingScale", 3);

    Map<String, Object> formulas = new LinkedHashMap<>();
    formulas.put("corrected_absorbance", "absorbance - blank");
    formulas.put("concentration", "corrected_absorbance * calibrationFactor");

    Map<String, Object> conversions = new LinkedHashMap<>();
    conversions.put("field", "absorbance");
    conversions.put("from", "mA");
    conversions.put("to", "A");
    conversions.put("factor", new BigDecimal("0.001"));

    Map<String, Object> template = new LinkedHashMap<>();
    template.put("parameters", parameters);
    template.put("formulas", formulas);
    template.put("outputFields", List.of("sample_code", "corrected_absorbance", "concentration", "unit", "abnormal"));
    template.put("steps", List.of("rounding"));
    template.put("unitConversions", List.of(conversions));

    Map<String, Object> result = processor.process(List.of(row), template, Map.of());
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> rows = (List<Map<String, Object>>) result.get("rows");

    assertThat(rows.get(0).get("corrected_absorbance")).isEqualTo(new BigDecimal("0.000"));
    assertThat(rows.get(0).get("abnormal")).isEqualTo(false);
  }
}
