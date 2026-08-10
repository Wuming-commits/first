package com.example.labrecords.service;

import com.example.labrecords.domain.Instrument;
import com.example.labrecords.domain.ParsedRecord;
import com.example.labrecords.domain.RawFile;
import com.example.labrecords.domain.Sample;
import com.example.labrecords.parser.InstrumentFileParser;
import com.example.labrecords.parser.ParseContext;
import com.example.labrecords.parser.ParsedRow;
import com.example.labrecords.parser.ParserRegistry;
import com.example.labrecords.repository.InstrumentRepository;
import com.example.labrecords.repository.ParsedRecordRepository;
import com.example.labrecords.repository.RawFileRepository;
import com.example.labrecords.repository.SampleRepository;
import com.example.labrecords.security.SecurityContextHelper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ImportService {
  private final InstrumentRepository instrumentRepository;
  private final SampleRepository sampleRepository;
  private final RawFileRepository rawFileRepository;
  private final ParsedRecordRepository parsedRecordRepository;
  private final FileStorageService fileStorageService;
  private final ParserRegistry parserRegistry;
  private final JsonService jsonService;
  private final ApiMapper mapper;
  private final AuditService auditService;

  public ImportService(
      InstrumentRepository instrumentRepository,
      SampleRepository sampleRepository,
      RawFileRepository rawFileRepository,
      ParsedRecordRepository parsedRecordRepository,
      FileStorageService fileStorageService,
      ParserRegistry parserRegistry,
      JsonService jsonService,
      ApiMapper mapper,
      AuditService auditService) {
    this.instrumentRepository = instrumentRepository;
    this.sampleRepository = sampleRepository;
    this.rawFileRepository = rawFileRepository;
    this.parsedRecordRepository = parsedRecordRepository;
    this.fileStorageService = fileStorageService;
    this.parserRegistry = parserRegistry;
    this.jsonService = jsonService;
    this.mapper = mapper;
    this.auditService = auditService;
  }

  @Transactional
  public Map<String, Object> importRawFile(
      MultipartFile multipartFile,
      String instrumentCode,
      String sampleCode,
      String methodName,
      String operator) {
    if (multipartFile.isEmpty()) {
      throw new IllegalArgumentException("Uploaded file is empty");
    }
    String actor = SecurityContextHelper.currentUsername();
    Instrument instrument = instrumentRepository.findByCode(instrumentCode)
        .orElseThrow(() -> new IllegalArgumentException("Instrument not found: " + instrumentCode));
    Sample sample = sampleRepository.findBySampleCode(sampleCode)
        .orElseGet(() -> createSample(sampleCode));

    FileStorageService.StoredFile storedFile;
    try {
      storedFile = fileStorageService.store(multipartFile);
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }

    RawFile rawFile = new RawFile();
    rawFile.setInstrument(instrument);
    rawFile.setSample(sample);
    rawFile.setOriginalName(multipartFile.getOriginalFilename() == null ? "upload.dat" : multipartFile.getOriginalFilename());
    rawFile.setStoragePath(storedFile.path().toString());
    rawFile.setSha256(storedFile.sha256());
    rawFileRepository.findTopBySha256OrderByCreatedAtAsc(storedFile.sha256()).ifPresent(rawFile::setDuplicateOfFile);
    rawFile.setEncoding("UTF-8");
    rawFile.setStatus("RECEIVED");
    rawFile.setCreatedBy(actor);
    RawFile savedFile = rawFileRepository.save(rawFile);

    List<ParsedRow> rows;
    try {
      InstrumentFileParser parser = parserRegistry.resolve(
          instrument.getParserKey(), savedFile.getOriginalName(), multipartFile.getContentType());
      rows = parser.parse(storedFile.path(), new ParseContext(instrument.getCode(), methodName));
    } catch (Exception ex) {
      savedFile.setStatus("PARSE_FAILED");
      savedFile.setErrorMessage(ex.getMessage());
      auditService.record(actor, "FILE_PARSE_FAILED", "rawFile", savedFile.getId(),
          Map.of("originalName", savedFile.getOriginalName(), "message", ex.getMessage()));
      return Map.of("file", mapper.rawFile(savedFile), "parsedRecords", List.of());
    }

    boolean hasWarnings = false;
    for (ParsedRow row : rows) {
      hasWarnings = hasWarnings || !row.warnings().isEmpty();
      ParsedRecord record = new ParsedRecord();
      record.setRawFile(savedFile);
      record.setRecordIndex(row.index());
      record.setRawJson(jsonService.write(row.rawFields()));
      record.setNormalizedJson(jsonService.write(row.normalizedFields()));
      record.setValidationJson(jsonService.write(Map.of("warnings", row.warnings())));
      parsedRecordRepository.save(record);
    }
    savedFile.setRowCount(rows.size());
    savedFile.setStatus(hasWarnings ? "PARSED_WITH_WARNINGS" : "PARSED");

    auditService.record(actor, "FILE_IMPORTED", "rawFile", savedFile.getId(),
        Map.of("instrumentCode", instrument.getCode(), "sampleCode", sample.getSampleCode(), "rowCount", rows.size()));
    return fileWithRecords(savedFile);
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> files() {
    return rawFileRepository.findAllByOrderByCreatedAtDesc().stream().map(mapper::rawFile).toList();
  }

  @Transactional(readOnly = true)
  public Map<String, Object> fileWithRecords(Long fileId) {
    RawFile file = rawFileRepository.findById(fileId)
        .orElseThrow(() -> new IllegalArgumentException("File not found: " + fileId));
    return fileWithRecords(file);
  }

  private Map<String, Object> fileWithRecords(RawFile file) {
    Map<String, Object> response = new LinkedHashMap<>();
    response.put("file", mapper.rawFile(file));
    response.put("parsedRecords", parsedRecordRepository.findByRawFile_IdOrderByRecordIndexAsc(file.getId())
        .stream()
        .map(mapper::parsedRecord)
        .toList());
    return response;
  }

  private Sample createSample(String sampleCode) {
    if (sampleCode == null || sampleCode.isBlank()) {
      throw new IllegalArgumentException("sampleCode is required");
    }
    Sample sample = new Sample();
    sample.setSampleCode(sampleCode);
    sample.setName(sampleCode);
    sample.setDescription("导入时自动创建的样品记录。");
    return sampleRepository.save(sample);
  }
}
