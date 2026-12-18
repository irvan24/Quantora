package com.quantora.backend.marketdata.sec;

import com.quantora.backend.instrument.InstrumentSymbols;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SecBusinessController {
    private final SecBusinessService business;

    SecBusinessController(SecBusinessService business) {
        this.business = business;
    }

    @GetMapping("/api/instruments/{symbol}/business")
    SecBusinessService.Workspace get(@PathVariable String symbol) {
        return business.get(InstrumentSymbols.normalize(symbol));
    }
}
