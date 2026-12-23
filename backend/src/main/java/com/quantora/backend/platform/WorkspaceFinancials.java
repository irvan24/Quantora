package com.quantora.backend.platform;

import com.quantora.backend.marketdata.FundamentalDataProvider;
import com.quantora.backend.marketdata.MarketDataClient;
import com.quantora.backend.marketdata.model.CompanyProfile;
import com.quantora.backend.marketdata.model.StatementLine;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider.Listing;
import com.quantora.backend.marketdata.sec.SecBusinessService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/** Only verified, uniquely resolved issuers. All ratios use the same reported fiscal period. */
@Service
public class WorkspaceFinancials {
    private final CompanyReferenceProvider directory;
    private final ObjectProvider<FundamentalDataProvider> fundamentals;
    private final SecBusinessService business;
    private final boolean enabled;
    private final MarketDataClient market;
    private final boolean valuationEnabled;

    WorkspaceFinancials(CompanyReferenceProvider directory, ObjectProvider<FundamentalDataProvider> fundamentals,
                        SecBusinessService business, @Value("${SAPIO_FINANCIAL_TOOLS_ENABLED:false}") boolean enabled,
                        MarketDataClient market, @Value("${SAPIO_LOCAL_VALUATION_ENABLED:false}") boolean valuationEnabled,
                        @Value("${quantora.market-data.provider:fmp}") String marketProvider) {
        this.market = market;
        this.valuationEnabled = valuationEnabled && marketProvider.equalsIgnoreCase("fmp");
        this.directory = directory;
        this.fundamentals = fundamentals;
        this.business = business;
        this.enabled = enabled;
    }

    private static final Pattern NAME = Pattern.compile("(?i)\\b(?:page |fiche |stock |ticker |de |d['’]|sur |pour |of |about |for |compare |et |and |vs\\.? |versus |chez |on |with |avec |between |entre )\\$?([a-z0-9][a-z0-9.-]{1,23})");
    private static final Pattern TICKER = Pattern.compile("(?<![a-zA-Z0-9])\\$?([A-Z][A-Z0-9.-]{0,9})\\b");
    private static final Set<String> STOP = Set.of("la","le","les","des","ma","mon","mes","une","un","the","my","this","that","cette","ce","cinq","five","sapio","learn","ai","ia","etf","sec","pe","per","p","e","an","de","ebitda","eps","roe","fcf","usd","eur","ses","son","sa","ton","vos","nous","ces","tes","ans","years","marges","margins","mesures","review","faire");

    List<Listing> resolve(String text, PlatformRegistry.Page page) {
        text = text.replaceAll("(?i)\\bp\\s*/\\s*e\\b", " ");
        var terms = new LinkedHashSet<String>();
        for (Pattern p : List.of(TICKER, NAME)) {
            var matcher = p.matcher(text);
            while (matcher.find() && terms.size() < 5) {
                String term = matcher.group(1).replaceFirst("[.-]+$", "");
                if (!STOP.contains(term.toLowerCase(Locale.ROOT)) && !term.matches("[0-9]+")) terms.add(term);
            }
        }
        var result = new LinkedHashMap<String, Listing>();
        for (var term : terms) {
            var hits = directory.search(term, 8).stream().filter(Listing::canOpen).toList();
            var exact = hits.stream().filter(x -> term.equalsIgnoreCase(x.symbol())).toList();
            if (exact.isEmpty()) exact = hits.stream().filter(x -> x.name().toLowerCase(Locale.ROOT)
                    .matches(Pattern.quote(term.toLowerCase(Locale.ROOT)) + "(?:[ ,.]+(?:inc|corp|corporation|plc|sa|limited|ltd|company|co|n ?v)\\.?)?[ .]*")).toList();
            if (exact.size() == 1) result.put(exact.getFirst().symbol(), exact.getFirst());
            if (result.size() == 2) break;
        }
        if (result.isEmpty() && page != null && page.symbol() != null && (terms.isEmpty()
                || text.matches("(?i).*(?:cette (?:entreprise|societe|société)|this company|this stock).*"))) {
            var matches = directory.lookup(List.of(page.symbol())).stream().filter(Listing::canOpen)
                    .filter(l -> l.symbol().equals(page.symbol()) && (page.exchange() == null || page.exchange().equalsIgnoreCase(l.exchange()))).toList();
            if (matches.size() == 1) result.put(page.symbol(), matches.getFirst());
        }
        return List.copyOf(result.values());
    }

