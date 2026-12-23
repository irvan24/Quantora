package com.quantora.backend.reflect.service;

import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.common.web.PageResponse;
import com.quantora.backend.instrument.InstrumentSymbols;
import com.quantora.backend.reflect.dto.ThesisRequest;
import com.quantora.backend.reflect.dto.ThesisResponse;
import com.quantora.backend.reflect.dto.ThesisStatusView;
import com.quantora.backend.reflect.entity.InvestmentThesis;
import com.quantora.backend.reflect.entity.ThesisReview;
import com.quantora.backend.reflect.enums.ThesisStatus;
import com.quantora.backend.reflect.repository.InvestmentThesisRepository;
import com.quantora.backend.reflect.repository.ThesisDraftRepository;
import com.quantora.backend.reflect.repository.ThesisReviewRepository;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.event.AccountDeletedEvent;
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ThesisService {

    private final InvestmentThesisRepository thesisRepository;
    private final ThesisReviewRepository thesisReviewRepository;
    private final ThesisDraftRepository draftRepository;
    private final ActiveUsers activeUsers;

    public ThesisService(
            InvestmentThesisRepository thesisRepository,
            ThesisReviewRepository thesisReviewRepository,
            ThesisDraftRepository draftRepository,
            ActiveUsers activeUsers
    ) {
        this.thesisRepository = thesisRepository;
        this.thesisReviewRepository = thesisReviewRepository;
        this.draftRepository = draftRepository;
        this.activeUsers = activeUsers;
    }

    @Transactional(readOnly = true)
    public PageResponse<ThesisResponse> list(Long userId, String rawSymbol, Pageable pageable) {
        activeUsers.require(userId);
        Page<InvestmentThesis> page = rawSymbol == null || rawSymbol.isBlank()
                ? thesisRepository.findAllByUserId(userId, pageable)
                : thesisRepository.findAllByUserIdAndSymbol(userId, InstrumentSymbols.normalize(rawSymbol), pageable);
        Map<Long, ThesisReview> latest = latestReviews(page.getContent());
        LocalDateTime now = LocalDateTime.now();
        return PageResponse.of(page, thesis -> respond(thesis, latest.get(thesis.getId()), now));
    }

    @Transactional(readOnly = true)
    public ThesisResponse get(Long userId, Long thesisId) {
        activeUsers.require(userId);
        InvestmentThesis thesis = requireOwned(userId, thesisId);
        return respond(thesis, latestReviews(List.of(thesis)).get(thesis.getId()), LocalDateTime.now());
    }

    @Transactional
    public ThesisResponse create(Long userId, ThesisRequest request) {
        User user = activeUsers.require(userId);
        String symbol = normalizeSymbol(request.symbol());
        InvestmentThesis thesis = InvestmentThesis.builder()
                .user(user)
                .title(request.title())
                .symbol(symbol)
                .thesisBody(request.thesisBody())
                .invalidation(request.invalidation())
                .points(request.points())
                .status(ThesisReviewPolicy.afterSave(null, request.status()))
                .build();
        InvestmentThesis saved = thesisRepository.save(thesis);
        if (symbol != null) {
            // The autosaved working copy is now the thesis itself.
            draftRepository.deleteByUserIdAndSymbol(userId, symbol);
        }
        return respond(saved, null, LocalDateTime.now());
    }

    @Transactional
    public ThesisResponse update(Long userId, Long thesisId, ThesisRequest request) {
        activeUsers.require(userId);
        InvestmentThesis thesis = requireOwned(userId, thesisId);
        thesis.setTitle(request.title());
        thesis.setSymbol(normalizeSymbol(request.symbol()));
        thesis.setThesisBody(request.thesisBody());
        thesis.setInvalidation(request.invalidation());
        thesis.setPoints(request.points());
        thesis.setStatus(ThesisReviewPolicy.afterSave(thesis.getStatus(), request.status()));
        InvestmentThesis saved = thesisRepository.save(thesis);
        return respond(saved, latestReviews(List.of(saved)).get(saved.getId()), LocalDateTime.now());
    }

    @Transactional
    public void delete(Long userId, Long thesisId) {
        activeUsers.require(userId);
        thesisRepository.delete(requireOwned(userId, thesisId));
    }

    @Transactional(readOnly = true)
    public long count(Long userId) {
        activeUsers.require(userId);
        return thesisRepository.countByUserId(userId);
    }

    /** Saved theses whose status, or stale confirmation, calls for a review. Drafts never do. */
    @Transactional(readOnly = true)
    public long countNeedingReview(Long userId) {
        return health(userId).review();
    }

    public record Health(long active, long review, long drafts) {}

    @Transactional(readOnly = true)
    public Health health(Long userId) {
        activeUsers.require(userId);
        List<InvestmentThesis> theses = thesisRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
        Map<Long, ThesisReview> latest = latestReviews(theses);
        LocalDateTime now = LocalDateTime.now();
        long active = 0, review = 0, drafts = 0;
        for (var thesis : theses) {
            switch (effectiveStatus(thesis, latest.get(thesis.getId()), now)) {
                case ACTIVE -> active++;
                case NEEDS_REVIEW -> review++;
                case DRAFT -> drafts++;
                case ARCHIVED -> { }
            }
        }
        return new Health(active, review, drafts);
    }

    /** Latest thesis per symbol with its effective status, for views that join theses by company. */
    @Transactional(readOnly = true)
    public Map<String, ThesisStatusView> latestStatusBySymbol(Long userId) {
        activeUsers.require(userId);
        List<InvestmentThesis> theses = thesisRepository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .filter(thesis -> thesis.getSymbol() != null && !thesis.getSymbol().isBlank())
                .toList();
        Map<Long, ThesisReview> latest = latestReviews(theses);
        LocalDateTime now = LocalDateTime.now();
        Map<String, ThesisStatusView> bySymbol = new LinkedHashMap<>();
        for (InvestmentThesis thesis : theses) {
            bySymbol.computeIfAbsent(thesis.getSymbol(), symbol ->
                    new ThesisStatusView(thesis.getId(), symbol, effectiveStatus(thesis, latest.get(thesis.getId()), now)));
        }
        return bySymbol;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onAccountDeleted(AccountDeletedEvent event) {
        draftRepository.deleteAllByUserId(event.userId());
        thesisRepository.deleteAllByUserId(event.userId());
    }

    private InvestmentThesis requireOwned(Long userId, Long thesisId) {
        return thesisRepository.findByIdAndUserId(thesisId, userId)
                .orElseThrow(() -> new NotFoundException("Thesis not found"));
    }

    private Map<Long, ThesisReview> latestReviews(List<InvestmentThesis> theses) {
        if (theses.isEmpty()) {
            return Map.of();
        }
        return thesisReviewRepository
                .findAllByThesisIdInOrderByCreatedAtDesc(theses.stream().map(InvestmentThesis::getId).toList())
                .stream()
                .collect(Collectors.toMap(review -> review.getThesis().getId(), review -> review, (first, second) -> first));
    }

    private static ThesisResponse respond(InvestmentThesis thesis, ThesisReview latestReview, LocalDateTime now) {
        return ThesisResponse.from(thesis, effectiveStatus(thesis, latestReview, now));
    }

    private static ThesisStatus effectiveStatus(InvestmentThesis thesis, ThesisReview latestReview, LocalDateTime now) {
        return ThesisReviewPolicy.effectiveStatus(thesis.getStatus(), latestReview, now);
    }

    private static String normalizeSymbol(String raw) {
        return raw == null ? null : InstrumentSymbols.normalize(raw);
    }
}
