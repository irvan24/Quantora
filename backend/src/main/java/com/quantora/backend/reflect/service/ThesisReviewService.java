package com.quantora.backend.reflect.service;

import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.reflect.dto.ThesisReviewRequest;
import com.quantora.backend.reflect.dto.ThesisReviewResponse;
import com.quantora.backend.reflect.entity.InvestmentThesis;
import com.quantora.backend.reflect.entity.ThesisReview;
import com.quantora.backend.reflect.repository.InvestmentThesisRepository;
import com.quantora.backend.reflect.repository.ThesisReviewRepository;
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ThesisReviewService {

    private final ThesisReviewRepository reviewRepository;
    private final InvestmentThesisRepository thesisRepository;
    private final ActiveUsers activeUsers;

    public ThesisReviewService(
            ThesisReviewRepository reviewRepository,
            InvestmentThesisRepository thesisRepository,
            ActiveUsers activeUsers
    ) {
        this.reviewRepository = reviewRepository;
        this.thesisRepository = thesisRepository;
        this.activeUsers = activeUsers;
    }

    @Transactional(readOnly = true)
    public List<ThesisReviewResponse> list(Long userId, Long thesisId) {
        InvestmentThesis thesis = requireOwnedThesis(userId, thesisId);
        return reviewRepository.findAllByThesisIdOrderByCreatedAtDesc(thesis.getId())
                .stream()
                .map(ThesisReviewResponse::from)
                .toList();
    }

    @Transactional
    public ThesisReviewResponse create(Long userId, Long thesisId, ThesisReviewRequest request) {
        InvestmentThesis thesis = requireOwnedThesis(userId, thesisId);
        thesis.setStatus(ThesisReviewPolicy.afterReview(thesis.getStatus(), request.verdict()));
        ThesisReview review = ThesisReview.builder()
                .thesis(thesis)
                .verdict(request.verdict())
                .note(request.note())
                .build();
        return ThesisReviewResponse.from(reviewRepository.save(review));
    }

    private InvestmentThesis requireOwnedThesis(Long userId, Long thesisId) {
        activeUsers.require(userId);
        return thesisRepository.findByIdAndUserId(thesisId, userId)
                .orElseThrow(() -> new NotFoundException("Thesis not found"));
    }

}
