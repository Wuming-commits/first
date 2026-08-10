package com.example.labrecords.config;

import com.example.labrecords.domain.Instrument;
import com.example.labrecords.domain.ProcessingTemplate;
import com.example.labrecords.domain.Role;
import com.example.labrecords.domain.Sample;
import com.example.labrecords.domain.TemplateVersion;
import com.example.labrecords.domain.UserAccount;
import com.example.labrecords.repository.InstrumentRepository;
import com.example.labrecords.repository.ProcessingTemplateRepository;
import com.example.labrecords.repository.SampleRepository;
import com.example.labrecords.repository.TemplateVersionRepository;
import com.example.labrecords.repository.UserAccountRepository;
import com.example.labrecords.service.JsonService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DataInitializer implements CommandLineRunner {
  private final UserAccountRepository userAccountRepository;
  private final InstrumentRepository instrumentRepository;
  private final SampleRepository sampleRepository;
  private final ProcessingTemplateRepository templateRepository;
  private final TemplateVersionRepository templateVersionRepository;
  private final JsonService jsonService;
  private final PasswordEncoder passwordEncoder;

  public DataInitializer(
      UserAccountRepository userAccountRepository,
      InstrumentRepository instrumentRepository,
      SampleRepository sampleRepository,
      ProcessingTemplateRepository templateRepository,
      TemplateVersionRepository templateVersionRepository,
      JsonService jsonService,
      PasswordEncoder passwordEncoder) {
    this.userAccountRepository = userAccountRepository;
    this.instrumentRepository = instrumentRepository;
    this.sampleRepository = sampleRepository;
    this.templateRepository = templateRepository;
    this.templateVersionRepository = templateVersionRepository;
    this.jsonService = jsonService;
    this.passwordEncoder = passwordEncoder;
  }

  @Override
  @Transactional
  public void run(String... args) {
    ensureUser("tester", "测试人员", Role.TESTER, "tester123");
    ensureUser("reviewer", "复核人员", Role.REVIEWER, "reviewer123");
    ensureUser("admin", "系统管理员", Role.ADMIN, "admin123");

    Instrument instrument = instrumentRepository.findByCode("UVVIS-001").orElseGet(() -> {
      Instrument created = new Instrument();
      created.setCode("UVVIS-001");
      created.setName("紫外可见分光光度计 001");
      created.setInstrumentType("UV_VIS");
      created.setParserKey("auto_table");
      return instrumentRepository.save(created);
    });

    ensureSample("S-001", "调试样品 001");
    ensureSample("S-002", "调试样品 002");
    ensureSample("S-003", "调试样品 003");

    templateRepository.findByInstrument_CodeAndMethodName("UVVIS-001", "UV_VIS").orElseGet(() -> {
      ProcessingTemplate template = new ProcessingTemplate();
      template.setInstrument(instrument);
      template.setMethodName("UV_VIS");
      template.setTemplateCode("UVVIS_DEFAULT");
      ProcessingTemplate savedTemplate = templateRepository.save(template);

      TemplateVersion version = new TemplateVersion();
      version.setProcessingTemplate(savedTemplate);
      version.setVersionNo(1);
      version.setContentJson(jsonService.write(defaultTemplateContent()));
      version.setChangeNote("初始调试模板：字段筛选、空白校正、系数换算、结果修约和异常判断。");
      version.setCreatedBy("admin");
      TemplateVersion savedVersion = templateVersionRepository.save(version);

      savedTemplate.setCurrentVersion(savedVersion);
      return templateRepository.save(savedTemplate);
    });

    ensureIcpInstrumentAndTemplate();
  }

  /**
   * 播种 ICP-OES 仪器（ICP-OES-001，parserKey=icp_csv）与模板（ICP_OES_SRSI，methodName=ICP_OES）。
   * 不改动既有 UV_VIS 链路。
   */
  private void ensureIcpInstrumentAndTemplate() {
    Instrument instrument = instrumentRepository.findByCode("ICP-OES-001").orElseGet(() -> {
      Instrument created = new Instrument();
      created.setCode("ICP-OES-001");
      created.setName("ICP-OES 等离子体发射光谱仪 001");
      created.setInstrumentType("ICP_OES");
      created.setParserKey("icp_csv");
      return instrumentRepository.save(created);
    });

    templateRepository.findByInstrument_CodeAndMethodName("ICP-OES-001", "ICP_OES").orElseGet(() -> {
      ProcessingTemplate template = new ProcessingTemplate();
      template.setInstrument(instrument);
      template.setMethodName("ICP_OES");
      template.setTemplateCode("ICP_OES_SRSI");
      ProcessingTemplate savedTemplate = templateRepository.save(template);

      TemplateVersion version = new TemplateVersion();
      version.setProcessingTemplate(savedTemplate);
      version.setVersionNo(1);
      version.setContentJson(jsonService.write(icpTemplateContent()));
      version.setChangeNote("ICP-OES Sr/Si 原始记录表初始模板：空白校正、检出限、平行样均值、标准点核查、加标回收率。");
      version.setCreatedBy("admin");
      TemplateVersion savedVersion = templateVersionRepository.save(version);

      savedTemplate.setCurrentVersion(savedVersion);
      return templateRepository.save(savedTemplate);
    });
  }

  private Map<String, Object> icpTemplateContent() {
    Map<String, Object> content = new LinkedHashMap<>();
    content.put("templateCode", "ICP_OES_SRSI");
    content.put("methodName", "ICP_OES");
    content.put("elements", List.of(
        Map.of("element", "Sr", "wavelength", 407.771, "roundingScale", 2, "defaultDetectionLimit", 0.04),
        Map.of("element", "Si", "wavelength", 251.611, "roundingScale", 1, "defaultDetectionLimit", 0.52)));
    content.put("blankSelection", List.of("BLK1", "BLK2", "BLK+"));
    content.put("dilutionFactorDefault", 1.0);
    content.put("k", 3);
    // 认证值取自仪器校准曲线（STD-2 = 0.2/2.0 mg/L，STD-5 = 1.0/10.0 mg/L）
    content.put("certifiedValues", Map.of(
        "STD-5", Map.of("Sr", 1.0, "Si", 10.0),
        "STD-2", Map.of("Sr", 0.20, "Si", 2.0)));
    content.put("spikeAmounts", Map.of("Sr", 1.0, "Si", 10.0));
    content.put("stdTolerance", 0.10);
    content.put("spikeRecoveryRange", List.of(0.8, 1.2));
    content.put("calibration", Map.of("workCurve", "", "calibrationEquation", ""));
    return content;
  }

  private void ensureUser(String username, String displayName, Role role, String password) {
    UserAccount user = userAccountRepository.findByUsername(username).orElseGet(() -> {
      UserAccount created = new UserAccount();
      created.setUsername(username);
      created.setDisplayName(displayName);
      created.setRole(role);
      return created;
    });
    String desired = passwordEncoder.encode(password);
    // BCrypt 带随机盐，重算的 encode(username) 与库内旧值字符串必不同；
    // 改用盐无关的 matches 判定"仍是 legacy 默认(=用户名)"，否则已存在的旧默认用户不会被重设。
    boolean needSet = user.getPassword() == null
        || user.getPassword().isBlank()
        || passwordEncoder.matches(username, user.getPassword()); // 仍是 legacy 默认(=用户名)
    if (needSet) {
      user.setPassword(desired);
    }
    userAccountRepository.save(user);
  }

  private void ensureSample(String sampleCode, String name) {
    sampleRepository.findBySampleCode(sampleCode).orElseGet(() -> {
      Sample sample = new Sample();
      sample.setSampleCode(sampleCode);
      sample.setName(name);
      sample.setDescription("用于联调导入、解析、处理、复核和追溯流程的样品。");
      return sampleRepository.save(sample);
    });
  }

  private Map<String, Object> defaultTemplateContent() {
    Map<String, Object> content = new LinkedHashMap<>();
    content.put("templateCode", "UVVIS_DEFAULT");
    content.put("methodName", "UV_VIS");
    content.put("inputFields", List.of("sample_code", "absorbance", "blank", "unit"));
    content.put("steps", List.of("field_filter", "blank_correction", "calibration", "rounding", "abnormal_judgement"));

    Map<String, Object> parameters = new LinkedHashMap<>();
    parameters.put("calibrationFactor", 1.0);
    parameters.put("concentrationLimit", 1.0);
    parameters.put("roundingScale", 3);
    content.put("parameters", parameters);

    Map<String, Object> formulas = new LinkedHashMap<>();
    formulas.put("corrected_absorbance", "absorbance - blank");
    formulas.put("concentration", "corrected_absorbance * calibrationFactor");
    content.put("formulas", formulas);

    content.put("outputFields", List.of("sample_code", "corrected_absorbance", "concentration", "unit", "abnormal"));

    content.put("abnormalExpression", "corrected_absorbance < 0 || concentration > concentrationLimit");

    Map<String, Object> limsMapping = new LinkedHashMap<>();
    limsMapping.put("sampleId", "sample_code");
    limsMapping.put("resultValue", "concentration");
    limsMapping.put("resultUnit", "unit");
    limsMapping.put("method", "methodName");
    content.put("limsMapping", limsMapping);

    return content;
  }
}
