package com.quantora.backend.config;

import com.quantora.backend.marketdata.CachingMarketDataClient;
import com.quantora.backend.marketdata.MarketDataClient;
import com.quantora.backend.marketdata.FinancialReadProvider;
import com.quantora.backend.marketdata.FundamentalDataProvider;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import com.quantora.backend.marketdata.sec.SecFinancialReadAdapter;
import org.springframework.beans.factory.ObjectProvider;
import com.quantora.backend.marketdata.UnavailableMarketDataClient;
import com.quantora.backend.marketdata.fmp.FmpMarketDataClient;
import com.quantora.backend.marketdata.stub.StubMarketDataClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;

@Configuration
public class MarketDataConfiguration {

    private static final Logger log = LoggerFactory.getLogger(MarketDataConfiguration.class);

    @Bean
    @Primary
    public MarketDataClient marketDataClient(MarketDataProperties properties, ObjectMapper objectMapper,
            @Value("${FMP_REQUESTS_PER_MINUTE:240}") int requestLimit) {
        String provider = properties.provider().trim().toLowerCase();
        MarketDataClient delegate = switch (provider) {
            case "stub" -> new StubMarketDataClient();
            case "fmp" -> fmpClient(properties, objectMapper, requestLimit);
            default -> throw new IllegalStateException(
                    "Unknown market-data provider '" + properties.provider()
                            + "'. Supported values: fmp, stub."
            );
        };
        return new CachingMarketDataClient(delegate, properties.cacheTtl());
    }

    @Bean("aiFinancialReadProvider")
    public FinancialReadProvider aiFinancialReadProvider(
            MarketDataClient legacy, CompanyReferenceProvider catalog,
            ObjectProvider<FundamentalDataProvider> fundamentals,
            @Value("${sapio.ai.financial-provider:legacy}") String provider) {
        return switch (provider) {
            case "legacy" -> legacy;
            case "sec" -> new SecFinancialReadAdapter(catalog, fundamentals.getObject());
            default -> throw new IllegalArgumentException("Unknown AI financial provider: " + provider);
        };
    }

    private static MarketDataClient fmpClient(MarketDataProperties properties, ObjectMapper objectMapper, int requestLimit) {
        if (!properties.fmp().apiKeyConfigured()) {
            log.warn("quantora.market-data: FMP_API_KEY is missing; company lookup is disabled");
            return new UnavailableMarketDataClient();
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(4));
        factory.setReadTimeout(Duration.ofSeconds(8));
        RestClient restClient = RestClient.builder()
                .baseUrl(trimTrailingSlash(properties.fmp().baseUrl()))
                .requestFactory(factory)
                .build();
        return new FmpMarketDataClient(restClient, properties.fmp().apiKey().trim(), objectMapper).withRequestLimit(requestLimit);
    }

    private static String trimTrailingSlash(String baseUrl) {
        if (baseUrl.endsWith("/")) {
            return baseUrl.substring(0, baseUrl.length() - 1);
        }
        return baseUrl;
    }
}
