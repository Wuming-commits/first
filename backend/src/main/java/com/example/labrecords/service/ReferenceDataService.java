package com.example.labrecords.service;

import com.example.labrecords.domain.Instrument;
import com.example.labrecords.domain.RawFile;
import com.example.labrecords.domain.ReferenceData;
import com.example.labrecords.domain.Sample;
import com.example.labrecords.parser.LiquidStdResult;
import com.example.labrecords.parser.ReferenceDataPdfParser;
import com.example.labrecords.repository.InstrumentRepository;
import com.example.labrecords.repository.RawFileRepository;
import com.example.labrecords.repository.ReferenceDataRepository;
import com.example.labrecords.repository.SampleRepository;
import com.example.labrecords.repository.UserAccountRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 参考数据源服务：仪器 / 样品 / 用户的只读查询，以及液相标准差 PDF 的解析与检出限推导。
 *
 * <p>液相标准差 PDF 解析遵循「PDF 仅读表格文本」的硬约束（见 {@link ReferenceDataPdfParser}，
 * 基于 pdfbox 纯文本提取，不引入 OCR）。解析失败或无有效数字时整体回退，不阻塞主流程。
 *
 * <p>每个上传的 PDF 同时落库为一条 {@link RawFile}（status=REFERENCE_STD），
 * 以便前端把其 {@code id} 作为 {@code pdfFileIds} 传入 {@code /api/icp/process}，
 * 由处理链路按 {@code k×SD} 推导检出限（来源记为 PDF），实现「上传一次、解析与留痕复用」。
 */
@Service
public class ReferenceDataService {
  private static final String REFERENCE_SAMPLE_CODE = "ICP-REF";
  private static final String REFERENCE_INSTRUMENT_CODE = "ICP-OES-001";

  private final InstrumentRepository instrumentRepository;
  private final SampleRepository sampleRepository;
  private final UserAccountRepository userAccountRepository;
  private final ApiMapper mapper;
  private final ReferenceDataPdfParser referenceDataPdfParser;
  private final ReferenceDataRepository referenceDataRepository;
  private final RawFileRepository rawFileRepository;
  private final FileStorageService fileStorageService;

