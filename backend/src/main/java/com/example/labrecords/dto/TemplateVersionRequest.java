package com.example.labrecords.dto;

public record TemplateVersionRequest(String contentJson, String changeNote, String operator) {
}
