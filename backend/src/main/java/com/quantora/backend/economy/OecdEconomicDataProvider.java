package com.quantora.backend.economy;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class OecdEconomicDataProvider implements EconomicDataProvider {
    private static final Logger log = LoggerFactory.getLogger(OecdEconomicDataProvider.class);
    private final String baseUrl;
    private final HttpClient client;
    private final Duration timeout;

    OecdEconomicDataProvider(
            @Value("${sapio.economy.oecd.base-url:https://sdmx.oecd.org/public/rest/v1}") URI base,
            @Value("${sapio.economy.oecd.connect-timeout:PT5S}") Duration connectTimeout,
            @Value("${sapio.economy.oecd.request-timeout:PT15S}") Duration timeout) {
        if (!"https".equals(base.getScheme()) || !"sdmx.oecd.org".equalsIgnoreCase(base.getHost())
                || base.getPort() != -1 || base.getUserInfo() != null
                || base.getQuery() != null || base.getFragment() != null
                || !base.getPath().matches("/public/rest(?:/v1)?/?")
                || connectTimeout.isNegative() || connectTimeout.isZero()
                || timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofSeconds(30)) > 0) {
            throw new IllegalArgumentException("Invalid OECD endpoint or timeout");
        }
        this.baseUrl = base.toString().replaceFirst("/$", "");
        this.timeout = timeout;
        this.client = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
    }

    @Override
    public URI request(EconomicSeries series, LocalDate from, LocalDate to) {
        if (!"OECD".equals(series.provider()) || !series.dataset().matches("[A-Z.]+,[A-Z0-9_]+@[A-Z0-9_]+")
                || !series.version().matches("[0-9]+\\.[0-9]+")
                || !series.key().matches("[A-Z0-9_]+(?:\\.[A-Z0-9_]+)+")
                || series.key().split("\\.").length != series.dimensions().size()) {
            throw new IllegalArgumentException("Invalid targeted OECD series definition");
        }
        return URI.create(baseUrl + "/data/" + series.dataset() + "," + series.version() + "/" + series.key()
                + "?startPeriod=" + format(from, series) + "&endPeriod=" + format(to, series)
                + "&format=csvfilewithlabels");
    }

    private static String format(LocalDate date, EconomicSeries series) {
        return switch (series.monthsPerPeriod()) {
            case 12 -> Integer.toString(date.getYear());
            case 3 -> date.getYear() + "-Q" + ((date.getMonthValue() - 1) / 3 + 1);
            default -> date.format(DateTimeFormatter.ofPattern("uuuu-MM", Locale.ROOT));
        };
    }

    @Override
    public List<EconomicSeries.Point> fetch(EconomicSeries series, LocalDate from, LocalDate to)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(request(series, from, to)).timeout(timeout).GET().build();
        for (int attempt = 1; ; attempt++) {
            long start = System.nanoTime();
            HttpResponse<byte[]> response;
            try {
                response = client.send(request,
                        HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), 512 * 1024));
            } catch (IOException ex) {
                log.warn("OECD transport failure series={} attempt={} elapsedMs={}",
                        series.id(), attempt, elapsedMillis(start));
                if (attempt == 2) throw new Failure("TRANSPORT", null);
                Thread.sleep(1000);
                continue;
            }
            int status = response.statusCode();
            log.info("OECD response series={} attempt={} status={} elapsedMs={}",
                    series.id(), attempt, status, elapsedMillis(start));
            if (status == 200) {
                String type = response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
                if (!type.startsWith("application/vnd.sdmx.data+csv") || !type.matches(".*;\\s*version=2(?:\\s*;.*)?")) {
                    throw new Failure("INVALID_FORMAT", null);
                }
                return SdmxCsv.parse(new String(response.body(), StandardCharsets.UTF_8), series, from, to, Instant.now());
            }
            var retry = response.headers().firstValue("Retry-After");
            if (status == 429 || retry.isPresent()) {
                throw new Failure("HTTP_" + status, retryNotBefore(retry.orElse(""), Instant.now()));
            }
            if (attempt == 2 || !List.of(500, 502, 503, 504).contains(status)) {
                throw new Failure("HTTP_" + status, null);
            }
            Thread.sleep(1000);
        }
    }

    static Instant retryNotBefore(String header, Instant now) {
        Instant minimum = now.plus(Duration.ofHours(1));
        try {
            Instant requested = header.matches("[0-9]{1,10}") ? now.plusSeconds(Long.parseLong(header))
                    : ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            return requested.isAfter(minimum) ? requested : minimum;
        } catch (DateTimeParseException ex) {
            return minimum;
        }
    }

    private static long elapsedMillis(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }
}
