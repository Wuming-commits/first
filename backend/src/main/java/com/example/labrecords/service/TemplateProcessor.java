package com.example.labrecords.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.jexl3.JexlBuilder;
import org.apache.commons.jexl3.JexlContext;
import org.apache.commons.jexl3.JexlEngine;
import org.apache.commons.jexl3.JexlExpression;
import org.apache.commons.jexl3.MapContext;
import org.springframework.stereotype.Service;

/**
 * 受控、可配置的处理模板引擎。
 * 模板（TemplateVersion.contentJson）约定字段：
 * - inputFields(List): 期望的输入字段（仅用于展示/校验，计算时以归一化行实际字段为准）。
 * - parameters(Map): 默认参数，可被运行参数覆盖。
 * - formulas(Map<String,String>): 计算表达式，变量来自归一化字段与参数；支持链式（后者可引用前者）。
 * - outputFields(List): 结果行输出字段顺序；其中 "abnormal" 由异常判断规则生成。
 * - steps(List): 处理步骤开关，支持 "rounding"（结果修约）与 "abnormal_judgement"（异常判断）。
 * - abnormalExpression(可选): 异常判定布尔表达式；缺省按 "任一 corrected* 字段<0 或 concentration>concentrationLimit"。
 * - unitConversions(可选): [{field, from, to, factor}] 列表，当行 unit==from 时对 field 做单位换算。
 */
@Service
public class TemplateProcessor {
  private final JexlEngine jexlEngine;

  public TemplateProcessor() {
    this.jexlEngine = new JexlBuilder().strict(true).create();
  }

  @SuppressWarnings("unchecked")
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

    Map<String, Object> formulas = asMap(templateContent.get("formulas"));
    List<String> outputFields = asListOfStrings(templateContent.get("outputFields"));
    List<String> steps = asListOfStrings(templateContent.get("steps"));
    boolean doRounding = steps.contains("rounding");
    boolean doAbnormal = steps.contains("abnormal_judgement");
    int scale = integer(mergedParameters.getOrDefault("roundingScale", 3));
    BigDecimal concentrationLimit = decimal(mergedParameters.getOrDefault("concentrationLimit", 1));
    List<Map<String, Object>> unitConversions = asList(templateContent.get("unitConversions"));
    String abnormalExpression = asString(templateContent.get("abnormalExpression"));

    List<Map<String, Object>> rows = new ArrayList<>();
    int abnormalCount = 0;
    for (Map<String, Object> normalized : normalizedRows) {
      Map<String, Object> scope = new LinkedHashMap<>(normalized);
      scope.putAll(mergedParameters);

      applyUnitConversions(scope, unitConversions);

      Map<String, Object> computed = new LinkedHashMap<>();
      for (Map.Entry<String, Object> entry : formulas.entrySet()) {
        String expressionText = String.valueOf(entry.getValue());
        BigDecimal value = evaluateNumeric(expressionText, scope);
        if (doRounding) {
          value = value.setScale(scale, RoundingMode.HALF_UP);
        }
        computed.put(entry.getKey(), value);
        scope.put(entry.getKey(), value);
      }

      Map<String, Object> output = new LinkedHashMap<>();
      for (String field : outputFields) {
        if ("abnormal".equals(field)) {
          continue;
        }
        if (computed.containsKey(field)) {
          output.put(field, computed.get(field));
        } else if (scope.containsKey(field)) {
          output.put(field, scope.get(field));
        } else {
          output.put(field, null);
        }
      }

      boolean abnormal = false;
      if (doAbnormal) {
        if (abnormalExpression != null && !abnormalExpression.isBlank()) {
          abnormal = evaluateBoolean(abnormalExpression, scope);
        } else {
          abnormal = defaultAbnormal(computed, concentrationLimit);
        }
      }
      output.put("abnormal", abnormal);
      output.put("source", normalized);
      if (abnormal) {
        abnormalCount++;
      }
      rows.add(output);
    }

    Map<String, Object> summary = new LinkedHashMap<>();
    summary.put("rowCount", rows.size());
    summary.put("normalCount", rows.size() - abnormalCount);
    summary.put("abnormalCount", abnormalCount);

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("parameters", mergedParameters);
    result.put("formulas", formulas.keySet());
    result.put("rows", rows);
    result.put("summary", summary);
    return result;
  }

  @SuppressWarnings("unchecked")
  private void applyUnitConversions(Map<String, Object> scope, List<Map<String, Object>> conversions) {
    if (conversions == null) {
      return;
    }
    Object rowUnit = scope.get("unit");
    for (Map<String, Object> conversion : conversions) {
      String field = asString(conversion.get("field"));
      String from = asString(conversion.get("from"));
      if (field == null || from == null || rowUnit == null) {
        continue;
      }
      if (!from.equalsIgnoreCase(String.valueOf(rowUnit))) {
        continue;
      }
      Object value = scope.get(field);
      if (!(value instanceof BigDecimal number)) {
        continue;
      }
      BigDecimal factor = decimal(conversion.get("factor"));
      if (factor.signum() == 0) {
        continue;
      }
      scope.put(field, number.multiply(factor));
    }
  }

  private boolean defaultAbnormal(Map<String, Object> computed, BigDecimal concentrationLimit) {
    for (Map.Entry<String, Object> entry : computed.entrySet()) {
      if (entry.getKey().startsWith("corrected") && entry.getValue() instanceof BigDecimal value && value.signum() < 0) {
        return true;
      }
    }
    Object concentration = computed.get("concentration");
    return concentration instanceof BigDecimal value && value.compareTo(concentrationLimit) > 0;
  }

  private BigDecimal evaluateNumeric(String expressionText, Map<String, Object> scope) {
    try {
      JexlExpression expression = jexlEngine.createExpression(expressionText);
      JexlContext context = new MapContext(scope);
      Object result = expression.evaluate(context);
      return decimal(result);
    } catch (Exception ex) {
      throw new IllegalStateException("模板公式求值失败: " + expressionText + " (" + ex.getMessage() + ")", ex);
    }
  }

  private boolean evaluateBoolean(String expressionText, Map<String, Object> scope) {
    try {
      JexlExpression expression = jexlEngine.createExpression(expressionText);
      JexlContext context = new MapContext(scope);
      Object result = expression.evaluate(context);
      return Boolean.TRUE.equals(result);
    } catch (Exception ex) {
      throw new IllegalStateException("异常判断表达式求值失败: " + expressionText + " (" + ex.getMessage() + ")", ex);
    }
  }

  private BigDecimal decimal(Object value) {
    if (value == null || (value instanceof String s && s.isBlank())) {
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

  @SuppressWarnings("unchecked")
  private Map<String, Object> asMap(Object value) {
    return value instanceof Map<?, ?> map ? (Map<String, Object>) map : new LinkedHashMap<>();
  }

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> asList(Object value) {
    return value instanceof List<?> list ? (List<Map<String, Object>>) list : new ArrayList<>();
  }

  private List<String> asListOfStrings(Object value) {
    List<String> result = new ArrayList<>();
    if (value instanceof List<?> list) {
      for (Object item : list) {
        if (item != null) {
          result.add(String.valueOf(item));
        }
      }
    }
    return result;
  }

  private String asString(Object value) {
    return value == null ? null : value.toString();
  }
}
