package com.example.labrecords.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

@Entity
@Table(
    name = "processing_templates",
    uniqueConstraints = @UniqueConstraint(columnNames = {"instrument_id", "method_name", "template_code"}))
public class ProcessingTemplate {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "instrument_id")
  private Instrument instrument;

  @Column(name = "method_name", nullable = false, length = 100)
  private String methodName;

  @Column(name = "template_code", nullable = false, length = 100)
  private String templateCode;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "current_version_id")
  private TemplateVersion currentVersion;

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

  public String getMethodName() {
    return methodName;
  }

  public void setMethodName(String methodName) {
    this.methodName = methodName;
  }

  public String getTemplateCode() {
    return templateCode;
  }

  public void setTemplateCode(String templateCode) {
    this.templateCode = templateCode;
  }

  public TemplateVersion getCurrentVersion() {
    return currentVersion;
  }

  public void setCurrentVersion(TemplateVersion currentVersion) {
    this.currentVersion = currentVersion;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
