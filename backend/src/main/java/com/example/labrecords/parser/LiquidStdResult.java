package com.example.labrecords.parser;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 液相标准差 PDF 解析结果。
 *
 * <p>{@code elementSd} 为按元素（Si / Sr）提取到的液相标准偏差（SD）；
 * 解析失败或无有效数字时整体返回 {@code null}，由调用方回退到模板默认检出限。
 */
public class LiquidStdResult {

  private final Map<String, BigDecimal> elementSd;
  private final int k;
  private final String sourceFileName;
  private final boolean fallback;

  public LiquidStdResult(Map<String, BigDecimal> elementSd, int k, String sourceFileName, boolean fallback) {
    this.elementSd = elementSd;
    this.k = k;
    this.sourceFileName = sourceFileName;
    this.fallback = fallback;
  }

  public Map<String, BigDecimal> getElementSd() {
    return elementSd;
  }

  public int getK() {
    return k;
  }

  public String getSourceFileName() {
    return sourceFileName;
  }

  public boolean isFallback() {
    return fallback;
  }
}
