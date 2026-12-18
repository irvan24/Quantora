package com.quantora.backend.economy;

import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/economy/countries")
class EconomicDataController {
    private final EconomicDataService economy;

    EconomicDataController(EconomicDataService economy) {
        this.economy = economy;
    }

    @GetMapping
    List<EconomicDataService.Country> countries() {
        return economy.countries();
    }

    @GetMapping("/{countryCode}/overview")
    EconomicDataService.Overview overview(@PathVariable String countryCode) {
        return economy.overview(countryCode);
    }

    @GetMapping("/{countryCode}/indicators")
    Indicators indicators(@PathVariable String countryCode) {
        var overview = economy.overview(countryCode);
        return new Indicators(overview.countryCode(), overview.availability(),
                overview.indicators().stream().map(EconomicDataService.OverviewItem::indicator).toList());
    }

    @GetMapping("/{countryCode}/indicators/{indicatorId}/observations")
    EconomicDataService.History history(@PathVariable String countryCode, @PathVariable String indicatorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return economy.history(countryCode, indicatorId, from, to);
    }

    record Indicators(String countryCode, EconomicDataService.Availability availability,
                      List<EconomicDataService.Indicator> indicators) {}
}
