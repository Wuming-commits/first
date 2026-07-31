package com.example.labrecords.parser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class TableNormalizer {
  public ParsedRow normalize(int index, Map<String, String> rawFields) {
    Map<String, String> cleaned = new LinkedHashMap<>();
    rawFields.forEach((key, value) -> cleaned.put(normalizeKey(key), value == null ? "" : value.trim()));

    Map<String, Object> normalized = new LinkedHashMap<>();
    List<String> warnings = new ArrayList<>();

    copyString(cleaned, normalized, "sample_code", warnings, true);
    copyDecimal(cleaned, normalized, "absorbance", warnings, true);
    copyDecimal(cleaned, normalized, "blank", warnings, true);
    copyString(cleaned, normalized, "unit", warnings, true);

    for (Map.Entry<String, String> entry : cleaned.entrySet()) {
      normalized.putIfAbsent(entry.getKey(), entry.getValue());
    }

    Object unit = normalized.get("unit");
    if (unit != null && !"AU".equalsIgnoreCase(unit.toString())) {
      warnings.add("unit expected AU but was " + unit);
    }

    return new ParsedRow(index, cleaned, normalized, warnings);
  }

  private void copyString(
      Map<String, String> source,
      Map<String, Object> target,
      String field,
      List<String> warnings,
      boolean required) {
    String value = source.get(field);
    if ((value == null || value.isBlank()) && required) {
      warnings.add("missing required field " + field);
      return;
    }
    if (value != null) {
      target.put(field, value);
    }
  }

  private void copyDecimal(
      Map<String, String> source,
      Map<String, Object> target,
      String field,
      List<String> warnings,
      boolean required) {
    String value = source.get(field);
    if ((value == null || value.isBlank()) && required) {
      warnings.add("missing required field " + field);
      return;
    }
    if (value == null || value.isBlank()) {
      return;
    }
    try {
      target.put(field, new BigDecimal(value));
    } catch (NumberFormatException ex) {
      warnings.add("field " + field + " is not numeric: " + value);
      target.put(field, value);
    }
  }

  public String normalizeKey(String value) {
    return value == null
        ? ""
        : value.trim().toLowerCase(Locale.ROOT).replace(" ", "_").replace("-", "_");
  }
}
