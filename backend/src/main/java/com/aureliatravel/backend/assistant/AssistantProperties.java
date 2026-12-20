package com.aureliatravel.backend.assistant;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;
import java.net.URI;
import java.util.Set;

/**
 * Settings of the trip assistant ({@code aurelia.assistant.*}). It works with any service that
 * accepts OpenAI-style chat requests: Ollama by default, or a hosted provider.
 */
@ConfigurationProperties("aurelia.assistant")
public record AssistantProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("http://127.0.0.1:11434/v1") String baseUrl,
        @DefaultValue("aurelia-assistant") String model,
        @DefaultValue("") String apiKey,
        @DefaultValue("90") int timeoutSeconds,
        @DefaultValue("6") int maxCallsPerMessage,
        @DefaultValue("600") int maxOutputTokens,
        @DefaultValue("1000") int maxMessageLength,
        @DefaultValue("20") int messagesPerDay,
        @DefaultValue("10") int maxConcurrent,
        @DefaultValue("0") BigDecimal inputPricePerMillion,
        @DefaultValue("0") BigDecimal outputPricePerMillion,
        @DefaultValue("0") BigDecimal monthlyBudgetUsd
) {
    public AssistantProperties {
        URI uri = URI.create(baseUrl);
        boolean local = uri.getHost() != null && Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost());
        if (!"https".equals(uri.getScheme()) && !local) {
            throw new IllegalArgumentException("ASSISTANT_BASE_URL must use https unless it is on this computer");
        }
        baseUrl = baseUrl.replaceAll("/+$", "");
    }

    /** Paid providers are limited by the monthly budget; without prices nothing is counted. */
    boolean isPaid() {
        return inputPricePerMillion.signum() > 0 || outputPricePerMillion.signum() > 0;
    }

    BigDecimal cost(long inputTokens, long outputTokens) {
        return inputPricePerMillion.multiply(BigDecimal.valueOf(inputTokens))
                .add(outputPricePerMillion.multiply(BigDecimal.valueOf(outputTokens)))
                .movePointLeft(6);
    }
}
