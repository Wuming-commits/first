package com.example.labrecords.service;

import com.example.labrecords.domain.AuditLog;
import com.example.labrecords.domain.ParsedRecord;
import com.example.labrecords.domain.ProcessingResult;
import com.example.labrecords.domain.ProcessingTask;
import com.example.labrecords.domain.RawFile;
import com.example.labrecords.repository.AuditLogRepository;
import com.example.labrecords.repository.ParsedRecordRepository;
import com.example.labrecords.repository.ProcessingResultRepository;
import com.example.labrecords.repository.ProcessingTaskRepository;
import com.example.labrecords.repository.RawFileRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aggregates real, database-backed statistics for the operations dashboard.
 *
 * <p>Every figure returned by {@link #buildStats(int)} is derived directly from persisted
 * entities; no mock or guessed numbers are used. A single fetch per entity type (covering both the
 * current and previous comparison windows) keeps the number of queries small, and the window math
 * is performed in memory.
 */
@Service
public class StatsService {

  /** Window lengths (in days) that are supported by the dashboard. */
  private static final Set<Integer> ALLOWED_RANGES = Set.of(1, 7, 30);

  private static final DateTimeFormatter DAY_LABEL_FORMATTER = DateTimeFormatter.ofPattern("MM/dd");

  private final RawFileRepository rawFileRepository;
  private final ParsedRecordRepository parsedRecordRepository;
  private final ProcessingTaskRepository processingTaskRepository;
  private final ProcessingResultRepository processingResultRepository;
  private final AuditLogRepository auditLogRepository;

  public StatsService(
      RawFileRepository rawFileRepository,
      ParsedRecordRepository parsedRecordRepository,
      ProcessingTaskRepository processingTaskRepository,
      ProcessingResultRepository processingResultRepository,
      AuditLogRepository auditLogRepository) {
    this.rawFileRepository = rawFileRepository;
    this.parsedRecordRepository = parsedRecordRepository;
    this.processingTaskRepository = processingTaskRepository;
    this.processingResultRepository = processingResultRepository;
    this.auditLogRepository = auditLogRepository;
  }

  /**
   * Builds the full statistics payload for the requested range.
   *
   * @param requestedRange raw range parameter from the request; coerced to 7 when not 1/7/30.
   */
  @Transactional(readOnly = true)
  public Map<String, Object> buildStats(int requestedRange) {
    final int rangeDays = ALLOWED_RANGES.contains(requestedRange) ? requestedRange : 7;

    final Instant now = Instant.now();
    final Instant since = now.minus(rangeDays, ChronoUnit.DAYS);
    final Instant prevSince = now.minus(2L * rangeDays, ChronoUnit.DAYS);

    // One fetch per entity type, covering [prevSince, now). This single pass is enough to derive
    // both the current window [since, now) and the previous window [prevSince, since).
    final List<RawFile> rawFiles = rawFileRepository.findByCreatedAtAfter(prevSince);
    final List<ParsedRecord> parsedRecords = parsedRecordRepository.findByCreatedAtAfter(prevSince);
    final List<ProcessingTask> tasks = processingTaskRepository.findByCreatedAtAfter(prevSince);
    final List<ProcessingResult> results = processingResultRepository.findByCreatedAtAfter(prevSince);

    // Current-window entities (createdAt >= since).
    final List<RawFile> rawFilesCur = filterSince(rawFiles, RawFile::getCreatedAt, since);
    final List<ParsedRecord> parsedCur = filterSince(parsedRecords, ParsedRecord::getCreatedAt, since);
    final List<ProcessingTask> tasksCur = filterSince(tasks, ProcessingTask::getCreatedAt, since);
    final List<ProcessingResult> resultsCur = filterSince(results, ProcessingResult::getCreatedAt, since);

    // Counts for the current window and the previous window (everything fetched minus current).
    final long filesCur = rawFilesCur.size();
    final long recordsCur = parsedCur.size();
    final long tasksCurCount = tasksCur.size();
    final long resultsCurCount = resultsCur.size();

    final long filesPrev = rawFiles.size() - filesCur;
    final long recordsPrev = parsedRecords.size() - recordsCur;
    final long tasksPrev = tasks.size() - tasksCurCount;
    final long resultsPrev = results.size() - resultsCurCount;

    // Ordered day labels (oldest -> newest, ending today, UTC) and aligned spark buckets.
    final List<String> labels = dayLabels(rangeDays, now);
    final long[] filesSpark = bucketDaily(toTimes(rawFilesCur, RawFile::getCreatedAt), rangeDays, now);
    final long[] recordsSpark = bucketDaily(toTimes(parsedCur, ParsedRecord::getCreatedAt), rangeDays, now);
    final long[] tasksSpark = bucketDaily(toTimes(tasksCur, ProcessingTask::getCreatedAt), rangeDays, now);
    final long[] resultsSpark = bucketDaily(toTimes(resultsCur, ProcessingResult::getCreatedAt), rangeDays, now);

    // KPI cards (order matters for the frontend palette mapping).
    final List<Map<String, Object>> kpis = new ArrayList<>();
    kpis.add(kpi("files", "数据接入", "条", filesCur, filesPrev, toIntegerList(filesSpark)));
    kpis.add(kpi("records", "解析记录", "行", recordsCur, recordsPrev, toIntegerList(recordsSpark)));
    kpis.add(kpi("tasks", "处理任务", "个", tasksCurCount, tasksPrev, toIntegerList(tasksSpark)));
    kpis.add(kpi("results", "结果产出", "项", resultsCurCount, resultsPrev, toIntegerList(resultsSpark)));

    // Trend: daily raw-file counts over the current window.
    final Map<String, Object> trend = new LinkedHashMap<>();
    trend.put("labels", labels);
    trend.put("data", toIntegerList(filesSpark));

    // Instrument distribution for files created in the current window.
    final List<Map<String, Object>> instrumentDistribution = buildInstrumentDistribution(rawFilesCur);

    // Pipeline stage distribution (counts entities created in the window, using current status).
    final List<Map<String, Object>> stageDistribution = buildStageDistribution(rawFilesCur, resultsCur);

    // Compliance: share of results in the window that have been reviewed.
    final Map<String, Object> compliance = buildCompliance(resultsCur);

    // Recent activity stream (top 8, newest first).
    final List<Map<String, Object>> activities = buildActivities();

    final Map<String, Object> response = new LinkedHashMap<>();
    response.put("range", rangeDays);
    response.put("rangeLabel", rangeLabel(rangeDays));
    response.put("generatedAt", now.toString());
    response.put("kpis", kpis);
    response.put("trend", trend);
    response.put("instrumentDistribution", instrumentDistribution);
    response.put("stageDistribution", stageDistribution);
    response.put("compliance", compliance);
    response.put("activities", activities);
    return response;
  }

  // ------------------------------------------------------------------------------------------
  // Window / count helpers
  // ------------------------------------------------------------------------------------------

  private <T> List<T> filterSince(List<T> items, Function<T, Instant> getCreatedAt, Instant since) {
    final List<T> out = new ArrayList<>(items.size());
    for (final T it : items) {
      final Instant t = getCreatedAt.apply(it);
      if (t != null && !t.isBefore(since)) {
        out.add(it);
      }
    }
    return out;
  }

  private <T> List<Instant> toTimes(List<T> items, Function<T, Instant> getCreatedAt) {
    final List<Instant> out = new ArrayList<>(items.size());
    for (final T it : items) {
      out.add(getCreatedAt.apply(it));
    }
    return out;
  }

  // ------------------------------------------------------------------------------------------
  // Day-bucketing helpers (UTC calendar days)
  // ------------------------------------------------------------------------------------------

  private List<String> dayLabels(int rangeDays, Instant now) {
    final List<String> labels = new ArrayList<>(rangeDays);
    final LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
    for (int i = rangeDays - 1; i >= 0; i--) {
      labels.add(DAY_LABEL_FORMATTER.format(today.minusDays(i)));
    }
    return labels;
  }

  private long[] bucketDaily(List<Instant> times, int rangeDays, Instant now) {
    final long[] counts = new long[rangeDays];
    final LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
    final LocalDate startDay = today.minusDays(rangeDays - 1);
    for (final Instant t : times) {
      if (t == null) {
        continue;
      }
      final LocalDate day = t.atZone(ZoneOffset.UTC).toLocalDate();
      final long idx = ChronoUnit.DAYS.between(startDay, day);
      if (idx >= 0 && idx < rangeDays) {
        counts[(int) idx]++;
      }
    }
    return counts;
  }

  private List<Integer> toIntegerList(long[] arr) {
    final List<Integer> out = new ArrayList<>(arr.length);
    for (final long v : arr) {
      out.add((int) v);
    }
    return out;
  }

  // ------------------------------------------------------------------------------------------
  // KPI / distribution builders
  // ------------------------------------------------------------------------------------------

  private Map<String, Object> kpi(
      String key, String label, String unit, long value, long prev, List<Integer> spark) {
    final Map<String, Object> m = new LinkedHashMap<>();
    m.put("key", key);
    m.put("label", label);
    m.put("unit", unit);
    m.put("value", value);
    m.put("delta", delta(value, prev));
    m.put("spark", spark);
    return m;
  }

  private Integer delta(long current, long prev) {
    if (prev <= 0) {
      return null;
    }
    return (int) Math.round((current - prev) * 100.0 / prev);
  }

  private List<Map<String, Object>> buildInstrumentDistribution(List<RawFile> rawFilesCur) {
    final Map<String, Long> counts = new LinkedHashMap<>();
    for (final RawFile rf : rawFilesCur) {
      final String type = rf.getInstrument() != null ? rf.getInstrument().getInstrumentType() : null;
      final String label = (type == null || type.isBlank()) ? "未知" : type;
      counts.merge(label, 1L, Long::sum);
    }
    final List<Map<String, Object>> out = new ArrayList<>(counts.size());
    for (final Map.Entry<String, Long> e : counts.entrySet()) {
      final Map<String, Object> m = new LinkedHashMap<>();
      m.put("label", e.getKey());
      m.put("value", e.getValue());
      out.add(m);
    }
    return out;
  }

  private List<Map<String, Object>> buildStageDistribution(List<RawFile> rawFilesCur, List<ProcessingResult> resultsCur) {
    final long parsed = rawFilesCur.stream()
        .filter(rf -> {
          final String s = rf.getStatus();
          return "PARSED".equals(s) || "PARSED_WITH_WARNINGS".equals(s);
        })
        .count();

    final long pendingReview = resultsCur.stream()
        .filter(r -> "PENDING_REVIEW".equals(r.getStatus()))
        .count();

    final long reviewed = resultsCur.stream()
        .filter(r -> "REVIEW_APPROVED".equals(r.getStatus()) || "REVIEW_REJECTED".equals(r.getStatus()))
        .count();

    final List<Map<String, Object>> out = new ArrayList<>();
    out.add(stage("已导入", rawFilesCur.size()));
    out.add(stage("已解析", parsed));
    out.add(stage("已生成结果", resultsCur.size()));
    out.add(stage("待复核", pendingReview));
    out.add(stage("已复核", reviewed));
    return out;
  }

  private Map<String, Object> stage(String label, long value) {
    final Map<String, Object> m = new LinkedHashMap<>();
    m.put("label", label);
    m.put("value", value);
    return m;
  }

  private Map<String, Object> buildCompliance(List<ProcessingResult> resultsCur) {
    final long reviewed = resultsCur.stream()
        .filter(r -> "REVIEW_APPROVED".equals(r.getStatus()) || "REVIEW_REJECTED".equals(r.getStatus()))
        .count();
    final long total = resultsCur.size();
    final Integer value = total > 0 ? (int) Math.round(reviewed * 100.0 / total) : null;

    final Map<String, Object> m = new LinkedHashMap<>();
    m.put("value", value);
    m.put("reviewed", reviewed);
    m.put("total", total);
    return m;
  }

  private List<Map<String, Object>> buildActivities() {
    final List<AuditLog> logs = auditLogRepository.findTop8ByOrderByCreatedAtDesc();
    return logs.stream()
        .map(log -> {
          final Map<String, Object> m = new LinkedHashMap<>();
          m.put("actor", log.getActor());
          m.put("action", log.getAction());
          m.put("entityType", log.getEntityType());
          m.put("entityId", log.getEntityId());
          m.put("time", log.getCreatedAt() != null ? log.getCreatedAt().toString() : null);
          m.put("message", translateAction(log.getAction()));
          return m;
        })
        .collect(Collectors.toList());
  }

  private String translateAction(String action) {
    if (action == null) {
      return "";
    }
    switch (action) {
      case "FILE_IMPORTED":
        return "导入原始文件";
      case "FILE_PARSE_FAILED":
        return "文件解析失败";
      case "RESULT_GENERATED":
        return "生成处理结果";
      case "RESULT_REVIEWED":
        return "复核处理结果";
      case "TEMPLATE_VERSION_CREATED":
        return "发布处理模板版本";
      case "USER_LOGIN":
        return "登录系统";
      default:
        return action;
    }
  }

  private String rangeLabel(int rangeDays) {
    switch (rangeDays) {
      case 1:
        return "今日";
      case 30:
        return "近 30 天";
      default:
        return "近 7 天";
    }
  }
}
