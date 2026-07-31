package com.example.labrecords.service;

import com.example.labrecords.domain.AuditLog;
import com.example.labrecords.repository.AuditLogRepository;
import com.example.labrecords.repository.UserAccountRepository;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
  private final AuditLogRepository auditLogRepository;
  private final UserAccountRepository userAccountRepository;
  private final JsonService jsonService;

  public AuditService(
      AuditLogRepository auditLogRepository,
      UserAccountRepository userAccountRepository,
      JsonService jsonService) {
    this.auditLogRepository = auditLogRepository;
    this.userAccountRepository = userAccountRepository;
    this.jsonService = jsonService;
  }

  public void record(String actor, String action, String entityType, Long entityId, Map<String, Object> detail) {
    String resolvedActor = actor == null || actor.isBlank() ? "system" : actor;
    AuditLog log = new AuditLog();
    log.setActor(resolvedActor);
    log.setAction(action);
    log.setEntityType(entityType);
    log.setEntityId(entityId);
    log.setDetailJson(jsonService.write(detail == null ? Map.of() : detail));
    userAccountRepository.findByUsername(resolvedActor).ifPresent(log::setUser);
    auditLogRepository.save(log);
  }
}
