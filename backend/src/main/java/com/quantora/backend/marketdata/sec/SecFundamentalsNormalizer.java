package com.quantora.backend.marketdata.sec;

import com.quantora.backend.marketdata.FundamentalDataProvider.Fundamentals;
import com.quantora.backend.marketdata.model.*;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

final class SecFundamentalsNormalizer {
    private static final MathContext PRECISION = MathContext.DECIMAL64;
    private static final int MAX_LINES = 10;

    private enum Metric {
        REVENUE("RevenueFromContractWithCustomerExcludingAssessedTax", "Revenues", "SalesRevenueNet"),
        COST("CostOfRevenue", "CostOfGoodsAndServicesSold", "CostOfGoodsSold"),
        GROSS("GrossProfit"),
        OPERATING("OperatingIncomeLoss"),
        NET("NetIncomeLoss", "ProfitLoss"),
        EPS("EarningsPerShareBasic"),
        DILUTED_EPS("EarningsPerShareDiluted"),
        ASSETS("Assets"),
        LIABILITIES("Liabilities"),
        EQUITY("StockholdersEquity"),
        CASH("CashAndCashEquivalentsAtCarryingValue"),
        CASH_AND_INVESTMENTS("CashCashEquivalentsAndShortTermInvestments"),
        INVESTMENTS("ShortTermInvestments"),
        CURRENT_ASSETS("AssetsCurrent"),
        CURRENT_LIABILITIES("LiabilitiesCurrent"),
        DEBT_CURRENT("LongTermDebtCurrent"),
        DEBT_NONCURRENT("LongTermDebtNoncurrent"),
        COMMERCIAL_PAPER("CommercialPaper"),
        OCF("NetCashProvidedByUsedInOperatingActivities"),
        CAPEX("PaymentsToAcquirePropertyPlantAndEquipment"),
        DIVIDENDS("PaymentsOfDividendsCommonStock", "PaymentsOfDividends"),
        SHARES("CommonStockSharesOutstanding");

        final List<String> tags;
        Metric(String... tags) { this.tags = List.of(tags); }
    }

    private record Filing(String accession, String form, LocalDate filed, LocalDate report, String url) {}
    private record Fact(Metric metric, int priority, BigDecimal value, LocalDate start, LocalDate end,
                        String unit, String concept, Filing filing, int year, String fiscalPeriod) {
        FilingEvidence evidence() {
            return new FilingEvidence(filing.accession, filing.form, filing.filed.toString(), concept,
                    unit, start == null ? null : start.toString(), end.toString(), filing.url);
        }
    }

    private record Value(BigDecimal amount, List<FilingEvidence> sources) {}
    private record FiscalPeriod(int year, int quarter, LocalDate start, LocalDate end) {
        String code() { return quarter == 0 ? "FY" : "Q" + quarter; }
    }

    private record Row(FiscalPeriod period, Map<String, Value> values, StatementLine statement) {}

    private final Map<Metric, List<Fact>> facts;
    private final String currency;

    static Fundamentals normalize(String cik, JsonNode submissions, JsonNode companyFacts, Instant retrievedAt) {
        if (submissions.path("cik").asLong() != Long.parseLong(cik)
                || companyFacts.path("cik").asLong() != Long.parseLong(cik)) {
            throw new IllegalArgumentException("SEC issuer identity mismatch");
        }
        var normalizer = new SecFundamentalsNormalizer(cik, submissions, companyFacts);
        return normalizer.build(retrievedAt);
    }

    private SecFundamentalsNormalizer(String cik, JsonNode submissions, JsonNode companyFacts) {
        var filings = filings(cik, submissions.path("filings").path("recent"));
        facts = new EnumMap<>(Metric.class);
        var taxonomy = companyFacts.path("facts").path("us-gaap");
        for (var metric : Metric.values()) {
            var observations = new ArrayList<Fact>();
            for (int priority = 0; priority < metric.tags.size(); priority++) {
                String concept = metric.tags.get(priority);
                var units = taxonomy.path(concept).path("units");
                for (String unit : units.propertyNames()) {
                    for (var item : units.path(unit)) {
                        var filing = filings.get(item.path("accn").asString(""));
                        var end = date(item, "end");
                        var value = item.path("val");
                        if (filing == null || end == null || end.isAfter(filing.report) || !value.isNumber()) continue;
                        observations.add(new Fact(metric, priority, value.decimalValue(), date(item, "start"), end,
                                unit, "us-gaap:" + concept, filing, item.path("fy").asInt(), item.path("fp").asString("")));
                    }
                }
            }
            facts.put(metric, List.copyOf(observations));
        }
        // Infer the reporting currency from issuer-level, current-period annual revenue.
        var candidates = revenueAnchors("FY");
        var newest = candidates.stream().map(Fact::end).max(Comparator.naturalOrder()).orElse(null);
        var currencies = candidates.stream().filter(fact -> fact.end.equals(newest))
                .map(Fact::unit).distinct().toList();
        currency = currencies.size() == 1 ? currencies.getFirst() : null;
    }

