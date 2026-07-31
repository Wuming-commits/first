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

  public DataInitializer(
      UserAccountRepository userAccountRepository,
      InstrumentRepository instrumentRepository,
      SampleRepository sampleRepository,
      ProcessingTemplateRepository templateRepository,
      TemplateVersionRepository templateVersionRepository,
      JsonService jsonService) {
    this.userAccountRepository = userAccountRepository;
    this.instrumentRepository = instrumentRepository;
    this.sampleRepository = sampleRepository;
    this.templateRepository = templateRepository;
    this.templateVersionRepository = templateVersionRepository;
    this.jsonService = jsonService;
  }

  @Override
  @Transactional
  public void run(String... args) {
    ensureUser("tester", "测试人员", Role.TESTER);
    ensureUser("reviewer", "复核人员", Role.REVIEWER);
    ensureUser("admin", "系统管理员", Role.ADMIN);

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
      version.setChangeNote("初始调试模板：空白校正、系数换算、结果修约和异常判断。");
      version.setCreatedBy("admin");
      TemplateVersion savedVersion = templateVersionRepository.save(version);

      savedTemplate.setCurrentVersion(savedVersion);
      return templateRepository.save(savedTemplate);
    });
  }

  private void ensureUser(String username, String displayName, Role role) {
    userAccountRepository.findByUsername(username).orElseGet(() -> {
      UserAccount user = new UserAccount();
      user.setUsername(username);
      user.setDisplayName(displayName);
      user.setRole(role);
      return userAccountRepository.save(user);
    });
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
    formulas.put("correctedAbsorbance", "absorbance - blank");
    formulas.put("concentration", "correctedAbsorbance * calibrationFactor");
    content.put("formulas", formulas);

    content.put("outputFields", List.of("sample_code", "corrected_absorbance", "concentration", "unit", "abnormal"));

    Map<String, Object> limsMapping = new LinkedHashMap<>();
    limsMapping.put("sampleId", "sample_code");
    limsMapping.put("resultValue", "concentration");
    limsMapping.put("resultUnit", "unit");
    limsMapping.put("method", "methodName");
    content.put("limsMapping", limsMapping);

    return content;
  }
}
