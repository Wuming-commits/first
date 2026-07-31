package com.example.labrecords.parser;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

@Component
public class CsvInstrumentFileParser implements InstrumentFileParser {
  private final TableNormalizer normalizer;

  public CsvInstrumentFileParser(TableNormalizer normalizer) {
    this.normalizer = normalizer;
  }

  @Override
  public boolean supports(String parserKey, String filename, String contentType) {
    return "csv_table".equals(parserKey)
        || extension(filename).equals("csv")
        || (contentType != null && contentType.contains("csv"));
  }

  @Override
  public List<ParsedRow> parse(Path file, ParseContext context) throws IOException {
    try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8);
        CSVParser parser = CSVFormat.DEFAULT.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setTrim(true)
            .build()
            .parse(reader)) {
      List<ParsedRow> rows = new ArrayList<>();
      for (CSVRecord record : parser) {
        Map<String, String> raw = new LinkedHashMap<>();
        parser.getHeaderMap().keySet().forEach(header -> raw.put(header, record.get(header)));
        rows.add(normalizer.normalize((int) record.getRecordNumber(), raw));
      }
      return rows;
    }
  }

  private String extension(String filename) {
    int index = filename == null ? -1 : filename.lastIndexOf('.');
    return index < 0 ? "" : filename.substring(index + 1).toLowerCase(Locale.ROOT);
  }
}
