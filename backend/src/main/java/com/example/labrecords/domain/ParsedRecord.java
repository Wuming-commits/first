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
import java.time.Instant;

@Entity
@Table(name = "parsed_records")
public class ParsedRecord {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "file_id")
  private RawFile rawFile;

  @Column(nullable = false)
  private int recordIndex;

  @Lob
  @Column(nullable = false)
  private String rawJson;

  @Lob
  @Column(nullable = false)
  private String normalizedJson;

  @Lob
  @Column(nullable = false)
  private String validationJson;

  @Column(nullable = false)
  private Instant createdAt = Instant.now();

  public Long getId() {
    return id;
  }

  public RawFile getRawFile() {
    return rawFile;
  }

  public void setRawFile(RawFile rawFile) {
    this.rawFile = rawFile;
  }

  public int getRecordIndex() {
    return recordIndex;
  }

  public void setRecordIndex(int recordIndex) {
    this.recordIndex = recordIndex;
  }

  public String getRawJson() {
    return rawJson;
  }

  public void setRawJson(String rawJson) {
    this.rawJson = rawJson;
  }

  public String getNormalizedJson() {
    return normalizedJson;
  }

  public void setNormalizedJson(String normalizedJson) {
    this.normalizedJson = normalizedJson;
  }

  public String getValidationJson() {
    return validationJson;
  }

  public void setValidationJson(String validationJson) {
    this.validationJson = validationJson;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
