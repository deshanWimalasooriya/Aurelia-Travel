package com.aureliatravel.backend.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParser;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

/**
 * HTTP RestClient bridge to the Python FastAPI Weather-Aware ML & Dijkstra Routing Service.
 * Validates status/Content-Type and logs diagnostic response previews before fallback triggers.
 */
@Component
public class MlServiceClient {

    private static final Logger log = LoggerFactory.getLogger(MlServiceClient.class);

    private final RestClient mlRestClient;
    private final String mlServiceUrl;
    private final JsonParser jsonParser = JsonParserFactory.getJsonParser();

    public MlServiceClient(
            @Qualifier("mlRestClient") RestClient mlRestClient,
            @Value("${aurelia.ml.service-url:http://localhost:8000}") String mlServiceUrl
    ) {
        this.mlRestClient = mlRestClient;
        this.mlServiceUrl = mlServiceUrl.replaceAll("/+$", "");
    }

    public Map<String, Object> planTrip(Map<String, Object> payload) {
        return postJson("/api/ml/generate-plan", payload);
    }

    public Map<String, Object> extendTrip(Map<String, Object> payload) {
        return postJson("/api/ml/extend-trip", payload);
    }

    public Map<String, Object> recalculateTrip(Map<String, Object> payload) {
        return postJson("/api/ml/recalculate-trip", payload);
    }

    public Map<String, Object> health() {
        return getJson("/health");
    }

    private Map<String, Object> postJson(String path, Map<String, Object> payload) {
        String targetUrl = mlServiceUrl + path;
        try {
            ResponseEntity<String> response = mlRestClient.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toEntity(String.class);

            return parseAndValidateJson(targetUrl, response);
        } catch (RestClientResponseException ex) {
            String ct = ex.getResponseHeaders() != null && ex.getResponseHeaders().getContentType() != null
                    ? ex.getResponseHeaders().getContentType().toString()
                    : "unknown";
            String preview = truncate(ex.getResponseBodyAsString());
            log.warn("ML service HTTP error [POST {}] status={} contentType={} bodyPreview={}",
                    targetUrl, ex.getStatusCode(), ct, preview);
            throw ex;
        }
    }

    private Map<String, Object> getJson(String path) {
        String targetUrl = mlServiceUrl + path;
        ResponseEntity<String> response = mlRestClient.get()
                .uri(path)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .toEntity(String.class);
        return parseAndValidateJson(targetUrl, response);
    }

    private Map<String, Object> parseAndValidateJson(String targetUrl, ResponseEntity<String> response) {
        MediaType ct = response.getHeaders().getContentType();
        String body = response.getBody();
        if (body == null || body.isBlank()) {
            throw new IllegalStateException(String.format(
                    "Empty ML response [url=%s, status=%s, contentType=%s]",
                    targetUrl, response.getStatusCode(), ct
            ));
        }

        if (ct != null && !MediaType.APPLICATION_JSON.isCompatibleWith(ct)) {
            log.warn("Unexpected ML Content-Type [url={}, status={}, contentType={}, bodyPreview={}]",
                    targetUrl, response.getStatusCode(), ct, truncate(body));
            if (!body.trim().startsWith("{")) {
                throw new IllegalStateException(String.format(
                        "Non-JSON ML response [url=%s, status=%s, contentType=%s, body=%s]",
                        targetUrl, response.getStatusCode(), ct, truncate(body)
                ));
            }
        }

        try {
            return jsonParser.parseMap(body);
        } catch (Exception parseEx) {
            log.warn("Failed to parse ML JSON [url={}, status={}, contentType={}, bodyPreview={}]",
                    targetUrl, response.getStatusCode(), ct, truncate(body));
            throw new IllegalStateException("Malformed ML JSON response from " + targetUrl, parseEx);
        }
    }

    private String truncate(String body) {
        if (body == null) return "<empty>";
        String clean = body.replaceAll("\\s+", " ").trim();
        return clean.length() > 300 ? clean.substring(0, 300) + "..." : clean;
    }
}
