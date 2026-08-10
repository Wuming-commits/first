package com.example.labrecords.dto;

import java.util.List;
import java.util.Map;

/**
 * ICP 处理请求（多文件：1 个测量 CSV + 可选 2 个液相标准差 PDF）。
 *
 * <p>与既有 {@code ProcessRequest} 完全隔离，不修改单文件处理链路。
 */
public record IcpProcessRequest(
    Long csvFileId,
    List<Long> pdfFileIds,
    Map<String, Object> parameters) {
}
