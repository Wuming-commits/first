package com.example.labrecords.dto;

import java.util.Map;

public record ProcessRequest(
    Long fileId,
    Long templateVersionId,
    String methodName,
    String operator,
    Map<String, Object> parameters) {
}
