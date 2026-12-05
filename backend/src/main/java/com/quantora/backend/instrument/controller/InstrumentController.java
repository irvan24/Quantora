package com.quantora.backend.instrument.controller;

import com.quantora.backend.instrument.service.InstrumentService;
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

@RestController
@RequestMapping("/api/instruments")
public class InstrumentController {

    private final InstrumentService instrumentService;

    public InstrumentController(InstrumentService instrumentService) {
        this.instrumentService = instrumentService;
    }

    @GetMapping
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