    // A P/E lookup is a separate, explicitly enabled market read. SEC never supplies a quote.
    String valuation(Listing listing, boolean fr) {
        String unavailable = fr ? "Je n’ai pas de P/E vérifié pour **" + listing.symbol()
                + "**. Les dépôts SEC seuls ne donnent pas le cours de Bourse. Tu peux vérifier les données disponibles dans **Valuation**."
                : "I can’t verify the P/E for **" + listing.symbol() + "**. SEC filings alone have no share price. Check **Valuation**.";
        if (!enabled || !valuationEnabled) return unavailable;
        try {
            var profile = market.fetchCompany(listing.symbol()).orElse(null);
            String value = reportedPe(listing, profile, fr, Instant.now());
            return value == null ? unavailable : value;
        } catch (RuntimeException unavailableQuote) {
            return unavailable;
        }
    }

    static String reportedPe(Listing listing, CompanyProfile profile, boolean fr, Instant now) {
        if (profile == null || !listing.symbol().equals(profile.symbol()) || profile.financials() == null
                || profile.quote() == null || profile.quote().asOf() == null || listing.exchange() == null
                || !listing.exchange().equalsIgnoreCase(profile.exchange())) return null;
        var fetched = profile.quote().asOf();
        if (fetched.isBefore(now.minus(Duration.ofHours(24))) || fetched.isAfter(now.plusSeconds(60))) return null;
        var pe = profile.financials().peRatio();
        String period = profile.financials().ratioPeriod();
        if (pe == null || pe.signum() <= 0 || period == null || period.isBlank()) return null;
        String multiple = pe.setScale(2, RoundingMode.HALF_UP).toPlainString();
        if (fr) multiple = multiple.replace('.', ',');
        String stamp = fetched.truncatedTo(java.time.temporal.ChronoUnit.MINUTES).toString();
        return "**" + listing.symbol() + " · P/E " + multiple + "×**" + (fr
                ? "\n\nLe cours représente environ " + multiple + " fois le bénéfice par action (" + period + "). Source FMP, ratio fourni avec la fiche consultée le "
                : "\n\nThe price represents about " + multiple + " times " + period + " earnings per share. Source FMP, profile retrieved at ") + stamp + ".";
    }

    public record Year(int fiscalYear, String periodEnd, List<String> filings, Map<String, BigDecimal> amounts,
                Map<String, BigDecimal> percentages) {}
    public record Series(String symbol, String name, String exchange, String currency, String source, Instant retrievedAt,
                  List<Year> fiscalYears) {}

    static BigDecimal percent(BigDecimal amount, BigDecimal base) {
        return amount == null || base == null || base.signum() <= 0 ? null
                : amount.movePointRight(2).divide(base, 2, RoundingMode.HALF_UP);
    }

    static Year year(StatementLine row, String currency, boolean marginsOnly) {
        var amounts = new LinkedHashMap<String, BigDecimal>();
        var sources = new TreeSet<String>();
        java.util.function.BiConsumer<String, BigDecimal> add = (name, value) -> {
            var evidence = row.evidence().getOrDefault(name, List.of());
            if (value == null || evidence.isEmpty() || evidence.stream().anyMatch(f -> !currency.equals(f.unit())
                    || f.accession() == null || f.filed() == null || f.url() == null || !f.url().startsWith("https://www.sec.gov/"))) return;
            amounts.put(name, value);
            evidence.forEach(f -> sources.add(f.form() + " " + f.accession() + " " + f.filed()));
        };
        var income = row.income();
        add.accept("revenue", income.revenue());
        add.accept("grossProfit", income.grossProfit());
        add.accept("operatingIncome", income.operatingIncome());
        add.accept("netIncome", income.netIncome());
        if (!marginsOnly) {
            add.accept("totalDebt", row.balance().totalDebt());
            add.accept("totalAssets", row.balance().totalAssets());
            add.accept("totalLiabilities", row.balance().totalLiabilities());
            add.accept("operatingCashFlow", row.cashFlow().operatingCashFlow());
            add.accept("freeCashFlow", row.cashFlow().freeCashFlow());
            add.accept("dividendsPaid", row.cashFlow().dividendsPaid());
        }
        var ratios = new LinkedHashMap<String, BigDecimal>();
        for (var key : List.of("grossProfit", "operatingIncome", "netIncome", "freeCashFlow")) {
            var margin = percent(amounts.get(key), amounts.get("revenue"));
            if (margin != null) ratios.put(key + "MarginPct", margin);
        }
        var debt = percent(amounts.get("totalDebt"), amounts.get("totalAssets"));
        if (debt != null) ratios.put("debtToAssetsPct", debt);
        return new Year(row.fiscalYear(), row.date(), List.copyOf(sources), amounts, ratios);
    }

