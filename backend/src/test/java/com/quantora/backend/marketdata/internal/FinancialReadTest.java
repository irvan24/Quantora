package com.quantora.backend.marketdata.internal;

import com.quantora.backend.marketdata.CachingMarketDataClient;
import com.quantora.backend.marketdata.fmp.FmpMarketDataClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class FinancialReadTest {
    private static final String SERVICE_KEY = "fixture-service-key-not-for-prod";
    private static final String PROFILE = """
            [{"symbol":"DEMO","companyName":"Demo","exchange":"NASDAQ","currency":"USD",
              "sector":"Technology","industry":"Software"}]
            """;

    private MockRestServiceServer fmp;
    private FinancialReadGrants grants;
    private FinancialReadController controller;
    private final UUID requestId = UUID.randomUUID();

    @BeforeEach
    void configure() {
        var builder = RestClient.builder().baseUrl("https://fmp.invalid");
        fmp = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        var provider = new FmpMarketDataClient(builder.build(), "fixture", new ObjectMapper());
        controller = new FinancialReadController(new CachingMarketDataClient(provider, Duration.ofHours(6)),
                grants = new FinancialReadGrants(true, SERVICE_KEY));
    }

    private FinancialReadController.Read query(String query, String symbol, String exchange, String period,
                                               com.quantora.backend.marketdata.FinancialRead.Metric metric, Integer year) {
        return new FinancialReadController.Read(query, symbol, exchange, period, metric, year, null);
    }

    @Test
    void rejectsMalformedExchangeAndControlCharactersBeforeAnyProviderCall() {
        var grant = grants.issue(requestId, Duration.ofSeconds(20));
        assertThat(controller.read("profile", SERVICE_KEY, grant, requestId.toString(), 1,
                query(null, "DEMO", "NASDAQ\nNEXT", null, null, null)).getStatusCode().value()).isEqualTo(400);
        assertThat(controller.read("search", SERVICE_KEY, grant, requestId.toString(), 2,
                query("A\nB", null, null, null, null, null)).getStatusCode().value()).isEqualTo(400);
        fmp.verify();
    }

    @Test
    void revocationDuringFetchPreventsReturningTheObservation() {
        var grant = grants.issue(requestId, Duration.ofSeconds(20));
        fmp.expect(requestTo(containsString("/profile?"))).andRespond(request -> {
            grants.revoke(grant);
            return withSuccess(PROFILE, MediaType.APPLICATION_JSON).createResponse(request);
        });
        var result = controller.read("profile", SERVICE_KEY, grant, requestId.toString(), 1,
                query(null, "DEMO", "NASDAQ", null, null, null));
        assertThat(result.getStatusCode().value()).isEqualTo(403);
        assertThat(result.getBody().toString()).doesNotContain("NASDAQ", "DEMO");
        fmp.verify();
    }

    @Test
    void identityUsesOneProviderCallAndSharesCache() {
        fmp.expect(requestTo(containsString("/profile?"))).andRespond(withSuccess(PROFILE, MediaType.APPLICATION_JSON));
        String grant = grants.issue(requestId, Duration.ofSeconds(20));
        var input = query(null, "demo", "NASDAQ", null, null, null);
        var first = controller.read("profile", SERVICE_KEY, grant, requestId.toString(), 1, input);
        var cached = controller.read("profile", SERVICE_KEY, grant, requestId.toString(), 2, input);
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(cached.getBody()).isEqualTo(first.getBody());
        assertThat(first.getBody().toString()).contains("Technology", "Software", "NASDAQ", "FMP");
        assertThat(controller.read("profile", SERVICE_KEY, grant, requestId.toString(), 3,
                query(null, "DEMO", "LSE", null, null, null)).getStatusCode().value()).isEqualTo(404);
        fmp.verify();
    }

    @Test
    void preservesListingsAndRejectsGrantReplayAndCrossRequestUse() {
        fmp.expect(requestTo(containsString("/search-name?"))).andRespond(withSuccess("""
                [{"symbol":"DEMO","name":"Demo","exchange":"NASDAQ","currency":"USD"},
                 {"symbol":"DEMO.L","name":"Demo","exchange":"LSE","currency":"GBP"}]
                """, MediaType.APPLICATION_JSON));
        fmp.expect(requestTo(containsString("/search-symbol?"))).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        var input = query("demo", null, null, null, null, null);
        String grant = grants.issue(requestId, Duration.ofSeconds(20));
        assertThat(controller.read("search", "wrong-key", grant, requestId.toString(), 1, input)
                .getStatusCode().value()).isEqualTo(403);
        assertThat(controller.read("search", SERVICE_KEY, grant, UUID.randomUUID().toString(), 1, input)
                .getStatusCode().value()).isEqualTo(403);
        assertThat(controller.read("search", SERVICE_KEY, grant, requestId.toString(), 1, input).getBody().toString())
                .contains("ambiguous_listing", "GBP", "USD");
        assertThat(controller.read("search", SERVICE_KEY, grant, requestId.toString(), 1, input)
                .getStatusCode().value()).isEqualTo(403);
        grants.revoke(grant);
        assertThat(controller.read("search", SERVICE_KEY, grant, requestId.toString(), 2, input)
                .getStatusCode().value()).isEqualTo(403);
        String expired = grants.issue(requestId, Duration.ZERO);
        assertThat(controller.read("search", SERVICE_KEY, expired, requestId.toString(), 1, input)
                .getStatusCode().value()).isEqualTo(403);
        fmp.verify();
    }

    @Test
    void retainsFiscalPeriodPrecisionCurrencyAndMissingValues() {
        fmp.expect(requestTo(containsString("/profile?"))).andRespond(withSuccess(PROFILE, MediaType.APPLICATION_JSON));
        fmp.expect(requestTo(containsString("period=annual"))).andRespond(withSuccess("""
                [{"symbol":"DEMO","fiscalYear":"2025","period":"FY","date":"2024-12-31","filingDate":"2025-02-01",
                  "reportedCurrency":"CAD","revenue":123456789012345.12345678},
                 {"symbol":"DEMO","fiscalYear":"2024","period":"FY","date":"2023-12-31","reportedCurrency":"CAD","revenue":0},
                 {"symbol":"DEMO","fiscalYear":"2023","period":"FY","date":"2022-12-31","reportedCurrency":"CAD"}]
                """, MediaType.APPLICATION_JSON));
        fmp.expect(requestTo(containsString("period=quarter"))).andRespond(withSuccess("""
                [{"symbol":"DEMO","fiscalYear":"2025","period":"Q1","date":"2025-01-31","reportedCurrency":"CAD","revenue":7}]
                """, MediaType.APPLICATION_JSON));
        var revenue = com.quantora.backend.marketdata.FinancialRead.Metric.revenue;
        String grant = grants.issue(requestId, Duration.ofSeconds(20));
        var annual = controller.read("statements", SERVICE_KEY, grant, requestId.toString(), 1,
                query(null, "DEMO", null, "annual", revenue, null));
        assertThat(annual.getBody().toString()).contains("123456789012345.12345678", "value=0", "value=null",
                "CAD", "scale=1", "fiscalYear=2025", "periodEnd=2024-12-31", "reportingDate=2025-02-01");
        assertThat(controller.read("statements", SERVICE_KEY, grant, requestId.toString(), 2,
                query(null, "DEMO", null, "quarterly", revenue, 2025)).getBody().toString()).contains("fiscalPeriod=Q1");
        assertThat(controller.read("statements", SERVICE_KEY, grant, requestId.toString(), 3,
                query(null, "DEMO", null, "ttm", revenue, null)).getStatusCode().value()).isEqualTo(400);
        fmp.verify();
    }

    @Test
    void providerErrorsDoNotBecomeUnknownAndRateLimitStopsOtherKeys() {
        fmp.expect(requestTo(containsString("symbol=A"))).andRespond(withServerError());
        fmp.expect(requestTo(containsString("symbol=B"))).andRespond(withRawStatus(429));
        var grant = grants.issue(requestId, Duration.ofSeconds(20));
        assertThat(controller.read("profile", SERVICE_KEY, grant, requestId.toString(), 1,
                query(null, "A", null, null, null, null)).getBody()).isEqualTo(Map.of("error", "provider_unavailable"));
        for (int i = 2; i <= 3; i++) {
            assertThat(controller.read("profile", SERVICE_KEY, grant, requestId.toString(), i,
                    query(null, i == 2 ? "B" : "C", null, null, null, null)).getBody())
                    .isEqualTo(Map.of("error", "rate_limited"));
        }
        fmp.verify();
    }

    @Test
    void acceptsEightOrderedReadsAndRejectsTheNinth() {
        String grant = grants.issue(requestId, Duration.ofSeconds(20));
        for (int sequence = 1; sequence <= 8; sequence++) {
            assertThat(grants.consume(grant, requestId.toString(), sequence)).isTrue();
        }
        assertThat(grants.consume(grant, requestId.toString(), 9)).isFalse();
    }
}
