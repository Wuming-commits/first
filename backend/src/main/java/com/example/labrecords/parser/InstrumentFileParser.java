package com.example.labrecords.parser;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public interface InstrumentFileParser {
  boolean supports(String parserKey, String filename, String contentType);

  List<ParsedRow> parse(Path file, ParseContext context) throws IOException;
}
