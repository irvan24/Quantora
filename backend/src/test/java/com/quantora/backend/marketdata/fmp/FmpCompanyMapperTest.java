package com.quantora.backend.marketdata.fmp;

import com.quantora.backend.marketdata.model.AssetType;
import com.quantora.backend.marketdata.model.InstrumentMatch;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FmpCompanyMapperTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void mapsProfileIncomeAndRatiosIntoQuantoraModel() {
        var profile = mapper.readTree("""
                {
                  "symbol": "AAPL",
                  "companyName": "Apple Inc.",
                  "exchangeShortName": "NASDAQ",
                  "currency": "USD",
                  "country": "US",
                  "sector": "Technology",
                  "industry": "Consumer Electronics",
                  "website": "https://www.apple.com",
                  "description": "Apple designs consumer electronics.",
                  "fullTimeEmployees": "164000",
                  "ceo": "Tim Cook",
                  "ipoDate": "1980-12-12",
                  "price": 189.5,
                  "changes": 3.24,
                  "changePercentage": 1.74,
                  "range": "164.08-260.10",
                  "mktCap": 2900000000000,
                  "isEtf": false,
                  "isFund": false
                }
                """);
        var income = mapper.readTree("""
                {
                  "date": "2024-09-28",
                  "period": "FY",
                  "revenue": 391035000000,
                  "netIncome": 93736000000,
                  "eps": 6.11
                }
                """);
        var ratios = mapper.readTree("""
                {
                  "peRatioTTM": 31.2,
                  "netProfitMarginTTM": 0.2397,
                  "returnOnEquityTTM": 1.365,
                  "debtToEquityRatioTTM": 1.87,
                  "dividendYielPercentageTTM": 0.44
                }
                """);

        var company = FmpCompanyMapper.map(profile, income, ratios, Instant.parse("2026-10-19T12:00:00Z"));

        assertThat(company.symbol()).isEqualTo("AAPL");
        assertThat(company.logoUrl()).isNull();
        assertThat(company.name()).isEqualTo("Apple Inc.");
        assertThat(company.assetType()).isEqualTo(AssetType.STOCK);
        assertThat(company.employees()).isEqualTo(164000);
        assertThat(company.quote().price()).isEqualByComparingTo("189.5");
        assertThat(company.quote().changePercent()).isEqualByComparingTo("1.74");
        assertThat(company.quote().week52Low()).isEqualByComparingTo("164.08");
        assertThat(company.quote().week52High()).isEqualByComparingTo("260.10");
        assertThat(company.financials().revenue()).isEqualByComparingTo("391035000000");
        assertThat(company.financials().peRatio()).isEqualByComparingTo("31.2");
        assertThat(company.financials().dividendYieldPercent()).isEqualByComparingTo("0.44");
        assertThat(company.financials().period()).isEqualTo("FY");
        assertThat(company.financials().ratioPeriod()).isEqualTo("TTM");
    }

    @Test
    void convertsADividendYieldRatioAndIgnoresACashDividendAmount() {
        var profile = mapper.readTree("""
                { "symbol": "X", "companyName": "X", "lastDiv": 0.96, "dividendYield": 0.0044 }
                """);
        var ratios = mapper.readTree("""
                { "dividendYieldTTM": 0.0044 }
                """);

        var company = FmpCompanyMapper.map(profile, null, ratios, Instant.parse("2026-10-19T12:00:00Z"));

        assertThat(company.financials().dividendYieldPercent()).isEqualByComparingTo("0.44");
        assertThat(company.financials().peRatio()).isNull();
    }

    @Test
    void doesNotUseNetDebtAsTotalDebtOrCashAloneAsCashAndInvestments() {
        var profile = mapper.readTree("""
                { "symbol": "X", "companyName": "X", "price": 10 }
                """);
        var balance = mapper.readTree("""
                { "symbol": "X", "cashAndCashEquivalents": 30, "netDebt": 12, "shortTermDebt": 4 }
                """);

        var company = FmpCompanyMapper.map(
                profile, List.of(), List.of(), balance, null, null, Instant.parse("2026-10-19T12:00:00Z"));

        assertThat(company.financials().totalDebt()).isNull();
        assertThat(company.financials().cashAndInvestments()).isNull();
    }

    @Test
    void dailyChangePercentUsesThePreviousCloseWhenTheProviderOmitsIt() {
        var profile = mapper.readTree("""
                { "symbol": "X", "companyName": "X", "price": 110, "change": 10 }
                """);

        var company = FmpCompanyMapper.map(profile, null, null, Instant.parse("2026-10-19T12:00:00Z"));

        assertThat(company.quote().changePercent()).isEqualByComparingTo("10.0000");
    }

    @Test
    void keepsOnlyTheRequestedProfileSymbol() {
        var profiles = mapper.readTree("""
                [
                  {"symbol": "OTHER", "companyName": "Other Inc."},
                  {"symbol": "AAPL", "companyName": "Apple Inc."}
                ]
                """);

        assertThat(FmpCompanyMapper.exactProfile(FmpCompanyMapper.asList(profiles), "AAPL").path("companyName").asString())
                .isEqualTo("Apple Inc.");
        assertThat(FmpCompanyMapper.exactProfile(FmpCompanyMapper.asList(profiles), "MSFT")).isNull();
    }

    @Test
    void rejectsAmbiguousProfilesThatShareATickerButNotAnIssuer() {
        var profiles = mapper.readTree("""
                [
                  {"symbol": "ABC", "companyName": "Alpha", "exchangeShortName": "NASDAQ", "cik": "1"},
                  {"symbol": "ABC", "companyName": "Beta", "exchangeShortName": "NYSE", "cik": "2"}
                ]
                """);

        assertThat(FmpCompanyMapper.exactProfile(FmpCompanyMapper.asList(profiles), "ABC")).isNull();
    }

    @Test
    void dropsUnlabeledStatementRowsWhenAnyRowNamesASymbol() {
        var income = mapper.readTree("""
                [
                  {"symbol":"MSFT","date":"2024-09-28","period":"FY","reportedCurrency":"USD","revenue":1},
                  {"date":"2024-09-28","period":"FY","reportedCurrency":"USD","revenue":9}
                ]
                """);

        var statements = FmpCompanyMapper.statements(
                "AAPL", com.quantora.backend.marketdata.model.StatementPeriod.ANNUAL, income, null, null);

        assertThat(statements.lines()).isEmpty();
    }

    @Test
    void keepsLogoOnlyFromTheProviderHost() {
        var allowed = mapper.readTree("""
                {"symbol":"AAPL","companyName":"Apple","image":"https://financialmodelingprep.com/image-stock/AAPL.png"}
                """);
        var rejected = mapper.readTree("""
                {"symbol":"AAPL","companyName":"Apple","image":"https://evil.example/a.png"}
                """);

        assertThat(FmpCompanyMapper.map(allowed, null, null, Instant.parse("2026-10-19T12:00:00Z")).logoUrl())
                .isEqualTo("https://financialmodelingprep.com/image-stock/AAPL.png");
        assertThat(FmpCompanyMapper.map(rejected, null, null, Instant.parse("2026-10-19T12:00:00Z")).logoUrl())
                .isNull();
    }

    @Test
    void mapsEtfFlag() {
        var profile = mapper.readTree("""
                { "symbol": "VWCE", "companyName": "Vanguard FTSE All-World", "isEtf": true, "price": 120 }
                """);

        var company = FmpCompanyMapper.map(profile, null, null, Instant.parse("2026-10-19T12:00:00Z"));

        assertThat(company.assetType()).isEqualTo(AssetType.ETF);
        assertThat(company.financials().revenue()).isNull();
    }

    @Test
    void ignoresUnknownNumericNoise() {
        var profile = mapper.readTree("""
                { "symbol": "X", "companyName": "X", "price": "not-a-number" }
                """);

        var company = FmpCompanyMapper.map(profile, null, null, Instant.parse("2026-10-19T12:00:00Z"));

        assertThat(company.quote().price()).isNull();
        assertThat(company.name()).isEqualTo("X");
    }

    @Test
    void ranksNameSearchAheadOfWeakerTickerHitsAndDropsCrypto() {
        var names = mapper.readTree("""
                [
                  {"symbol": "APLE", "name": "Apple Hospitality REIT", "exchange": "NYSE", "currency": "USD"},
                  {"symbol": "AAPL", "name": "Apple Inc.", "exchange": "NASDAQ", "currency": "USD"},
                  {"symbol": "AAPLUSD", "name": "Apple USD", "exchange": "CRYPTO", "currency": "USD"}
                ]
                """);
        var symbols = mapper.readTree("""
                [
                  {"symbol": "AAPB", "name": "GraniteShares 2x Long AAPL", "exchange": "NASDAQ", "currency": "USD"}
                ]
                """);

        var matches = FmpCompanyMapper.matches(names, symbols, "Apple", 8);

        assertThat(matches).extracting(InstrumentMatch::symbol).containsExactly("AAPL", "APLE", "AAPB");
        assertThat(matches.getFirst().name()).isEqualTo("Apple Inc.");
        assertThat(matches.getFirst().exchange()).isEqualTo("NASDAQ");
    }

    @Test
    void exactTickerOutranksNameContains() {
        var names = mapper.readTree("""
                [
                  {"symbol": "MSFT", "name": "Microsoft Corporation", "exchange": "NASDAQ", "currency": "USD"},
                  {"symbol": "AAPL", "name": "Apple Inc.", "exchange": "NASDAQ", "currency": "USD"}
                ]
                """);

        var matches = FmpCompanyMapper.matches(names, null, "AAPL", 8);

        assertThat(matches.getFirst().symbol()).isEqualTo("AAPL");
    }

    @Test
    void keepsPrimaryListingWhenTheSameCompanyTradesOnSeveralExchanges() {
        var names = mapper.readTree("""
                [
                  {"symbol": "AAPL.NE", "name": "Apple Inc.", "exchange": "NEO", "currency": "CAD"},
                  {"symbol": "AAPL.TO", "name": "Apple Inc.", "exchange": "TSX", "currency": "CAD"},
                  {"symbol": "AAPL", "name": "Apple Inc.", "exchange": "NASDAQ", "currency": "USD"},
                  {"symbol": "APLE", "name": "Apple Hospitality REIT", "exchange": "NYSE", "currency": "USD"}
                ]
                """);

        var matches = FmpCompanyMapper.matches(names, null, "Apple", 8);

        assertThat(matches).extracting(InstrumentMatch::symbol).containsExactly("AAPL", "APLE");
    }

    @Test
    void alignsFilingsByDateAndDerivesMissingTotals() {
        var income = mapper.readTree("""
                [
                  {"date":"2024-09-28","period":"FY","reportedCurrency":"USD","revenue":391,"costOfRevenue":210,"researchAndDevelopmentExpenses":31,"sellingGeneralAndAdministrativeExpenses":26,"operatingIncome":123,"incomeBeforeTax":123,"incomeTaxExpense":30,"netIncome":93,"eps":6.11,"epsdiluted":6.08,"weightedAverageShsOutDil":15.3},
                  {"date":"2023-09-30","period":"FY","reportedCurrency":"USD","revenue":383,"costOfRevenue":214,"netIncome":97}
                ]
                """);
        var balance = mapper.readTree("""
                [{"date":"2024-09-28","cashAndCashEquivalents":30,"shortTermInvestments":35,"longTermInvestments":91,"totalCurrentAssets":153,"totalAssets":365,"shortTermDebt":21,"longTermDebt":86,"totalCurrentLiabilities":176,"totalLiabilities":308,"totalStockholdersEquity":57}]
                """);
        var cash = mapper.readTree("""
                [{"date":"2024-09-28","operatingCashFlow":118,"capitalExpenditure":-9.4,"dividendsPaid":-15}]
                """);

        var statements = FmpCompanyMapper.statements("AAPL", com.quantora.backend.marketdata.model.StatementPeriod.ANNUAL, income, balance, cash);

        assertThat(statements.currency()).isEqualTo("USD");
        assertThat(statements.lines()).hasSize(2);
        var latest = statements.lines().get(1);
        assertThat(latest.label()).isEqualTo("2024");
        assertThat(latest.income().grossProfit()).isEqualByComparingTo("181");
        assertThat(latest.income().operatingExpenses()).isEqualByComparingTo("57");
        assertThat(latest.income().dilutedShares()).isEqualByComparingTo("15.3");
        assertThat(latest.balance().totalDebt()).isEqualByComparingTo("107");
        assertThat(latest.balance().cashAndInvestments()).isEqualByComparingTo("65");
        assertThat(latest.cashFlow().freeCashFlow()).isEqualByComparingTo("108.6");
    }

    @Test
    void leavesDerivedTotalsEmptyWhenARequiredComponentIsMissing() {
        var income = mapper.readTree("""
                [{"date":"2024-09-28","period":"FY","reportedCurrency":"USD","researchAndDevelopmentExpenses":31}]
                """);
        var balance = mapper.readTree("""
                [{"date":"2024-09-28","cashAndCashEquivalents":30,"shortTermInvestments":35,"shortTermDebt":21}]
                """);
        var cash = mapper.readTree("""
                [{"date":"2024-09-28","operatingCashFlow":118}]
                """);

        var statements = FmpCompanyMapper.statements("AAPL", com.quantora.backend.marketdata.model.StatementPeriod.ANNUAL, income, balance, cash);
        var latest = statements.lines().getFirst();

        assertThat(latest.income().operatingExpenses()).isNull();
        assertThat(latest.balance().cashAndInvestments()).isEqualByComparingTo("65");
        assertThat(latest.balance().totalDebt()).isNull();
        assertThat(latest.cashFlow().netChangeInCash()).isNull();
        assertThat(latest.cashFlow().freeCashFlow()).isNull();
    }

    @Test
    void keepsOverviewFiguresOnTheSameAnnualPeriod() {
        var profile = mapper.readTree("""
                { "symbol": "AAPL", "companyName": "Apple Inc.", "price": 10 }
                """);
        var income = mapper.readTree("""
                [
                  {"symbol":"AAPL","date":"2024-06-29","period":"Q3","revenue":1,"netIncome":1},
                  {"symbol":"AAPL","date":"2024-09-28","period":"FY","revenue":391,"netIncome":93}
                ]
                """);
        var cash = mapper.readTree("""
                [
                  {"symbol":"AAPL","date":"2024-06-29","period":"Q3","freeCashFlow":1},
                  {"symbol":"AAPL","date":"2023-09-30","period":"FY","freeCashFlow":99}
                ]
                """);
        var ratios = mapper.readTree("""
                { "peRatio": 12.0, "peRatioTTM": 31.2 }
                """);

        var company = FmpCompanyMapper.map(
                profile,
                FmpCompanyMapper.annualRows(FmpCompanyMapper.asList(income)),
                FmpCompanyMapper.annualRows(FmpCompanyMapper.asList(cash)),
                null,
                ratios,
                null,
                Instant.parse("2026-10-19T12:00:00Z"));

        assertThat(company.financials().revenue()).isEqualByComparingTo("391");
        assertThat(company.financials().period()).isEqualTo("FY");
        assertThat(company.financials().freeCashFlow()).isNull();
        assertThat(company.financials().peRatio()).isEqualByComparingTo("31.2");
        assertThat(company.financials().ratioPeriod()).isEqualTo("TTM");
    }

    @Test
    void dropsStatementRowsFromAnotherSymbolOrPeriod() {
        var income = mapper.readTree("""
                [
                  {"symbol":"MSFT","date":"2024-09-28","period":"FY","reportedCurrency":"USD","revenue":1},
                  {"symbol":"AAPL","date":"2024-06-29","period":"Q3","reportedCurrency":"USD","revenue":2},
                  {"symbol":"AAPL","date":"2024-09-28","period":"FY","reportedCurrency":"USD","revenue":3}
                ]
                """);

        var statements = FmpCompanyMapper.statements(
                "AAPL", com.quantora.backend.marketdata.model.StatementPeriod.ANNUAL, income, null, null);

        assertThat(statements.lines()).hasSize(1);
        assertThat(statements.lines().getFirst().income().revenue()).isEqualByComparingTo("3");
    }

    @Test
    void priceSeriesUsesOneFieldAndNeverMixesRawWithAdjustedCloses() {
        var payload = mapper.readTree("""
                [
                  {"date": "2026-01-02", "close": 100.0, "adjClose": 50.0},
                  {"date": "2026-01-05", "adjClose": 51.0},
                  {"date": "2026-01-06", "close": 104.0}
                ]
                """);

        var points = FmpCompanyMapper.prices(payload);

        assertThat(points).extracting(point -> point.date().toString()).containsExactly("2026-01-02", "2026-01-06");
        assertThat(points).extracting(point -> point.close()).containsExactly(new BigDecimal("100.0"), new BigDecimal("104.0"));
    }

    @Test
    void lightEndpointPriceFieldIsUsedWhenThereIsNoClose() {
        var payload = mapper.readTree("""
                [{"date": "2026-01-02", "price": 42.5}, {"date": "2026-01-03", "price": 43.0}]
                """);

        assertThat(FmpCompanyMapper.prices(payload)).extracting(point -> point.close())
                .containsExactly(new BigDecimal("42.5"), new BigDecimal("43.0"));
    }
}
