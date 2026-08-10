package com.example.labrecords.dto;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ICP 报告结构载体（与 PRD §7 / 设计文档 §7.2 的 resultJson 一一对应）。
 *
 * <p>作为报告构建（{@code IcpReportService}）与导出（{@code IcpReportExcelExporter}）之间的
 * 类型安全中间模型：{@link Report#toMap()} 序列化为落库用的 resultJson；导出器再据此渲染多 sheet xlsx。
 */
public final class IcpReportDto {

  public record ElementValue(
      BigDecimal measured, BigDecimal calculated, String reported, boolean belowDetection) {
    public Map<String, Object> toMap() {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("measured", measured);
      map.put("calculated", calculated);
      map.put("reported", reported);
      map.put("belowDetection", belowDetection);
      return map;
    }
  }

  public record SampleEntry(
      String sampleId, String type, ElementValue sr, ElementValue si) {
    public Map<String, Object> toMap() {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("sampleId", sampleId);
      map.put("type", type);
      map.put("Sr", sr == null ? null : sr.toMap());
      map.put("Si", si == null ? null : si.toMap());
      return map;
    }
  }

  public record ParallelMean(String baseId, ElementValue sr, ElementValue si) {
    public Map<String, Object> toMap() {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("baseId", baseId);
      map.put("Sr", sr == null ? null : sr.toMap());
      map.put("Si", si == null ? null : si.toMap());
      return map;
    }
  }

  public record StdCheck(
      String std, String element, BigDecimal measured, BigDecimal certified,
      BigDecimal relDev, boolean pass, double tolerance) {
    public Map<String, Object> toMap() {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("std", std);
      map.put("element", element);
      map.put("measured", measured);
      map.put("certified", certified);
      map.put("relDev", relDev);
      map.put("pass", pass);
      map.put("tolerance", tolerance);
      return map;
    }
  }

  public record Spike(
      String sampleId, String element, BigDecimal spiked, double recovery, boolean pass, String kind) {
    /** 兼容既有调用（样品加标回收率），默认 kind="sample"。 */
    public Spike(String sampleId, String element, BigDecimal spiked, double recovery, boolean pass) {
      this(sampleId, element, spiked, recovery, pass, "sample");
    }

    public Map<String, Object> toMap() {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("sampleId", sampleId);
      map.put("element", element);
      map.put("spiked", spiked);
      map.put("recovery", recovery);
      map.put("pass", pass);
      map.put("kind", kind);
      return map;
    }
  }

  public record Report(
      String method,
      String instrument,
      String detectionLimitSource,
      Map<String, BigDecimal> detectionLimit,
      Map<String, BigDecimal> blank,
      List<SampleEntry> samples,
      List<ParallelMean> parallelMeans,
      List<StdCheck> stdChecks,
      List<Spike> spikes,
      List<Spike> blankSpikes,
      Map<String, Object> metadata) {
    public Map<String, Object> toMap() {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("method", method);
      map.put("instrument", instrument);
      map.put("detectionLimitSource", detectionLimitSource);
      map.put("detectionLimit", detectionLimit);
      map.put("blank", blank);
      map.put("samples", samples.stream().map(SampleEntry::toMap).toList());
      map.put("parallelMeans", parallelMeans.stream().map(ParallelMean::toMap).toList());
      map.put("stdChecks", stdChecks.stream().map(StdCheck::toMap).toList());
      map.put("spikes", spikes.stream().map(Spike::toMap).toList());
      map.put("blankSpikes", blankSpikes.stream().map(Spike::toMap).toList());
      map.put("metadata", metadata);
      return map;
    }
  }
}
