package com.quantora.backend.portfolio.service;

import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.instrument.service.InstrumentService;
import com.quantora.backend.marketdata.MarketDataClient;
import com.quantora.backend.marketdata.MarketDataUnavailableException;
import com.quantora.backend.marketdata.model.CompanyProfile;
import com.quantora.backend.marketdata.model.CompanyQuote;
import com.quantora.backend.marketdata.model.PricePoint;
import com.quantora.backend.portfolio.dto.HoldingRequest;
import com.quantora.backend.portfolio.dto.HoldingResponse;
import com.quantora.backend.portfolio.dto.HoldingThesis;
import com.quantora.backend.portfolio.dto.HoldingUpdateRequest;
import com.quantora.backend.portfolio.dto.PerformanceResponse;
import com.quantora.backend.portfolio.dto.PortfolioResponse;
import com.quantora.backend.portfolio.entity.PortfolioHolding;
import com.quantora.backend.portfolio.exception.HoldingLimitReachedException;
import com.quantora.backend.portfolio.repository.PortfolioHoldingRepository;
import com.quantora.backend.portfolio.valuation.HoldingMerge;
import com.quantora.backend.portfolio.valuation.PerformanceSeries;
import com.quantora.backend.portfolio.valuation.PortfolioMath;
import com.quantora.backend.portfolio.valuation.PortfolioValuation;
import com.quantora.backend.reflect.service.ThesisService;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.event.AccountDeletedEvent;
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Loads holdings and market data, then delegates every calculation to the pure classes in
 * {@code portfolio.valuation}.
 */
@Service
public class PortfolioService {

    static final int MAX_HOLDINGS = 100;

    private static final int MAX_PARALLEL_LOOKUPS = 8;
    private static final int MAX_MERGE_ATTEMPTS = 8;

    private final PortfolioHoldingRepository holdingRepository;
    private final ActiveUsers activeUsers;
    private final InstrumentService instrumentService;
    private final MarketDataClient marketDataClient;
    private final ThesisService thesisService;

    public PortfolioService(
            PortfolioHoldingRepository holdingRepository,
            ActiveUsers activeUsers,
            InstrumentService instrumentService,
            MarketDataClient marketDataClient,
            ThesisService thesisService
    ) {
        this.holdingRepository = holdingRepository;
        this.activeUsers = activeUsers;
        this.instrumentService = instrumentService;
        this.marketDataClient = marketDataClient;
        this.thesisService = thesisService;
    }

