package com.quantora.backend.marketdata.sec;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class SecFundamentalsNormalizerTest {
    private static final String CIK = "0000000001";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SUBMISSIONS = """
            {"cik":"0000000001","filings":{"recent":{
             "accessionNumber":["0000000001-25-000001","0000000001-25-000002","0000000001-25-000003","0000000001-26-000004","0000000001-26-000005"],
             "form":["10-Q","10-Q","10-Q","10-K","10-K/A"],
             "filingDate":["2025-05-01","2025-08-01","2025-11-01","2026-02-01","2026-03-01"],
             "reportDate":["2025-03-31","2025-06-30","2025-09-30","2025-12-31","2025-12-31"],
             "primaryDocument":["q1.htm","q2.htm","q3.htm","fy.htm","fya.htm"]}}}
            """;
    private static final String REVENUE = """
            "Revenues":{"units":{"USD":[
            {"accn":"0000000001-25-000001","start":"2025-01-01","end":"2025-03-31","val":10,"fy":2025,"fp":"Q1"},
            {"accn":"0000000001-25-000002","start":"2025-04-01","end":"2025-06-30","val":20,"fy":2025,"fp":"Q2"},
            {"accn":"0000000001-25-000003","start":"2025-07-01","end":"2025-09-30","val":30,"fy":2025,"fp":"Q3"},
            {"accn":"0000000001-26-000004","start":"2025-01-01","end":"2025-12-31","val":100,"fy":2025,"fp":"FY"},
            {"accn":"0000000001-26-000005","start":"2025-01-01","end":"2025-12-31","val":105,"fy":2025,"fp":"FY"}]}}
            """;

    @Test
    void selectsAmendedRevenueButDoesNotInventFourthQuarterEps() {
        var result = normalize("""
                "EarningsPerShareDiluted":{"units":{"USD/shares":[
                  {"accn":"0000000001-26-000004","start":"2025-01-01","end":"2025-12-31","val":4,"fy":2025,"fp":"FY"}]}}
                """);
        var annual = result.annual().getLast();
        assertEquals(new BigDecimal("105"), annual.income().revenue());
        assertEquals("0000000001-26-000005", annual.evidence().get("revenue").getFirst().accession());
        assertEquals("FY", result.summary().period());
        assertEquals(new BigDecimal("4"), result.summary().eps());
        assertEquals("Q4", result.quarterly().getLast().fiscalPeriod());
        assertNull(result.quarterly().getLast().income().epsDiluted());
    }

    @Test
    void subtractsCompatibleYtdAndPreservesBothAccessions() {
        var result = normalize("""
                "NetCashProvidedByUsedInOperatingActivities":{"units":{"USD":[
                  {"accn":"0000000001-25-000001","start":"2025-01-01","end":"2025-03-31","val":7},
                  {"accn":"0000000001-25-000002","start":"2025-01-01","end":"2025-06-30","val":19}]}}
                """);
        var q2 = result.quarterly().get(1);
        assertEquals(new BigDecimal("12"), q2.cashFlow().operatingCashFlow());
        assertEquals(2, q2.evidence().get("operatingCashFlow").size());
        assertNull(q2.cashFlow().freeCashFlow());
    }

    @Test
    void rejectsMixedUnitsAndConflictingDuplicatesWhilePreservingReportedZero() {
        var result = normalize("""
                "NetCashProvidedByUsedInOperatingActivities":{"units":{
                  "CAD":[{"accn":"0000000001-25-000001","start":"2025-01-01","end":"2025-03-31","val":7}],
                  "USD":[{"accn":"0000000001-25-000002","start":"2025-01-01","end":"2025-06-30","val":19}]}},
                "OperatingIncomeLoss":{"units":{"USD":[
                  {"accn":"0000000001-26-000004","start":"2025-01-01","end":"2025-12-31","val":30},
                  {"accn":"0000000001-26-000004","start":"2025-01-01","end":"2025-12-31","val":31}]}},
                "PaymentsOfDividends":{"units":{"USD":[
                  {"accn":"0000000001-26-000004","start":"2025-01-01","end":"2025-12-31","val":0}]}}
                """);
        assertNull(result.quarterly().get(1).cashFlow().operatingCashFlow());
        assertNull(result.summary().operatingMargin());
        assertEquals(BigDecimal.ZERO, result.annual().getLast().cashFlow().dividendsPaid());
    }

    @Test
    void calculatesTtmFromFourContiguousQuartersWithoutSummingEps() {
        var submissions = JSON.readTree(SUBMISSIONS);
        var recent = (tools.jackson.databind.node.ObjectNode) submissions.path("filings").path("recent");
        recent.withArray("accessionNumber").add("0000000001-26-000006");
        recent.withArray("form").add("10-Q");
        recent.withArray("filingDate").add("2026-05-01");
        recent.withArray("reportDate").add("2026-03-31");
        recent.withArray("primaryDocument").add("next.htm");
        var facts = (tools.jackson.databind.node.ObjectNode) JSON.readTree("{\"cik\":1,\"facts\":{\"us-gaap\":{" + REVENUE + "}}}");
        var usd = (tools.jackson.databind.node.ArrayNode) facts.path("facts").path("us-gaap").path("Revenues").path("units").path("USD");
        usd.add(JSON.readTree("""
                {"accn":"0000000001-25-000003","start":"2025-01-01","end":"2025-09-30","val":60,"fy":2025,"fp":"Q3"}
                """));
        usd.add(JSON.readTree("""
                {"accn":"0000000001-26-000006","start":"2026-01-01","end":"2026-03-31","val":20,"fy":2026,"fp":"Q1"}
                """));
        var result = SecFundamentalsNormalizer.normalize(CIK, submissions, facts, Instant.EPOCH);
        assertEquals("TTM", result.summary().period());
        assertEquals(new BigDecimal("115"), result.summary().revenue());
        assertNull(result.summary().eps());
        assertEquals("2026-03-31", result.summary().asOf());
        assertEquals(5, result.summaryEvidence().get("revenue").size());
    }

    private static com.quantora.backend.marketdata.FundamentalDataProvider.Fundamentals normalize(String extra) {
        return SecFundamentalsNormalizer.normalize(CIK, JSON.readTree(SUBMISSIONS),
                JSON.readTree("{\"cik\":1,\"facts\":{\"us-gaap\":{" + REVENUE + "," + extra + "}}}"), Instant.EPOCH);
    }
}
