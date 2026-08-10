package com.example.labrecords.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * 参考数据源留痕实体（可选）：记录液相标准差 PDF 的提取结果，便于追溯。
 *
 * <p>核心处理链路不依赖该实体的持久化（PDF 解析结果经响应返回、再经参数传入 process）；
 * 此处仅做留痕，启用 {@code ddl-auto=update} 自动建表。
 */
@Entity
@Table(name = "reference_data")
public class ReferenceData {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "instrument_id")
  private Instrument instrument;

  @Column(length = 20)
  private String element;

  @Column(length = 40)
  private String dataType = "LIQUID_STD_SD";

  @Column(precision = 18, scale = 8)
  private BigDecimal sdValue;

  @Column(precision = 18, scale = 8)
  private BigDecimal detectionLimit;

  @Column(name = "source_file_id")
  private Long sourceFileId;

  @Column(nullable = false)
  private boolean fallback;

  @Lob
  @Column
  private String rawText;

  @Column(nullable = false, length = 100)
  private String createdBy;

  @Column(nullable = false)
  private Instant createdAt = Instant.now();

  public Long getId() {
    return id;
  }

  public Instrument getInstrument() {
    return instrument;
  }

  public void setInstrument(Instrument instrument) {
    this.instrument = instrument;
  }

  public String getElement() {
    return element;
  }

  public void setElement(String element) {
    this.element = element;
  }

  public String getDataType() {
    return dataType;
  }

  public void setDataType(String dataType) {
    this.dataType = dataType;
  }

  public BigDecimal getSdValue() {
    return sdValue;
  }

  public void setSdValue(BigDecimal sdValue) {
    this.sdValue = sdValue;
  }

  public BigDecimal getDetectionLimit() {
    return detectionLimit;
  }

  public void setDetectionLimit(BigDecimal detectionLimit) {
    this.detectionLimit = detectionLimit;
  }

  public Long getSourceFileId() {
    return sourceFileId;
  }

  public void setSourceFileId(Long sourceFileId) {
    this.sourceFileId = sourceFileId;
  }

  public boolean isFallback() {
    return fallback;
  }

  public void setFallback(boolean fallback) {
    this.fallback = fallback;
  }

  public String getRawText() {
    return rawText;
  }

  public void setRawText(String rawText) {
    this.rawText = rawText;
  }

  public String getCreatedBy() {
    return createdBy;
  }

  public void setCreatedBy(String createdBy) {
    this.createdBy = createdBy;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
