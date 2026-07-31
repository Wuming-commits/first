package com.example.labrecords.parser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

@Component
public class ExcelInstrumentFileParser implements InstrumentFileParser {
  private final TableNormalizer normalizer;

  public ExcelInstrumentFileParser(TableNormalizer normalizer) {
    this.normalizer = normalizer;
  }

  @Override
  public boolean supports(String parserKey, String filename, String contentType) {
    String extension = extension(filename);
    return extension.equals("xlsx") || extension.equals("xls") || "excel_table".equals(parserKey);
  }

  @Override
  public List<ParsedRow> parse(Path file, ParseContext context) throws IOException {
    try (InputStream inputStream = Files.newInputStream(file);
        Workbook workbook = WorkbookFactory.create(inputStream)) {
      Sheet sheet = workbook.getSheetAt(0);
      DataFormatter formatter = new DataFormatter();
      Row headerRow = sheet.getRow(0);
      if (headerRow == null) {
        return List.of();
      }

      List<String> headers = new ArrayList<>();
      for (Cell cell : headerRow) {
        headers.add(formatter.formatCellValue(cell));
      }

      List<ParsedRow> rows = new ArrayList<>();
      for (int i = 1; i <= sheet.getLastRowNum(); i++) {
        Row row = sheet.getRow(i);
        if (row == null) {
          continue;
        }
        Map<String, String> raw = new LinkedHashMap<>();
        boolean hasValue = false;
        for (int j = 0; j < headers.size(); j++) {
          String value = formatter.formatCellValue(row.getCell(j));
          raw.put(headers.get(j), value);
          hasValue = hasValue || !value.isBlank();
        }
        if (hasValue) {
          rows.add(normalizer.normalize(i, raw));
        }
      }
      return rows;
    } catch (Exception ex) {
      if (ex instanceof IOException ioException) {
        throw ioException;
      }
      throw new IOException("Unable to parse Excel file", ex);
    }
  }

  private String extension(String filename) {
    int index = filename == null ? -1 : filename.lastIndexOf('.');
    return index < 0 ? "" : filename.substring(index + 1).toLowerCase(Locale.ROOT);
  }
}