    public PortfolioResponse get(Long userId) {
        activeUsers.require(userId);
        List<PortfolioHolding> holdings = holdingRepository.findAllByUserIdOrderByCreatedAtAsc(userId);
        Map<String, HoldingThesis> theses = thesisService.latestStatusBySymbol(userId).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> new HoldingThesis(entry.getValue().id(), entry.getValue().status())));
        List<CompanyQuote> quotes = parallel(holdings, holding -> quoteFor(holding.getSymbol()).orElse(null));
        return PortfolioValuation.value(holdings, quotes, theses);
    }

    /**
     * Not {@code @Transactional}, like {@code WatchlistService.add}: a racing insert for
     * the same symbol must fail in its own transaction before we fall back to merging.
     * A merge that loses the optimistic-lock race reloads the row and merges again, so
     * two concurrent adds both count.
     */
    public HoldingResponse add(Long userId, HoldingRequest request) {
        User user = activeUsers.require(userId);
        CompanyProfile company = instrumentService.getBySymbol(request.symbol());
        for (int attempt = 1; ; attempt++) {
            try {
                return addOnce(user, company, request);
            } catch (OptimisticLockingFailureException conflict) {
                if (attempt >= MAX_MERGE_ATTEMPTS) {
                    throw conflict;
                }
            }
        }
    }

    @Transactional
    public HoldingResponse update(Long userId, Long holdingId, HoldingUpdateRequest request) {
        activeUsers.require(userId);
        PortfolioHolding holding = requireOwned(userId, holdingId);
        holding.setShares(request.shares());
        holding.setAveragePrice(request.averagePrice());
        holding.setPurchaseDate(request.purchaseDate());
        return PortfolioValuation.holding(holdingRepository.save(holding), null);
    }

    @Transactional
    public void remove(Long userId, Long holdingId) {
        activeUsers.require(userId);
        holdingRepository.delete(requireOwned(userId, holdingId));
    }

    public PerformanceResponse performance(Long userId) {
        activeUsers.require(userId);
        List<PortfolioHolding> holdings = holdingRepository.findAllByUserIdOrderByCreatedAtAsc(userId);
        String currency = PortfolioValuation.singleCurrency(holdings);
        if (holdings.isEmpty() || currency == null) {
            return PerformanceSeries.build(holdings, List.of(), currency, List.of());
        }
        List<List<PricePoint>> histories = parallel(holdings, holding -> pricesFor(holding.getSymbol()));
        List<PricePoint> benchmark = PerformanceSeries.benchmarkApplies(currency)
                ? pricesFor(PerformanceSeries.BENCHMARK_SYMBOL)
                : List.of();
        return PerformanceSeries.build(holdings, histories, currency, benchmark);
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onAccountDeleted(AccountDeletedEvent event) {
        holdingRepository.deleteAllByUserId(event.userId());
    }

    private HoldingResponse addOnce(User user, CompanyProfile company, HoldingRequest request) {
        Long userId = user.getId();
        String symbol = company.symbol();
        Optional<PortfolioHolding> existing = holdingRepository.findByUserIdAndSymbol(userId, symbol);
        if (existing.isPresent()) {
            return merge(existing.get(), request);
        }
        if (holdingRepository.countByUserId(userId) >= MAX_HOLDINGS) {
            throw new HoldingLimitReachedException(MAX_HOLDINGS);
        }
        try {
            PortfolioHolding saved = holdingRepository.saveAndFlush(PortfolioHolding.builder()
                    .user(user)
                    .symbol(symbol)
                    .name(company.name())
                    .currency(PortfolioMath.normalizeCurrency(company.currency()))
                    .shares(request.shares())
                    .averagePrice(request.averagePrice())
                    .purchaseDate(request.purchaseDate())
                    .build());
            return PortfolioValuation.holding(saved, company.quote());
        } catch (DataIntegrityViolationException raced) {
            return holdingRepository.findByUserIdAndSymbol(userId, symbol)
                    .map(holding -> merge(holding, request))
                    .orElseThrow(() -> raced);
        }
    }

    private HoldingResponse merge(PortfolioHolding holding, HoldingRequest request) {
        HoldingMerge.apply(holding, request.shares(), request.averagePrice(), request.purchaseDate());
        return PortfolioValuation.holding(holdingRepository.save(holding), null);
    }

    private PortfolioHolding requireOwned(Long userId, Long holdingId) {
        return holdingRepository.findByIdAndUserId(holdingId, userId)
                .orElseThrow(() -> new NotFoundException("Holding not found"));
    }

    private Optional<CompanyQuote> quoteFor(String symbol) {
        try {
            return marketDataClient.fetchCompany(symbol).map(CompanyProfile::quote);
        } catch (MarketDataUnavailableException | TooManyRequestsException ex) {
            return Optional.empty();
        }
    }

    private List<PricePoint> pricesFor(String symbol) {
        try {
            return marketDataClient.fetchPrices(symbol);
        } catch (MarketDataUnavailableException | TooManyRequestsException ex) {
            return List.of();
        }
    }

    /** Market-data lookups in parallel, at most {@link #MAX_PARALLEL_LOOKUPS} at a time. */
    private static <T, R> List<R> parallel(List<T> items, Function<T, R> task) {
        if (items.size() <= 1) {
            return items.stream().map(task).collect(Collectors.toCollection(ArrayList::new));
        }
        Semaphore permits = new Semaphore(MAX_PARALLEL_LOOKUPS);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<R>> futures = items.stream().map(item -> executor.submit(() -> {
                permits.acquire();
                try {
                    return task.apply(item);
                } finally {
                    permits.release();
                }
            })).toList();
            List<R> results = new ArrayList<>();
            for (Future<R> future : futures) {
                results.add(future.get());
            }
            return results;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MarketDataUnavailableException(ex);
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new MarketDataUnavailableException(ex);
        }
    }
}
