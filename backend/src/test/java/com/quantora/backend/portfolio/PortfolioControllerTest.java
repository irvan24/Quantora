package com.quantora.backend.portfolio;

import com.jayway.jsonpath.JsonPath;
import com.quantora.backend.portfolio.entity.PortfolioHolding;
import com.quantora.backend.portfolio.repository.PortfolioHoldingRepository;
import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PortfolioControllerTest extends ApiTestSupport {

    @Autowired
    private PortfolioHoldingRepository holdingRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void portfolioRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/portfolio")).andExpect(status().isUnauthorized());
        mockMvc.perform(jsonPost("/api/portfolio/holdings", holding("AAPL", "1", "1"))).andExpect(status().isUnauthorized());
    }

    @Test
    void emptyPortfolioHasNoTotals() throws Exception {
        Session session = register(uniqueEmail("portfolio-empty"));

        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.holdings", hasSize(0)))
                .andExpect(jsonPath("$.summary.holdingsCount").value(0))
                .andExpect(jsonPath("$.summary.marketValue").value(nullValue()));
    }

    @Test
    void addedHoldingIsValuedFromTheLatestQuote() throws Exception {
        Session session = register(uniqueEmail("portfolio-add"));

        mockMvc.perform(jsonPost("/api/portfolio/holdings", holding("aapl", "10", "150")).with(bearer(session.accessToken())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.symbol").value("AAPL"))
                .andExpect(jsonPath("$.currency").value("USD"));

        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.holdings", hasSize(1)))
                .andExpect(jsonPath("$.holdings[0].shares").value(10))
                .andExpect(jsonPath("$.holdings[0].price").value(closeTo(189.50, 1e-9)))
                .andExpect(jsonPath("$.holdings[0].marketValue").value(closeTo(1895.0, 1e-9)))
                .andExpect(jsonPath("$.holdings[0].costBasis").value(closeTo(1500.0, 1e-9)))
                .andExpect(jsonPath("$.holdings[0].totalReturnPercent").value(closeTo(0.263333, 1e-9)))
                .andExpect(jsonPath("$.holdings[0].weight").value(closeTo(1.0, 1e-9)))
                .andExpect(jsonPath("$.holdings[0].thesis").value(nullValue()))
                .andExpect(jsonPath("$.summary.currency").value("USD"))
                .andExpect(jsonPath("$.summary.totalReturn").value(closeTo(395.0, 1e-9)))
                .andExpect(jsonPath("$.summary.dayChange").value(closeTo(32.4, 1e-9)))
                .andExpect(jsonPath("$.summary.dayChangePercent").value(closeTo(0.017395, 1e-9)));
    }

    @Test
    void addingTheSameSymbolMergesAtTheWeightedAveragePrice() throws Exception {
        Session session = register(uniqueEmail("portfolio-merge"));

        mockMvc.perform(jsonPost("/api/portfolio/holdings", holding("AAPL", "10", "100")).with(bearer(session.accessToken())))
                .andExpect(status().isCreated());
        mockMvc.perform(jsonPost("/api/portfolio/holdings", holding("AAPL", "30", "200")).with(bearer(session.accessToken())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shares").value(40))
                .andExpect(jsonPath("$.averagePrice").value(175));

        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.holdings", hasSize(1)));
    }

    @Test
    void unknownSymbolIsRejectedAndNotStored() throws Exception {
        Session session = register(uniqueEmail("portfolio-unknown"));

        mockMvc.perform(jsonPost("/api/portfolio/holdings", holding("ZZZZ", "1", "10")).with(bearer(session.accessToken())))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.holdings", hasSize(0)));
    }

    @Test
    void nonPositiveSharesAndFutureDatesAreRejected() throws Exception {
        Session session = register(uniqueEmail("portfolio-invalid"));

        mockMvc.perform(jsonPost("/api/portfolio/holdings", holding("AAPL", "0", "10")).with(bearer(session.accessToken())))
                .andExpect(status().isBadRequest());
        mockMvc.perform(jsonPost("/api/portfolio/holdings", holding("AAPL", "1", "-5")).with(bearer(session.accessToken())))
                .andExpect(status().isBadRequest());

        Map<String, Object> future = holding("AAPL", "1", "10");
        future.put("purchaseDate", LocalDate.now().plusDays(2).toString());
        mockMvc.perform(jsonPost("/api/portfolio/holdings", future).with(bearer(session.accessToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mergingCannotGrowSharesPastTheValidatedSize() throws Exception {
        Session session = register(uniqueEmail("portfolio-overflow"));
        addHolding(session, "AAPL", "999999999999", "1");

        mockMvc.perform(jsonPost("/api/portfolio/holdings", holding("AAPL", "1", "1")).with(bearer(session.accessToken())))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.holdings[0].shares").value(999999999999L));
    }

    @Test
    void usersCannotEditOrRemoveAnotherUsersHolding() throws Exception {
        Session alice = register(uniqueEmail("portfolio-alice"));
        Session bob = register(uniqueEmail("portfolio-bob"));
        long holdingId = addHolding(alice, "AAPL", "5", "120");

        mockMvc.perform(jsonPut("/api/portfolio/holdings/" + holdingId, Map.of("shares", "1", "averagePrice", "1"))
                        .with(bearer(bob.accessToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/portfolio/holdings/" + holdingId).with(bearer(bob.accessToken())))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/portfolio").with(bearer(bob.accessToken())))
                .andExpect(jsonPath("$.holdings", hasSize(0)));
        mockMvc.perform(get("/api/portfolio").with(bearer(alice.accessToken())))
                .andExpect(jsonPath("$.holdings[0].shares").value(5));
    }

    @Test
    void ownerCanEditAndRemoveAHolding() throws Exception {
        Session session = register(uniqueEmail("portfolio-edit"));
        long holdingId = addHolding(session, "AAPL", "5", "120");

        mockMvc.perform(jsonPut("/api/portfolio/holdings/" + holdingId, Map.of("shares", "8", "averagePrice", "110.5"))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shares").value(8))
                .andExpect(jsonPath("$.averagePrice").value(closeTo(110.5, 1e-9)));

        mockMvc.perform(delete("/api/portfolio/holdings/" + holdingId).with(bearer(session.accessToken())))
                .andExpect(status().isNoContent());
        assertThat(holdingRepository.findById(holdingId)).isEmpty();
    }

    @Test
    void holdingWithoutAPriceStaysOutOfTheTotals() throws Exception {
        Session session = register(uniqueEmail("portfolio-unpriced"));
        addHolding(session, "AAPL", "10", "150");
        insertHolding(session.email(), "MSFT", "USD");

        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.summary.holdingsCount").value(2))
                .andExpect(jsonPath("$.summary.pricedCount").value(1))
                .andExpect(jsonPath("$.summary.marketValue").value(closeTo(1895.0, 1e-9)))
                .andExpect(jsonPath("$.holdings[1].symbol").value("MSFT"))
                .andExpect(jsonPath("$.holdings[1].price").value(nullValue()))
                .andExpect(jsonPath("$.holdings[1].marketValue").value(nullValue()))
                .andExpect(jsonPath("$.holdings[1].weight").value(nullValue()));
    }

    @Test
    void mixedCurrenciesAreNotSummed() throws Exception {
        Session session = register(uniqueEmail("portfolio-mixed"));
        addHolding(session, "AAPL", "10", "150");
        insertHolding(session.email(), "SAP.DE", "EUR");

        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.summary.mixedCurrencies").value(true))
                .andExpect(jsonPath("$.summary.currency").value(nullValue()))
                .andExpect(jsonPath("$.summary.marketValue").value(nullValue()))
                .andExpect(jsonPath("$.holdings[0].weight").value(nullValue()));

        mockMvc.perform(get("/api/portfolio/performance").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.unavailableReason").value("MIXED_CURRENCIES"))
                .andExpect(jsonPath("$.points", hasSize(0)));
    }

    @Test
    void holdingShowsTheStatusOfItsLatestThesis() throws Exception {
        Session session = register(uniqueEmail("portfolio-thesis"));
        addHolding(session, "AAPL", "1", "100");

        mockMvc.perform(jsonPost("/api/theses", thesis("DRAFT")).with(bearer(session.accessToken())))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.holdings[0].thesis.status").value("DRAFT"));

        String saved = mockMvc.perform(jsonPost("/api/theses", thesis("ACTIVE")).with(bearer(session.accessToken())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.holdings[0].thesis.status").value("NEEDS_REVIEW"));

        Number thesisId = JsonPath.read(saved, "$.id");
        mockMvc.perform(jsonPost("/api/theses/" + thesisId.longValue() + "/reviews", Map.of("verdict", "STILL_VALID"))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/portfolio").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.holdings[0].thesis.status").value("ACTIVE"))
                .andExpect(jsonPath("$.holdings[0].thesis.id").value(thesisId.longValue()));
    }

    @Test
    void performanceValuesCurrentSharesAtPastCloses() throws Exception {
        Session session = register(uniqueEmail("portfolio-performance"));
        addHolding(session, "AAPL", "10", "150");
        insertHolding(session.email(), "MSFT", "USD");

        mockMvc.perform(get("/api/portfolio/performance").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.points", hasSize(40)))
                .andExpect(jsonPath("$.points[0].date").value("2025-01-02"))
                .andExpect(jsonPath("$.points[0].value").value(closeTo(1804.0, 1e-9)))
                .andExpect(jsonPath("$.points[39].value").value(closeTo(1960.0, 1e-9)))
                .andExpect(jsonPath("$.excludedSymbols[0]").value("MSFT"))
                .andExpect(jsonPath("$.benchmark").value(nullValue()));
    }

    private long addHolding(Session session, String symbol, String shares, String price) throws Exception {
        String body = mockMvc.perform(jsonPost("/api/portfolio/holdings", holding(symbol, shares, price)).with(bearer(session.accessToken())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(body, "$.id");
        return id.longValue();
    }

    private void insertHolding(String email, String symbol, String currency) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        holdingRepository.saveAndFlush(PortfolioHolding.builder()
                .user(user)
                .symbol(symbol)
                .name(symbol)
                .currency(currency)
                .shares(new BigDecimal("2"))
                .averagePrice(new BigDecimal("50"))
                .build());
    }

    private static Map<String, Object> holding(String symbol, String shares, String price) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("symbol", symbol);
        payload.put("shares", shares);
        payload.put("averagePrice", price);
        return payload;
    }

    private static Map<String, Object> thesis(String status) {
        return Map.of(
                "title", "Apple thesis",
                "symbol", "AAPL",
                "thesisBody", "Services keep growing.",
                "status", status
        );
    }
}
