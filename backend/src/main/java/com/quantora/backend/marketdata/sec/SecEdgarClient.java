package com.quantora.backend.marketdata.sec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
class SecEdgarClient {
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final long REQUEST_SPACING_NANOS = Duration.ofMillis(350).toNanos();

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Semaphore inFlight = new Semaphore(2);
    private final ObjectMapper json;
    private final String userAgent;
    private long nextRequest = System.nanoTime();

    SecEdgarClient(ObjectMapper json, @Value("${sapio.sec.catalog.user-agent:}") String userAgent) {
        this.json = json;
        this.userAgent = userAgent;
    }

    void requireContact() {
        if (!userAgent.matches(".+\\s+[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new IllegalArgumentException("SEC access requires an organization and contact email in SEC_CATALOG_USER_AGENT.");
        }
    }

    JsonNode catalog() throws IOException, InterruptedException {
        return get("https://www.sec.gov/files/company_tickers_exchange.json");
    }

    JsonNode submissions(String cik) throws IOException, InterruptedException {
        return get("https://data.sec.gov/submissions/CIK" + validCik(cik) + ".json");
    }

    JsonNode companyFacts(String cik) throws IOException, InterruptedException {
        return get("https://data.sec.gov/api/xbrl/companyfacts/CIK" + validCik(cik) + ".json");
    }

    JsonNode olderSubmissions(String name) throws IOException, InterruptedException {
        if (!name.matches("CIK[0-9]{10}-submissions-[0-9]{3,}\\.json")) {
            throw new IllegalArgumentException("Invalid SEC submissions archive.");
        }
        return get("https://data.sec.gov/submissions/" + name);
    }

    static String filingUrl(String cik, String accession, String document) {
        validCik(cik);
        if (!accession.matches("[0-9]{10}-[0-9]{2}-[0-9]{6}")
                || !document.matches("[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,199}")) {
            throw new IllegalArgumentException("Invalid SEC filing path.");
        }
        return "https://www.sec.gov/Archives/edgar/data/" + Long.parseLong(cik) + "/"
                + accession.replace("-", "") + "/" + document;
    }

    byte[] filing(String cik, String accession, String document) throws IOException, InterruptedException {
        return getBytes(filingUrl(cik, accession, document), "text/html, application/xhtml+xml");
    }

    private static String validCik(String cik) {
        if (!cik.matches("[0-9]{10}")) throw new IllegalArgumentException("Invalid SEC CIK.");
        return cik;
    }

    private JsonNode get(String url) throws IOException, InterruptedException {
        return json.readTree(getBytes(url, "application/json"));
    }

    private byte[] getBytes(String url, String accept) throws IOException, InterruptedException {
        requireContact();
        if (!inFlight.tryAcquire(3, TimeUnit.SECONDS)) throw new IOException("SEC client is busy.");
        try {
            awaitRequestSlot();
            var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
                    .header("User-Agent", userAgent).header("Accept", accept).GET().build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var body = response.body()) {
                if (response.statusCode() == 429 || response.statusCode() == 403) {
                    synchronized (this) {
                        nextRequest = System.nanoTime() + Duration.ofMinutes(1).toNanos();
                    }
                }
                if (response.statusCode() != 200) throw new IOException("SEC returned HTTP " + response.statusCode());
                var executor = Executors.newVirtualThreadPerTaskExecutor();
                try {
                    byte[] content = executor.submit(() -> body.readNBytes(MAX_BYTES + 1)).get(20, TimeUnit.SECONDS);
                    if (content.length > MAX_BYTES) throw new IOException("SEC payload exceeds size limit.");
                    return content;
                } catch (ExecutionException | TimeoutException ex) {
                    throw new IOException("Could not read SEC response.", ex);
                } finally {
                    executor.shutdownNow();
                }
            }
        } finally {
            inFlight.release();
        }
    }

    private void awaitRequestSlot() throws IOException, InterruptedException {
        while (true) {
            long delay;
            synchronized (this) {
                long now = System.nanoTime();
                delay = nextRequest - now;
                if (delay <= 0) {
                    nextRequest = now + REQUEST_SPACING_NANOS;
                    return;
                }
            }
            if (delay > REQUEST_SPACING_NANOS) throw new IOException("SEC client is in cooldown.");
            TimeUnit.NANOSECONDS.sleep(delay);
        }
    }
}
