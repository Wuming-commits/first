package com.example.labrecords.parser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class TxtInstrumentFileParser implements InstrumentFileParser {
  private final TableNormalizer normalizer;

  public TxtInstrumentFileParser(TableNormalizer normalizer) {
    this.normalizer = normalizer;
  }

  @Override
  public boolean supports(String parserKey, String filename, String contentType) {
    return extension(filename).equals("txt") || "txt_table".equals(parserKey);
  }

  @Override
  public List<ParsedRow> parse(Path file, ParseContext context) throws IOException {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    if (lines.isEmpty()) {
      return List.of();
    }

    String delimiter = lines.get(0).contains("\t") ? "\t" : ",";
    String[] headers = lines.get(0).split(delimiter);
    List<ParsedRow> rows = new ArrayList<>();
    for (int i = 1; i < lines.size(); i++) {
      if (lines.get(i).isBlank()) {
        continue;
      }
      String[] values = lines.get(i).split(delimiter, -1);
      Map<String, String> raw = new LinkedHashMap<>();
      for (int j = 0; j < headers.length; j++) {
        raw.put(headers[j], j < values.length ? values[j] : "");
      }
      rows.add(normalizer.normalize(i, raw));
    }
    return rows;
  }

  private String extension(String filename) {
    int index = filename == null ? -1 : filename.lastIndexOf('.');
    return index < 0 ? "" : filename.substring(index + 1).toLowerCase(Locale.ROOT);
  }
}
