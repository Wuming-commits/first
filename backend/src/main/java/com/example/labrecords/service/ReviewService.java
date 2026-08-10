package com.example.labrecords.service;

import com.example.labrecords.domain.ProcessingResult;
import com.example.labrecords.domain.ReviewRecord;
import com.example.labrecords.dto.ReviewRequest;
import com.example.labrecords.repository.ProcessingResultRepository;
import com.example.labrecords.repository.ReviewRecordRepository;
import com.example.labrecords.security.SecurityContextHelper;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewService {
  private final ProcessingResultRepository resultRepository;
  private final ReviewRecordRepository reviewRecordRepository;
  private final ApiMapper mapper;
  private final AuditService auditService;

  public ReviewService(
      ProcessingResultRepository resultRepository,
      ReviewRecordRepository reviewRecordRepository,
      ApiMapper mapper,
      AuditService auditService) {
    this.resultRepository = resultRepository;
    this.reviewRecordRepository = reviewRecordRepository;
    this.mapper = mapper;
    this.auditService = auditService;
  }

  @Transactional
  public Map<String, Object> review(Long resultId, ReviewRequest request) {
    ProcessingResult result = resultRepository.findById(resultId)
        .orElseThrow(() -> new IllegalArgumentException("Result not found: " + resultId));
    String decision = request.decision() == null ? "approved" : request.decision().toLowerCase();
    if (!decision.equals("approved") && !decision.equals("rejected")) {
      throw new IllegalArgumentException("decision must be approved or rejected");
    }
    String reviewer = SecurityContextHelper.currentUsername();

    ReviewRecord review = new ReviewRecord();
    review.setResult(result);
    review.setReviewer(reviewer);
    review.setDecision(decision);
    review.setComment(request.comment());
    ReviewRecord savedReview = reviewRecordRepository.save(review);
    result.setStatus(decision.equals("approved") ? "REVIEW_APPROVED" : "REVIEW_REJECTED");

    auditService.record(reviewer, "RESULT_REVIEWED", "processingResult", result.getId(),
        Map.of("decision", decision, "reviewRecordId", savedReview.getId()));

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("result", mapper.result(result));
    response.put("review", mapper.review(savedReview));
    return response;
  }
}