    List<Series> series(List<Listing> listings, String question) {
        if (!enabled || listings.isEmpty()) return List.of();
        var provider = fundamentals.getIfAvailable();
        if (provider == null) return List.of();
        boolean margins = question.contains("marg");
        int limit = question.matches(".*\\b(?:5|five|cinq)\\b.*") ? 5 : 3;
        var results = new ArrayList<Series>();
        for (var listing : listings) {
            if (listing.cik() == null) continue;
            var data = provider.load(listing.cik());
            if (data.currency() == null || data.retrievedAt() == null
                    || data.retrievedAt().isBefore(Instant.now().minus(Duration.ofHours(24)))) continue;
            var grouped = data.annual().stream().filter(r -> r.fiscalYear() != null && r.date() != null)
                    .collect(java.util.stream.Collectors.groupingBy(StatementLine::fiscalYear));
            var years = grouped.values().stream().filter(rows -> rows.size() == 1).map(List::getFirst)
                    .sorted(Comparator.comparing(StatementLine::date).reversed()).limit(limit)
                    .map(r -> year(r, data.currency(), margins)).filter(y -> !y.amounts().isEmpty()).toList();
            if (!years.isEmpty()) results.add(new Series(listing.symbol(), listing.name(), listing.exchange(),
                    data.currency(), "SEC EDGAR", data.retrievedAt(), years));
        }
        return results;
    }

    /** Public issuer data only. This contract has no account identifier or user-authored text. */
    public record PublicData(List<Series> series, String businessSymbol, SecBusinessService.Extract business) {}

    PublicData publicData(List<Listing> listings, String q, boolean statements, boolean disclosures) {
        if (!enabled || listings.isEmpty()) return null;
        if (q.matches(".*\\b(?:compare\\w*|comparaison|versus|vs)\\b.*") && listings.size() != 2) return null;
        List<Series> series = List.of();
        SecBusinessService.Extract business = null;
        try {
            if (statements) series = series(listings, q);
            if (disclosures) business = business(listings);
        } catch (RuntimeException unavailable) {
            // Preserve a verified series even when the second source is unavailable.
        }
        if (series.isEmpty() && business == null) return null;
        return new PublicData(series, business == null ? null : listings.getFirst().symbol(), business);
    }

    String localComparison(List<Listing> listings, String q, boolean fr) {
        var data = publicData(listings, q, true, false);
        if (data == null) return fr ? "Je n’ai pas de chiffres vérifiés pour confronter tes hypothèses." : "No verified figures to check your assumptions.";
        var result = new StringBuilder(fr ? "**À confronter aux hypothèses**" : "**Check against your assumptions**");
        for (var series : data.series()) {
            result.append("\n").append(series.symbol()).append(" · ").append(series.currency()).append(" · SEC EDGAR · ").append(series.retrievedAt());
            for (var year : series.fiscalYears()) {
                result.append("\n- FY ").append(year.fiscalYear()).append(" · ").append(year.periodEnd());
                if (year.amounts().containsKey("revenue")) result.append(fr ? " · CA " : " · revenue ").append(year.amounts().get("revenue"));
                if (year.percentages().containsKey("netIncomeMarginPct")) result.append(fr ? " · marge nette " : " · net margin ")
                        .append(year.percentages().get("netIncomeMarginPct")).append("%");
                if (year.amounts().containsKey("freeCashFlow")) result.append(" · FCF ").append(year.amounts().get("freeCashFlow"));
            }
        }
        return result.toString();
    }

    SecBusinessService.Extract business(List<Listing> listings) {
        return enabled && listings.size() == 1 ? business.forAssistant(listings.getFirst().symbol()) : null;
    }
}
