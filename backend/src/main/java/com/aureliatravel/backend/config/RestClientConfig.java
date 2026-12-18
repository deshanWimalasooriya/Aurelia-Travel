package com.aureliatravel.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Configures HTTP RestClient instances using Spring Boot's auto-configured builder
 * (retaining Jackson JSON converters) for FastAPI ML and Supabase Storage.
 */
@Configuration
public class RestClientConfig {

    public static final String ML_API_KEY_HEADER = "X-ML-Api-Key";

    @Bean("mlRestClient")
    public RestClient mlRestClient(
            RestClient.Builder builder,
            @Value("${aurelia.ml.service-url:http://localhost:8000}") String mlServiceUrl,
            @Value("${aurelia.ml.timeout-ms:12000}") int timeoutMs,
            @Value("${aurelia.ml.api-key:}") String mlApiKey
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);
        return builder.clone()
                .baseUrl(mlServiceUrl.replaceAll("/+$", ""))
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                // NS-19: shared key the ML service requires; without it plans fall back locally.
                .defaultHeaders(headers -> {
                    if (mlApiKey != null && !mlApiKey.isBlank()) {
                        headers.set(ML_API_KEY_HEADER, mlApiKey.trim());
                    }
                })
                .requestFactory(factory)
                .build();
    }

    @Bean("genericRestClient")
    public RestClient genericRestClient(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(8000);
        factory.setReadTimeout(12000);
        return builder.clone()
                .requestFactory(factory)
                .build();
    }
}
