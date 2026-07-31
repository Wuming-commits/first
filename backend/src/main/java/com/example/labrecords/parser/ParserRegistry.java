package com.example.labrecords.parser;

import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ParserRegistry {
  private final List<InstrumentFileParser> parsers;

  public ParserRegistry(List<InstrumentFileParser> parsers) {
    this.parsers = parsers;
  }

  public InstrumentFileParser resolve(String parserKey, String filename, String contentType) {
    return parsers.stream()
        .filter(parser -> parser.supports(parserKey, filename, contentType))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("No parser matched file " + filename));
  }
}
