package com.example.labrecords.service;

import com.example.labrecords.repository.InstrumentRepository;
import com.example.labrecords.repository.SampleRepository;
import com.example.labrecords.repository.UserAccountRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReferenceDataService {
  private final InstrumentRepository instrumentRepository;
  private final SampleRepository sampleRepository;
  private final UserAccountRepository userAccountRepository;
  private final ApiMapper mapper;

  public ReferenceDataService(
      InstrumentRepository instrumentRepository,
      SampleRepository sampleRepository,
      UserAccountRepository userAccountRepository,
      ApiMapper mapper) {
    this.instrumentRepository = instrumentRepository;
    this.sampleRepository = sampleRepository;
    this.userAccountRepository = userAccountRepository;
    this.mapper = mapper;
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
}
