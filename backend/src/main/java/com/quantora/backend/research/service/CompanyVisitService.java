package com.quantora.backend.research.service;

import java.util.Set;
import java.util.EnumSet;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.context.event.EventListener;
import com.quantora.backend.user.event.AccountDeletedEvent;
import com.quantora.backend.research.enums.ResearchArea;
import com.quantora.backend.research.dto.ResearchProgressResponse;
import com.quantora.backend.instrument.InstrumentSymbols;
import com.quantora.backend.research.dto.CompanyVisitResponse;
import com.quantora.backend.research.entity.CompanyVisit;
import com.quantora.backend.research.enums.ResearchSection;
import com.quantora.backend.research.repository.CompanyVisitRepository;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class CompanyVisitService {

    private final CompanyVisitRepository companyVisitRepository;
    private final ActiveUsers activeUsers;

    public CompanyVisitService(CompanyVisitRepository companyVisitRepository, ActiveUsers activeUsers) {
        this.companyVisitRepository = companyVisitRepository;
        this.activeUsers = activeUsers;
    }

    @Transactional(readOnly = true)
    public List<CompanyVisitResponse> list(Long userId) {
        activeUsers.require(userId);
        return companyVisitRepository.findAllByUserIdOrderByLastViewedAtDesc(userId).stream()
                .map(CompanyVisitResponse::from)
                .toList();
    }

    /**
     * Deliberately not {@code @Transactional}: each repository call below gets its own
     * transaction from Spring Data. That matters here because a racing insert (two visits
     * for the same company arriving at once, e.g. a double-mounted React effect) must fail
     * and roll back in its own transaction; catching it inside one shared transaction left
     * Hibernate's session unusable for the fallback read that follows.
     */
    public CompanyVisitResponse recordVisit(Long userId, String rawSymbol, ResearchSection section) {
        User user = activeUsers.require(userId);
        String symbol = InstrumentSymbols.normalize(rawSymbol);
        LocalDateTime now = LocalDateTime.now();

        CompanyVisit visit = companyVisitRepository.findByUserIdAndSymbol(userId, symbol).orElse(null);
        if (visit == null) {
            CompanyVisit created = CompanyVisit.builder()
                    .user(user)
                    .symbol(symbol)
                    .maxSectionRank(section.ordinal())
                    .viewCount(1)
                    .firstViewedAt(now)
                    .lastViewedAt(now)
                    .build();
            try {
                return CompanyVisitResponse.from(companyVisitRepository.saveAndFlush(created));
            } catch (DataIntegrityViolationException raced) {
                // The other request's insert already committed; fall through and update
                // the row it created instead of failing this one.
                visit = companyVisitRepository.findByUserIdAndSymbol(userId, symbol).orElseThrow(() -> raced);
            }
        }

        visit.setMaxSectionRank(Math.max(visit.getMaxSectionRank(), section.ordinal()));
        visit.setViewCount(visit.getViewCount() + 1);
        visit.setLastViewedAt(now);
        return CompanyVisitResponse.from(companyVisitRepository.save(visit));
    }

    @Transactional(readOnly = true)
    public long count(Long userId) {
        activeUsers.require(userId);
        return companyVisitRepository.countByUserId(userId);
    }

    @Transactional(readOnly = true)
    public ResearchProgressResponse progress(Long userId, String rawSymbol) {
        activeUsers.require(userId);
        String symbol = InstrumentSymbols.normalize(rawSymbol);
        return companyVisitRepository.findByUserIdAndSymbol(userId, symbol)
                .map(CompanyVisitService::toProgress)
                .orElseGet(() -> new ResearchProgressResponse(symbol, List.of()));
    }

    /**
     * Not {@code @Transactional}: when the company was never visited, the visit row is created
     * through {@link #recordVisit}, which handles a racing insert in its own transaction.
     */
    public ResearchProgressResponse saveProgress(Long userId, String rawSymbol, Set<ResearchArea> areas) {
        String symbol = InstrumentSymbols.normalize(rawSymbol);
        CompanyVisit visit = companyVisitRepository.findByUserIdAndSymbol(userId, symbol).orElse(null);
        if (visit == null) {
            recordVisit(userId, symbol, ResearchSection.RESEARCH);
            visit = companyVisitRepository.findByUserIdAndSymbol(userId, symbol).orElseThrow();
        } else {
            activeUsers.require(userId);
        }
        visit.setReviewedAreas(areas.isEmpty() ? EnumSet.noneOf(ResearchArea.class) : EnumSet.copyOf(areas));
        return toProgress(companyVisitRepository.save(visit));
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onAccountDeleted(AccountDeletedEvent event) {
        companyVisitRepository.deleteAllByUserId(event.userId());
    }

    private static ResearchProgressResponse toProgress(CompanyVisit visit) {
        return new ResearchProgressResponse(visit.getSymbol(), List.copyOf(visit.getReviewedAreas()));
    }
}
