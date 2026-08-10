package com.example.labrecords.api;

import com.example.labrecords.dto.ReviewRequest;
import com.example.labrecords.service.ReviewService;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/results")
public class ReviewController {
  private final ReviewService reviewService;

  public ReviewController(ReviewService reviewService) {
    this.reviewService = reviewService;
  }

  @PreAuthorize("hasAnyRole('REVIEWER', 'ADMIN')")
  @PostMapping("/{resultId}/review")
  public Map<String, Object> review(@PathVariable Long resultId, @RequestBody ReviewRequest request) {
    return reviewService.review(resultId, request);
  }
}