  public ReferenceDataService(
      InstrumentRepository instrumentRepository,
      SampleRepository sampleRepository,
      UserAccountRepository userAccountRepository,
      ApiMapper mapper,
      ReferenceDataPdfParser referenceDataPdfParser,
      ReferenceDataRepository referenceDataRepository,
      RawFileRepository rawFileRepository,
      FileStorageService fileStorageService) {
    this.instrumentRepository = instrumentRepository;
    this.sampleRepository = sampleRepository;
    this.userAccountRepository = userAccountRepository;
    this.mapper = mapper;
    this.referenceDataPdfParser = referenceDataPdfParser;
    this.referenceDataRepository = referenceDataRepository;
    this.rawFileRepository = rawFileRepository;
    this.fileStorageService = fileStorageService;
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> instruments() {
    return instrumentRepository.findAll().stream().map(mapper::instrument).toList();
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> samples() {
    return sampleRepository.findAll().stream().map(mapper::sample).toList();
  }

  @Transactional(readOnly = true)
  public List<Map<String, Object>> users() {
    return userAccountRepository.findAll().stream().map(mapper::user).toList();
  }

  /**
   * 上传并解析液相标准差 PDF（可多文件，如 Si PDF + Sr PDF），合并每元素标准偏差，
   * 按 {@code k × SD} 推导检出限；每个 PDF 同时落库为参考文件并返回其 id。
   *
   * <p>解析失败的 PDF（图片型、无表格文本等）将被忽略并标记为 {@code fallback}，
   * 其参考文件仍落库（status=REFERENCE_STD）以便追溯；若全部失败，则 {@code source}
   * 标注为 {@code TEMPLATE_FALLBACK}，检出限置空交由调用方回退模板默认。
   *
   * @param files       上传的 PDF 文件数组（可含 Si / Sr 两个液相标准差 PDF）
   * @param instrumentId 关联的仪器 ID（可选；缺省取 ICP-OES-001）
   * @param username    当前操作人（留痕用）
   * @return {@code {detectionLimit, source, fileIds, details}} 结构
   */
  @Transactional
  public Map<String, Object> uploadLiquidStd(MultipartFile[] files, Long instrumentId, String username) {
    Instrument instrument = resolveInstrument(instrumentId);
    Sample sample = resolveReferenceSample();

    Map<String, BigDecimal> sdByElement = new LinkedHashMap<>();
    Map<String, Integer> kByElement = new LinkedHashMap<>();
    List<Map<String, Object>> details = new ArrayList<>();
    List<Long> fileIds = new ArrayList<>();
    boolean anyParsed = false;

    if (files != null) {
      for (MultipartFile file : files) {
        if (file == null || file.isEmpty()) {
          continue;
        }
        String fileName = file.getOriginalFilename() == null ? "anonymous.pdf" : file.getOriginalFilename();
        Long rawFileId = persistReferenceFile(file, instrument, sample, username);
        if (rawFileId != null) {
          fileIds.add(rawFileId);
        }

        LiquidStdResult parsed = referenceDataPdfParser.parsePdf(
            java.nio.file.Path.of(referenceStoragePath(rawFileId)));

        if (parsed == null || parsed.getElementSd() == null || parsed.getElementSd().isEmpty()) {
          Map<String, Object> detail = new LinkedHashMap<>();
          detail.put("fileName", fileName);
          detail.put("fileId", rawFileId);
          detail.put("fallback", true);
          detail.put("element", null);
          detail.put("sd", null);
          details.add(detail);
          continue;
        }

        anyParsed = true;
        for (Map.Entry<String, BigDecimal> entry : parsed.getElementSd().entrySet()) {
          String element = entry.getKey();
          BigDecimal sd = entry.getValue();
          sdByElement.merge(element, sd,
              (a, b) -> a.add(b).divide(BigDecimal.valueOf(2), 10, RoundingMode.HALF_UP));
          kByElement.putIfAbsent(element, parsed.getK());
          persistReferenceData(instrument, element, sd, parsed.getK(), fileName, username);
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("fileName", fileName);
        detail.put("fileId", rawFileId);
        detail.put("fallback", false);
        detail.put("element", parsed.getElementSd().keySet().iterator().next());
        detail.put("sd", parsed.getElementSd().values().iterator().next());
        detail.put("k", parsed.getK());
        details.add(detail);
      }
    }

    Map<String, Object> detectionLimit = new LinkedHashMap<>();
    for (Map.Entry<String, BigDecimal> entry : sdByElement.entrySet()) {
      int k = kByElement.getOrDefault(entry.getKey(), 3);
      BigDecimal dl = entry.getValue().multiply(BigDecimal.valueOf(k)).setScale(6, RoundingMode.HALF_UP);
      detectionLimit.put(entry.getKey(), dl);
    }

    String source = anyParsed ? "PDF" : "TEMPLATE_FALLBACK";

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("detectionLimit", detectionLimit);
    response.put("source", source);
    response.put("fileIds", fileIds);
    response.put("details", details);
    return response;
  }

  private Instrument resolveInstrument(Long instrumentId) {
    if (instrumentId != null) {
      return instrumentRepository.findById(instrumentId).orElse(null);
    }
    return instrumentRepository.findByCode(REFERENCE_INSTRUMENT_CODE).orElse(null);
  }

  private Sample resolveReferenceSample() {
    return sampleRepository.findBySampleCode(REFERENCE_SAMPLE_CODE).orElseGet(() -> {
      Sample sample = new Sample();
      sample.setSampleCode(REFERENCE_SAMPLE_CODE);
      sample.setName("ICP 参考源（液相标准差）");
      sample.setDescription("上传液相标准差 PDF 时自动创建的参考样品，用于留痕追溯。");
      return sampleRepository.save(sample);
    });
  }

  private Long persistReferenceFile(MultipartFile file, Instrument instrument, Sample sample, String username) {
    try {
      com.example.labrecords.service.FileStorageService.StoredFile stored = fileStorageService.store(file);
      RawFile rawFile = new RawFile();
      rawFile.setInstrument(instrument);
      rawFile.setSample(sample);
      rawFile.setOriginalName(file.getOriginalFilename() == null ? "upload.pdf" : file.getOriginalFilename());
      rawFile.setStoragePath(stored.path().toString());
      rawFile.setSha256(stored.sha256());
      rawFile.setStatus("REFERENCE_STD");
      rawFile.setCreatedBy(username == null ? "anonymous" : username);
      return rawFileRepository.save(rawFile).getId();
    } catch (Exception ex) {
      return null;
    }
  }

  private String referenceStoragePath(Long rawFileId) {
    if (rawFileId == null) {
      return "";
    }
    return rawFileRepository.findById(rawFileId)
        .map(RawFile::getStoragePath)
        .orElse("");
  }

  private void persistReferenceData(
      Instrument instrument, String element, BigDecimal sd, int k, String sourceFileName, String username) {
    try {
      ReferenceData entity = new ReferenceData();
      entity.setInstrument(instrument);
      entity.setElement(element);
      entity.setDataType("LIQUID_STD_SD");
      entity.setSdValue(sd);
      entity.setDetectionLimit(sd.multiply(BigDecimal.valueOf(k)).setScale(6, RoundingMode.HALF_UP));
      entity.setSourceFileId(null);
      entity.setFallback(false);
      entity.setRawText("sourceFile=" + sourceFileName);
      entity.setCreatedBy(username == null ? "anonymous" : username);
      referenceDataRepository.save(entity);
    } catch (RuntimeException ex) {
      // 留痕失败不阻塞主流程
    }
  }
}
