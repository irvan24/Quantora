package com.quantora.backend.industry;

import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.instrument.InstrumentSymbols;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import java.util.List;
import java.util.Objects;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/industries")
class IndustryController {
    private final IndustryRegistry registry;
    private final CompanyReferenceProvider catalog;

    IndustryController(IndustryRegistry registry, CompanyReferenceProvider catalog) {
        this.registry = registry;
        this.catalog = catalog;
    }

    @GetMapping
    List<SectorSummary> directory() {
        return registry.sectors().stream().map(sector -> new SectorSummary(sector.id(), sector.name(),
                sector.industries().stream().map(this::summary).toList())).toList();
    }

    @GetMapping("/{slug}")
    IndustryDetail detail(@PathVariable String slug) {
        var industry = requireIndustry(slug);
        var sector = registry.sectors().stream().filter(entry -> entry.industries().contains(industry)).findFirst().orElseThrow();
        return new IndustryDetail(summary(industry), sector.id(), registry.published(slug));
    }

    @GetMapping("/{slug}/companies")
    List<AssociatedCompany> companies(@PathVariable String slug) {
        var industry = requireIndustry(slug);
        var listings = catalog.lookup(industry.companies().stream().map(IndustryRegistry.Association::symbol).distinct().toList());
        return industry.companies().stream().flatMap(association -> listings.stream()
                .filter(listing -> matches(association, listing))
                .map(listing -> new AssociatedCompany(listing, association,
                        listing.canOpen() ? "/company/" + listing.symbol() : null))).toList();
    }

    @GetMapping("/company/{symbol}/associations")
    List<IndustrySummary> industriesForCompany(@PathVariable String symbol) {
        var listings = catalog.resolve(InstrumentSymbols.normalize(symbol)).items();
        if (listings.size() != 1 || !listings.getFirst().canOpen()) return List.of();
        var listing = listings.getFirst();
        return registry.sectors().stream().flatMap(sector -> sector.industries().stream())
                .filter(industry -> industry.companies().stream().anyMatch(association -> matches(association, listing)))
                .map(this::summary).toList();
    }

    private static boolean matches(IndustryRegistry.Association association, CompanyReferenceProvider.Listing listing) {
        return association.cik().equals(listing.cik()) && association.symbol().equals(listing.symbol())
                && Objects.equals(association.exchange(), listing.exchange());
    }

    private IndustryRegistry.Industry requireIndustry(String slug) {
        var industry = registry.find(slug);
        if (industry == null) throw new NotFoundException("Industry not found");
        return industry;
    }

    private IndustrySummary summary(IndustryRegistry.Industry industry) {
        return new IndustrySummary(industry.id(), industry.slug(), industry.name(),
                registry.published(industry.slug()) == null ? "DRAFT" : "PUBLISHED");
    }

    record IndustrySummary(String id, String slug, String name, String status) {}
    record SectorSummary(String id, String name, List<IndustrySummary> industries) {}
    record IndustryDetail(IndustrySummary industry, String sectorId, IndustryRegistry.Profile content) {}
    record AssociatedCompany(CompanyReferenceProvider.Listing listing, IndustryRegistry.Association evidence, String companyPath) {}
}
