package com.quantora.backend.marketdata.internal;

import com.quantora.backend.conversation.dto.CitationMetadata;
import com.quantora.backend.marketdata.FinancialRead.Metric;
import com.quantora.backend.marketdata.FundamentalDataProvider;
import com.quantora.backend.marketdata.model.*;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider.Listing;
import com.quantora.backend.marketdata.sec.SecFinancialReadAdapter;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SecFinancialReadTest {
    @Test
    void keepsGrantAndListingChecksAndReturnsOnlySupportedObservations() {
        var catalog = mock(CompanyReferenceProvider.class);
        var fundamentals = mock(FundamentalDataProvider.class);
        var now = Instant.now();
        var apple = new Listing("apple", "0000320193", "AAPL", "Apple Inc.", "NASDAQ", false);
        var collision = new Listing("other", "0000123456", "AAPL", "Other issuer", "NYSE", false);
        when(catalog.resolve("AAPL")).thenReturn(new CompanyReferenceProvider.ExactMatches(List.of(apple, collision), now));
        when(catalog.discover("Apple", "NASDAQ", 0, 10))
                .thenReturn(new CompanyReferenceProvider.Page(List.of(apple), 0, 10, 1, List.of("NASDAQ"), now));
        var filing = new FilingEvidence("0000320193-25-000079", "10-K", "2025-10-31",
                "us-gaap:RevenueFromContractWithCustomerExcludingAssessedTax", "USD", "2024-09-29", "2025-09-27",
                "https://www.sec.gov/Archives/edgar/data/320193/000032019325000079/aapl-20250927.htm");
        var line = new StatementLine("2025-09-27", "FY", 2025, "FY 2025", "FY",
                new IncomeStatement(new BigDecimal("416161000000"), null, null, null, null, null, null,
                        null, null, null, null, null, null, null, null, null),
                new BalanceSheet(null, null, null, null, null, null, null, null, null, null, null, null),
                new CashFlowStatement(null, null, null, null, null, null, null, null, null, null),
                null, Map.of("revenue", List.of(filing)));
        when(fundamentals.load(apple.cik()))
                .thenReturn(new FundamentalDataProvider.Fundamentals("USD", null, List.of(), List.of(line), List.of(), now, Map.of()));
        var grants = new FinancialReadGrants(true, "local-test-key-at-least-thirty-two-bytes");
        var controller = new FinancialReadController(new SecFinancialReadAdapter(catalog, fundamentals), grants);
        var request = UUID.randomUUID();
        var grant = grants.issue(request, Duration.ofSeconds(20));
        var search = new FinancialReadController.Read("Apple", null, "nasdaq", null, null, null, null);
        assertThat(controller.read("search", "wrong", grant, request.toString(), 1, search).getStatusCode().value())
                .isEqualTo(403);
        verifyNoInteractions(catalog, fundamentals);
        String key = "local-test-key-at-least-thirty-two-bytes";
        assertThat(controller.read("search", key, grant, request.toString(), 1, search).getBody().toString())
                .contains("SEC_EDGAR", "Apple Inc.");
        var ambiguous = new FinancialReadController.Read(null, "AAPL", null, "annual", Metric.revenue, null, null);
        assertThat(controller.read("statements", key, grant, request.toString(), 2, ambiguous).getStatusCode().value())
                .isEqualTo(409);
        verifyNoInteractions(fundamentals);
        var profile = new FinancialReadController.Read(null, "AAPL", "NASDAQ", null, null, null, null);
        assertThat(controller.read("profile", key, grant, request.toString(), 3, profile).getBody().toString())
                .contains("SEC_EDGAR", "cik=0000320193");
        var exact = new FinancialReadController.Read(null, "AAPL", "NASDAQ", "annual", Metric.revenue, 2025, null);
        assertThat(controller.read("statements", key, grant, request.toString(), 4, exact).getBody().toString())
                .contains("416161000000", filing.accession(), filing.url(), "cik=0000320193");
        var missing = new FinancialReadController.Read(null, "AAPL", "NASDAQ", "annual", Metric.capital_expenditure, 2025, null);
        assertThat(controller.read("statements", key, grant, request.toString(), 5, missing).getBody().toString())
                .contains("missing_metric", "value=null");
        assertThat(controller.read("profile", key, grant, request.toString(), 9, profile).getStatusCode().value())
                .isEqualTo(403);
        verify(fundamentals, times(2)).load(apple.cik());
    }

    @Test
    void validatesSecFilingIdentityAndHistoricalFmpMetadata() {
        var json = new ObjectMapper();
        String citation = """
            [{"number":1,"type":"financial_data","provider":"SEC_EDGAR","sourceId":"sec-edgar","sourceName":"SEC EDGAR",
              "title":"Apple filing","url":"https://www.sec.gov/Archives/edgar/data/320193/000032019325000079/aapl.htm",
              "publicationDate":"2025-10-31","documentIdentifier":"0000320193-25-000079",
              "observations":[{"currency":"USD","filings":[{"cik":"0000320193","accession":"0000320193-25-000079",
                "form":"10-K","filingDate":"2025-10-31","taxonomy":"us-gaap","concept":"Revenues","unit":"USD",
                "url":"https://www.sec.gov/Archives/edgar/data/320193/000032019325000079/aapl.htm","periodEnd":"2025-09-27"}]}]}]
            """;
        assertThat(CitationMetadata.valid(json.readTree(citation))).isTrue();
        assertThat(CitationMetadata.valid(json.readTree(citation.replace("320193/000032019325000079", "12345/000032019325000079")))).isFalse();
        assertThat(CitationMetadata.valid(json.readTree("""
                [{"number":1,"type":"financial_data","provider":"FMP","sourceId":"fmp","sourceName":"FMP",
                  "title":"Historical observation","observations":[{"symbol":"AAPL","metric":"revenue"}]}]
                """))).isTrue();
    }

    @Test
    void returnsOperatingIncomeWhenTheFilingSupportsIt() {
        var catalog = mock(CompanyReferenceProvider.class);
        var fundamentals = mock(FundamentalDataProvider.class);
        var now = Instant.now();
        var apple = new Listing("apple", "0000320193", "AAPL", "Apple Inc.", "NASDAQ", false);
        when(catalog.resolve("AAPL")).thenReturn(new CompanyReferenceProvider.ExactMatches(List.of(apple), now));
        var filing = new FilingEvidence("0000320193-25-000079", "10-K", "2025-10-31",
                "us-gaap:OperatingIncomeLoss", "USD", "2024-09-29", "2025-09-27",
                "https://www.sec.gov/Archives/edgar/data/320193/000032019325000079/aapl-20250927.htm");
        var line = new StatementLine("2025-09-27", "FY", 2025, "FY 2025", "FY",
                new IncomeStatement(null, null, null, null, null, null, new BigDecimal("133050000000"),
                        null, null, null, null, null, null, null, null, null),
                new BalanceSheet(null, null, null, null, null, null, null, null, null, null, null, null),
                new CashFlowStatement(null, null, null, null, null, null, null, null, null, null),
                null, Map.of("operatingIncome", List.of(filing)));
        when(fundamentals.load(apple.cik()))
                .thenReturn(new FundamentalDataProvider.Fundamentals("USD", null, List.of(), List.of(line), List.of(), now, Map.of()));
        var grants = new FinancialReadGrants(true, "local-test-key-at-least-thirty-two-bytes");
        var controller = new FinancialReadController(new SecFinancialReadAdapter(catalog, fundamentals), grants);
        var request = UUID.randomUUID();
        var grant = grants.issue(request, Duration.ofSeconds(20));
        String key = "local-test-key-at-least-thirty-two-bytes";
        var exact = new FinancialReadController.Read(null, "AAPL", "NASDAQ", "annual", Metric.operating_income, 2025, null);
        assertThat(controller.read("statements", key, grant, request.toString(), 1, exact).getBody().toString())
                .contains("133050000000", "operating_income", filing.accession(), filing.url());
    }
}
