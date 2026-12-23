package com.quantora.backend.economy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class EconomicDataService {
    private static final Logger log = LoggerFactory.getLogger(EconomicDataService.class);
    private final EconomicDataRepository repository;
    private final boolean commercial;
    private final Duration staleAfter;

    EconomicDataService(EconomicDataRepository repository,
                        @Value("${sapio.economy.commercial:true}") boolean commercial,
                        @Value("${sapio.economy.stale-after:PT72H}") Duration staleAfter) {
        if (staleAfter.isNegative() || staleAfter.isZero()) throw new IllegalArgumentException("Invalid stale threshold");
        this.repository = repository;
        this.commercial = commercial;
        this.staleAfter = staleAfter;
    }

    enum Availability { AVAILABLE, STALE, MISSING, UNSUPPORTED, PROVIDER_UNAVAILABLE, NOT_LICENSED }
    record Country(String code, String name, Availability availability) {}
    record Source(String provider, String dataset, String datasetVersion, String seriesKey,
                  String producer, boolean producerVerified, String url, String attribution) {}
    record Indicator(String id, String name, String description, String category, String frequency,
                     String unit, String methodology, String adjustment, int registryVersion,
                     Source source, Availability availability, Instant lastSuccessfulSync) {}
    record Observation(String indicatorId, LocalDate periodStart, LocalDate periodEnd, BigDecimal value,
                       String frequency, String unit, String status, Instant retrievedAt,
                       LocalDate publishedOn, Source source, Availability availability, boolean locallyRevised) {}
    record OverviewItem(Indicator indicator, Observation latest) {}
    record Overview(String countryCode, Availability availability, List<OverviewItem> indicators) {}
    record History(String countryCode, String indicatorId, Availability availability, Indicator indicator,
                   LocalDate from, LocalDate to, List<Observation> observations) {}

    List<Country> countries() {
        var series = repository.series();
        return repository.countries().stream().map(country -> {
            var items = overview(country.code(), series);
            return new Country(country.code(), country.name(), items.availability());
        }).toList();
    }

    Overview overview(String countryCode) {
        return overview(countryCode, repository.series());
    }

    private Overview overview(String code, List<EconomicSeries> series) {
        String country = code.toUpperCase(Locale.ROOT);
        var items = series.stream().filter(entry -> entry.countryCode().equals(country)).map(entry -> {
            var state = repository.syncState(entry.id());
            var points = entry.canDisplay(commercial)
                    ? repository.points(entry.id(), LocalDate.of(1900, 1, 1), LocalDate.now(ZoneOffset.UTC), true)
                    : List.<EconomicSeries.Point>of();
            var availability = availability(entry, state, points);
            return new OverviewItem(indicator(entry, state, availability),
                    points.isEmpty() ? null : observation(entry, points.getFirst(), availability));
        }).toList();
        var summary = List.of(Availability.AVAILABLE, Availability.STALE, Availability.PROVIDER_UNAVAILABLE,
                        Availability.NOT_LICENSED, Availability.MISSING).stream()
                .filter(value -> items.stream().anyMatch(item -> item.indicator().availability() == value))
                .findFirst().orElse(Availability.UNSUPPORTED);
        return new Overview(country, summary, items);
    }

    History history(String code, String id, LocalDate from, LocalDate to) {
        var today = LocalDate.now(ZoneOffset.UTC);
        if (to == null) to = today;
        if (from == null) from = to.minusYears(5);
        if (from.isAfter(to) || to.isAfter(today) || from.isBefore(LocalDate.of(1900, 1, 1))
                || ChronoUnit.MONTHS.between(from.withDayOfMonth(1), to.withDayOfMonth(1)) >= 240) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid economic date range (maximum 240 months)");
        }
        String country = code.toUpperCase(Locale.ROOT);
        var series = repository.series().stream()
                .filter(entry -> entry.countryCode().equals(country) && entry.indicatorId().equals(id))
                .findFirst().orElse(null);
        if (series == null) return new History(country, id, Availability.UNSUPPORTED, null, from, to, List.of());
        var state = repository.syncState(series.id());
        var points = series.canDisplay(commercial)
                ? repository.points(series.id(), series.periodStart(from), series.periodStart(to), false)
                : List.<EconomicSeries.Point>of();
        var availability = availability(series, state, points);
        var values = points.reversed().stream().map(point -> observation(series, point, availability)).toList();
        return new History(country, id, availability, indicator(series, state, availability), from, to, values);
    }

    private Availability availability(EconomicSeries series, EconomicDataRepository.SyncState state,
                                      List<EconomicSeries.Point> points) {
        if (!series.canDisplay(commercial)) {
            log.debug("Economic read blocked by licensing or feed approval series={}", series.id());
            return Availability.NOT_LICENSED;
        }
        boolean failed = "FAILED".equals(state.outcome());
        if (points.stream().noneMatch(point -> point.value() != null)) {
            return failed ? Availability.PROVIDER_UNAVAILABLE : Availability.MISSING;
        }
        return failed || state.lastSuccess() == null || state.lastSuccess().plus(staleAfter).isBefore(Instant.now())
                ? Availability.STALE : Availability.AVAILABLE;
    }

    private static Source source(EconomicSeries series) {
        return new Source(series.provider(), series.dataset(), series.version(), series.key(), series.producer(),
                series.producerVerified(), series.source(), series.attribution());
    }

    private static Indicator indicator(EconomicSeries series, EconomicDataRepository.SyncState state, Availability availability) {
        return new Indicator(series.indicatorId(), series.name(), series.description(), series.category(),
                series.frequency(), series.unit(), series.methodology(), series.adjustment(), series.registryVersion(),
                source(series), availability, availability == Availability.NOT_LICENSED ? null : state.lastSuccess());
    }

    private static Observation observation(EconomicSeries series, EconomicSeries.Point point, Availability availability) {
        return new Observation(series.indicatorId(), point.period(), point.period().plusMonths(series.monthsPerPeriod()).minusDays(1),
                point.value(), series.frequency(), series.unit(), point.status(), point.retrievedAt(),
                point.publishedOn(), source(series), point.value() == null ? Availability.MISSING : availability,
                point.locallyRevised());
    }
}
