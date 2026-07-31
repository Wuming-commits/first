package com.example.labrecords.parser;

import java.util.List;
import java.util.Map;

public record ParsedRow(
    int index,
    Map<String, String> rawFields,
    Map<String, Object> normalizedFields,
    List<String> warnings) {
}
