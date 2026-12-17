package com.quantora.backend.instrument.controller;

import com.quantora.backend.instrument.service.InstrumentService;
import com.quantora.backend.instrument.InstrumentSymbols;
import com.quantora.backend.instrument.InstrumentQueries;
import com.quantora.backend.common.exception.BadRequestException;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import com.quantora.backend.marketdata.model.CompanyProfile;
import com.quantora.backend.marketdata.model.CompanyStatements;
import com.quantora.backend.marketdata.model.InstrumentMatch;
import com.quantora.backend.marketdata.model.LogoImage;
import com.quantora.backend.marketdata.model.PricePoint;
import org.springframework.http.CacheControl;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/instruments")
public class InstrumentController {

    private final InstrumentService instrumentService;

    private final CompanyReferenceProvider catalog;

    public InstrumentController(InstrumentService instrumentService, CompanyReferenceProvider catalog) {
        this.catalog = catalog;
        this.instrumentService = instrumentService;
    }

    @GetMapping(params = "source=sec")
    public List<CompanyReferenceProvider.Listing> catalogSearch(
            @RequestParam(value = "q", required = false) String query) {
        String term = catalogTerm(query);
        return term == null || term.isEmpty() ? List.of() : catalog.search(term, InstrumentQueries.MAX_RESULTS);
    }

    @GetMapping("/catalog")
    public CompanyReferenceProvider.Page discover(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "") String exchange,
            @RequestParam(defaultValue = "0") String page,
            @RequestParam(defaultValue = "24") String size) {
        String term = catalogTerm(q);
        if (term == null || exchange.length() > 80) throw new BadRequestException("Invalid catalog filter.");
        return catalog.discover(term, exchange.trim().toUpperCase(Locale.ROOT),
                boundedNumber(page, 0, 100000), boundedNumber(size, 1, 50));
    }

    @GetMapping("/catalog/lookup")
    public List<CompanyReferenceProvider.Listing> catalogLookup(@RequestParam List<String> symbols) {
        if (symbols.size() > 20) throw new BadRequestException("At most 20 symbols are allowed.");
        return catalog.lookup(symbols.stream().filter(InstrumentSymbols::isValid)
                .map(InstrumentSymbols::normalize).distinct().toList());
    }

    private static String catalogTerm(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String term = raw.trim();
        return term.length() == 1 && InstrumentSymbols.isValid(term) ? term : InstrumentQueries.normalize(term);
    }

    private static int boundedNumber(String raw, int min, int max) {
        try {
            int value = Integer.parseInt(raw);
            if (value >= min && value <= max) return value;
        } catch (NumberFormatException ignored) {
            // The same validation response applies to malformed and out-of-range values.
        }
        throw new BadRequestException("Invalid catalog pagination.");
    }

    @GetMapping(params = "!source")
    public List<InstrumentMatch> search(@RequestParam(value = "q", required = false) String query) {
        return instrumentService.search(query);
    }

    @GetMapping("/{symbol}")
    public CompanyProfile get(@PathVariable String symbol) {
        return instrumentService.getBySymbol(symbol);
    }

    @GetMapping("/{symbol}/statements")
    public CompanyStatements statements(
            @PathVariable String symbol,
            @RequestParam(value = "period", required = false) String period
    ) {
        return instrumentService.statements(symbol, period);
    }

    @GetMapping("/{symbol}/logo")
    public ResponseEntity<byte[]> logo(@PathVariable String symbol) {
        return instrumentService.logo(symbol)
                .map(this::logoResponse)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{symbol}/prices")
    public List<PricePoint> prices(@PathVariable String symbol) {
        return instrumentService.prices(symbol);
    }

    private ResponseEntity<byte[]> logoResponse(LogoImage image) {
        MediaType type;
        try {
            type = MediaType.parseMediaType(image.contentType());
        } catch (InvalidMediaTypeException ex) {
            type = MediaType.IMAGE_PNG;
        }
        return ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(6)).cachePrivate())
                .body(image.bytes());
    }

}
