package com.quantora.backend.economy;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

interface EconomicDataProvider {
    URI request(EconomicSeries series, LocalDate from, LocalDate to);

    List<EconomicSeries.Point> fetch(EconomicSeries series, LocalDate from, LocalDate to)
            throws IOException, InterruptedException;

    final class Failure extends IOException {
        final String kind;
        final Instant retryNotBefore;

        Failure(String kind, Instant retryNotBefore) {
            super(kind);
            this.kind = kind;
            this.retryNotBefore = retryNotBefore;
        }
    }
}
