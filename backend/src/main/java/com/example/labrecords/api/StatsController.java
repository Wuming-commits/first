package com.example.labrecords.api;

import com.example.labrecords.service.StatsService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes aggregated, database-backed dashboard statistics.
 *
 * <p>Returns a single {@link Map} whose keys are consumed directly by the frontend dashboard, so
 * the response shape must stay in sync with {@code DashboardView.vue}.
 */
@RestController
@RequestMapping("/api")
public class StatsController {

  private final StatsService statsService;

  public StatsController(StatsService statsService) {
    this.statsService = statsService;
  }

  @GetMapping("/stats")
  public Map<String, Object> stats(
      @RequestParam(name = "range", defaultValue = "7") int range) {
    return statsService.buildStats(range);
  }
}