    private static Map<String, Filing> filings(String cik, JsonNode recent) {
        var result = new HashMap<String, Filing>();
        var accessions = recent.path("accessionNumber");
        for (int i = 0; i < accessions.size(); i++) {
            String accession = accessions.path(i).asString("");
            String form = recent.path("form").path(i).asString("");
            if (!accession.matches("[0-9]{10}-[0-9]{2}-[0-9]{6}") || !form.matches("10-[KQ](/A)?")) continue;
            var filed = parseDate(recent.path("filingDate").path(i).asString(""));
            var report = parseDate(recent.path("reportDate").path(i).asString(""));
            if (filed == null || report == null || filed.isBefore(report)) continue;
            String document = recent.path("primaryDocument").path(i).asString("");
            String url = document.matches("[A-Za-z0-9._-]+\\.htm[l]?")
                    ? "https://www.sec.gov/Archives/edgar/data/" + Long.parseLong(cik) + "/"
                      + accession.replace("-", "") + "/" + document : null;
            result.put(accession, new Filing(accession, form, filed, report, url));
        }
        return result;
    }

    private static LocalDate date(JsonNode node, String field) {
        return parseDate(node.path(field).asString(""));
    }

    private static LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text);
        } catch (java.time.format.DateTimeParseException ex) {
            return null;
        }
    }

    private static long days(LocalDate start, LocalDate end) {
        return ChronoUnit.DAYS.between(start, end) + 1;
    }

    private List<Fact> revenueAnchors(String code) {
        boolean annual = code.equals("FY");
        return facts.get(Metric.REVENUE).stream()
                .filter(fact -> fact.start != null && fact.end.equals(fact.filing.report)
                        && fact.filing.form.startsWith(annual ? "10-K" : "10-Q")
                        && fact.fiscalPeriod.equals(code) && fact.year > 1900
                        && fact.unit.matches("[A-Z]{3}"))
                .filter(fact -> {
                    long duration = days(fact.start, fact.end);
                    return annual ? duration >= 350 && duration <= 380 : duration >= 75 && duration <= 106;
                })
                .toList();
    }

    private List<FiscalPeriod> periods(int quarter) {
        String code = quarter == 0 ? "FY" : "Q" + quarter;
        var periods = new HashMap<LocalDate, Fact>();
        revenueAnchors(code).stream().filter(fact -> fact.unit.equals(currency)).forEach(fact ->
                periods.merge(fact.end, fact, (a, b) -> {
                    int comparison = b.filing.filed.compareTo(a.filing.filed);
                    if (comparison == 0) comparison = Integer.compare(a.priority, b.priority);
                    return comparison > 0 ? b : a;
                }));
        return periods.values().stream().map(fact -> new FiscalPeriod(fact.year, quarter, fact.start, fact.end))
                .sorted(Comparator.comparing(FiscalPeriod::end)).toList();
    }

    private Fundamentals build(Instant retrievedAt) {
        if (currency == null) return new Fundamentals(null, null, List.of(), List.of(), List.of(), retrievedAt, Map.of());
        var annualPeriods = periods(0);
        var quarterlyPeriods = new ArrayList<FiscalPeriod>();
        for (int quarter = 1; quarter <= 3; quarter++) quarterlyPeriods.addAll(periods(quarter));
        for (var year : annualPeriods) {
            quarterlyPeriods.stream().filter(q -> q.year == year.year && q.quarter == 3 && q.end.isBefore(year.end))
                    .max(Comparator.comparing(FiscalPeriod::end))
                    .filter(q -> days(q.end.plusDays(1), year.end) >= 75 && days(q.end.plusDays(1), year.end) <= 106)
                    .ifPresent(q -> quarterlyPeriods.add(new FiscalPeriod(year.year, 4, q.end.plusDays(1), year.end)));
        }
        quarterlyPeriods.sort(Comparator.comparing(FiscalPeriod::end));
        var annual = annualPeriods.stream().map(p -> row(p, null)).toList();
        var quarterly = quarterlyPeriods.stream().map(p -> row(p, fiscalStart(p, annualPeriods, quarterlyPeriods))).toList();
        return summarize(annual, quarterly, retrievedAt);
    }

    private static LocalDate fiscalStart(FiscalPeriod period, List<FiscalPeriod> annual, List<FiscalPeriod> quarters) {
        return annual.stream().filter(y -> y.year == period.year && !y.start.isAfter(period.start)
                        && !y.end.isBefore(period.end)).map(FiscalPeriod::start).findFirst()
                .orElseGet(() -> quarters.stream().filter(q -> q.quarter == 1 && q.year == period.year
                        && !q.end.isAfter(period.end)).map(FiscalPeriod::start).findFirst().orElse(null));
    }

    private Fact choose(Metric metric, String unit, LocalDate start, LocalDate end) {
        var matches = facts.get(metric).stream()
                .filter(fact -> fact.unit.equals(unit) && Objects.equals(fact.start, start) && fact.end.equals(end))
                .sorted(Comparator.comparing((Fact f) -> f.filing.filed).reversed()
                        .thenComparingInt(Fact::priority).thenComparing(f -> f.filing.accession, Comparator.reverseOrder()))
                .toList();
        if (matches.isEmpty()) return null;
        var best = matches.getFirst();
        boolean conflict = matches.stream().anyMatch(other -> other.filing.filed.equals(best.filing.filed)
                && other.priority == best.priority && other.value.compareTo(best.value) != 0);
        return conflict ? null : best;
    }

    private Value duration(Metric metric, FiscalPeriod period, LocalDate fiscalStart, boolean canSubtract) {
        String unit = (metric == Metric.EPS || metric == Metric.DILUTED_EPS) ? currency + "/shares" : currency;
        var direct = choose(metric, unit, period.start, period.end);
        if (direct != null) return observed(direct);
        boolean hasDirect = facts.get(metric).stream().anyMatch(f -> f.unit.equals(unit)
                && Objects.equals(f.start, period.start) && f.end.equals(period.end));
        if (hasDirect || !canSubtract || fiscalStart == null || !fiscalStart.isBefore(period.start)) return null;
        var cumulative = choose(metric, unit, fiscalStart, period.end);
        var prior = choose(metric, unit, fiscalStart, period.start.minusDays(1));
        if (cumulative == null || prior == null || !cumulative.concept.equals(prior.concept)) return null;
        return combined(cumulative.value.subtract(prior.value), observed(cumulative), observed(prior));
    }

    private Value instant(Metric metric, FiscalPeriod period) {
        return observed(choose(metric, metric == Metric.SHARES ? "shares" : currency, null, period.end));
    }

    private Row row(FiscalPeriod p, LocalDate fiscalStart) {
        var values = new LinkedHashMap<String, Value>();
        put(values, "revenue", duration(Metric.REVENUE, p, fiscalStart, true));
        put(values, "costOfRevenue", duration(Metric.COST, p, fiscalStart, true));
        put(values, "grossProfit", duration(Metric.GROSS, p, fiscalStart, true));
        if (!values.containsKey("grossProfit")) {
            put(values, "grossProfit", subtract(values.get("revenue"), values.get("costOfRevenue")));
        }
        put(values, "operatingIncome", duration(Metric.OPERATING, p, fiscalStart, true));
        put(values, "netIncome", duration(Metric.NET, p, fiscalStart, true));
        put(values, "eps", duration(Metric.EPS, p, fiscalStart, false));
        put(values, "epsDiluted", duration(Metric.DILUTED_EPS, p, fiscalStart, false));
        put(values, "totalAssets", instant(Metric.ASSETS, p));
        put(values, "totalLiabilities", instant(Metric.LIABILITIES, p));
        put(values, "equity", instant(Metric.EQUITY, p));
        put(values, "cash", instant(Metric.CASH, p));
        put(values, "shortTermInvestments", instant(Metric.INVESTMENTS, p));
        put(values, "cashAndInvestments", instant(Metric.CASH_AND_INVESTMENTS, p));
        if (!values.containsKey("cashAndInvestments")) {
            put(values, "cashAndInvestments", add(values.get("cash"), values.get("shortTermInvestments")));
        }
        put(values, "totalCurrentAssets", instant(Metric.CURRENT_ASSETS, p));
        put(values, "totalCurrentLiabilities", instant(Metric.CURRENT_LIABILITIES, p));
        put(values, "shortTermDebt", instant(Metric.DEBT_CURRENT, p));
        put(values, "longTermDebt", instant(Metric.DEBT_NONCURRENT, p));
        // Commercial paper may be separately reported. Without a verified total, the two
        // long-term debt components are not enough to assert total debt.
        put(values, "totalDebt", add(add(values.get("shortTermDebt"), values.get("longTermDebt")), instant(Metric.COMMERCIAL_PAPER, p)));
        put(values, "operatingCashFlow", duration(Metric.OCF, p, fiscalStart, true));
        put(values, "capex", duration(Metric.CAPEX, p, fiscalStart, true));
        put(values, "freeCashFlow", subtract(values.get("operatingCashFlow"), values.get("capex")));
        put(values, "dividendsPaid", duration(Metric.DIVIDENDS, p, fiscalStart, true));
        put(values, "sharesOutstanding", instant(Metric.SHARES, p));

        String label = p.code() + (p.quarter == 0 ? " " : " FY") + p.year;
        var income = new IncomeStatement(number(values, "revenue"), number(values, "costOfRevenue"),
                number(values, "grossProfit"), null, null, null, number(values, "operatingIncome"), null,
                null, null, number(values, "netIncome"), number(values, "eps"), number(values, "epsDiluted"),
                null, null, null);
        var balance = new BalanceSheet(number(values, "cash"), number(values, "shortTermInvestments"),
                number(values, "cashAndInvestments"), number(values, "totalCurrentAssets"), null,
                number(values, "totalAssets"), number(values, "shortTermDebt"), number(values, "longTermDebt"),
                number(values, "totalDebt"), number(values, "totalCurrentLiabilities"),
                number(values, "totalLiabilities"), number(values, "equity"));
        var cash = new CashFlowStatement(number(values, "operatingCashFlow"), null, null, number(values, "capex"),
                number(values, "freeCashFlow"), number(values, "dividendsPaid"), null, null, null, null);
        var line = new StatementLine(p.end.toString(), p.code(), p.year, label, p.code(),
                income, balance, cash, number(values, "sharesOutstanding"), evidence(values));
        return new Row(p, Map.copyOf(values), line);
    }

    private Fundamentals summarize(List<Row> annual, List<Row> quarterly, Instant retrievedAt) {
        var year = annual.getLast();
        var balance = quarterly.isEmpty() || year.period.end.isAfter(quarterly.getLast().period.end)
                ? year : quarterly.getLast();
        var recent = quarterly.subList(Math.max(0, quarterly.size() - 4), quarterly.size());
        boolean trailing = balance.period.end.isAfter(year.period.end) && contiguousYear(recent) && recent.getLast().period.end.equals(balance.period.end)
                && sum(recent, "revenue") != null;
        var summary = new LinkedHashMap<String, Value>();
        for (String metric : List.of("revenue", "netIncome", "grossProfit", "operatingIncome", "freeCashFlow")) {
            put(summary, metric, trailing ? sum(recent, metric) : year.values.get(metric));
        }
        put(summary, "eps", trailing && !year.period.end.equals(balance.period.end) ? null
                : year.values.getOrDefault("epsDiluted", year.values.get("eps")));
        for (String metric : List.of("cashAndInvestments", "totalDebt")) put(summary, metric, balance.values.get(metric));
        // Overview's growth fields are fiscal-year comparisons and have their own filing provenance.
        if (annual.size() > 1) {
            var prior = annual.get(annual.size() - 2);
            if (prior.period.year + 1 == year.period.year) {
                put(summary, "revenueGrowth", growth(year.values.get("revenue"), prior.values.get("revenue")));
                put(summary, "epsGrowth", growth(year.values.get("epsDiluted"), prior.values.get("epsDiluted")));
                if (!trailing || year.period.end.equals(balance.period.end)) {
                    var avg = add(year.values.get("equity"), prior.values.get("equity"));
                    if (avg != null) put(summary, "roe", ratio(year.values.get("netIncome"), new Value(avg.amount.divide(BigDecimal.TWO), avg.sources)));
                }
            }
        }
        put(summary, "profitMargin", ratio(summary.get("netIncome"), summary.get("revenue")));
        put(summary, "grossMargin", ratio(summary.get("grossProfit"), summary.get("revenue")));
        put(summary, "operatingMargin", ratio(summary.get("operatingIncome"), summary.get("revenue")));
        put(summary, "debtToEquity", ratio(summary.get("totalDebt"), balance.values.get("equity")));
        put(summary, "currentRatio", ratio(balance.values.get("totalCurrentAssets"), balance.values.get("totalCurrentLiabilities")));
        var financials = new CompanyFinancials(trailing ? "TTM" : "FY", (trailing ? balance : year).period.end.toString(),
                number(summary, "revenue"), number(summary, "netIncome"), number(summary, "eps"), null, null,
                number(summary, "profitMargin"), number(summary, "grossMargin"), number(summary, "operatingMargin"),
                number(summary, "roe"), number(summary, "debtToEquity"), null, number(summary, "freeCashFlow"),
                number(summary, "revenueGrowth"), number(summary, "epsGrowth"), number(summary, "cashAndInvestments"),
                number(summary, "totalDebt"), number(summary, "currentRatio"), trailing ? "TTM" : "FY");
        var figures = annual.stream().skip(Math.max(0, annual.size() - 5)).map(row -> new AnnualFigure(row.period.year,
                row.statement.income().revenue(), row.statement.income().netIncome(),
                row.statement.cashFlow().freeCashFlow())).toList();
        return new Fundamentals(currency, financials, figures, lines(annual), lines(quarterly), retrievedAt, evidence(summary));
    }

    private static List<StatementLine> lines(List<Row> rows) {
        return rows.stream().skip(Math.max(0, rows.size() - MAX_LINES)).map(Row::statement).toList();
    }

    private static boolean contiguousYear(List<Row> rows) {
        if (rows.size() != 4) return false;
        for (int i = 1; i < rows.size(); i++) {
            if (!rows.get(i - 1).period.end.plusDays(1).equals(rows.get(i).period.start)) return false;
        }
        long days = days(rows.getFirst().period.start, rows.getLast().period.end);
        return days >= 350 && days <= 380;
    }

    private static Value sum(List<Row> rows, String metric) {
        Value sum = null;
        for (var row : rows) {
            var value = row.values.get(metric);
            if (value == null) return null;
            sum = sum == null ? value : add(sum, value);
        }
        return sum;
    }

    private static Value observed(Fact fact) {
        return fact == null ? null : new Value(fact.value, List.of(fact.evidence()));
    }

    private static Value combined(BigDecimal number, Value... inputs) {
        return new Value(number, Arrays.stream(inputs).flatMap(input -> input.sources.stream()).distinct().toList());
    }

    private static Value add(Value a, Value b) {
        return a == null || b == null ? null : combined(a.amount.add(b.amount), a, b);
    }

    private static Value subtract(Value a, Value b) {
        return a == null || b == null ? null : combined(a.amount.subtract(b.amount), a, b);
    }

    private static Value ratio(Value a, Value b) {
        return a == null || b == null || b.amount.signum() <= 0 ? null
                : combined(a.amount.divide(b.amount, PRECISION), a, b);
    }

    private static Value growth(Value current, Value previous) {
        return ratio(subtract(current, previous), previous);
    }

    private static void put(Map<String, Value> map, String field, Value value) {
        if (value != null) map.put(field, value);
    }

    private static BigDecimal number(Map<String, Value> map, String field) {
        var value = map.get(field);
        return value == null ? null : value.amount;
    }

    private static Map<String, List<FilingEvidence>> evidence(Map<String, Value> map) {
        var result = new LinkedHashMap<String, List<FilingEvidence>>();
        map.forEach((key, value) -> result.put(key, value.sources));
        return Collections.unmodifiableMap(result);
    }
}
