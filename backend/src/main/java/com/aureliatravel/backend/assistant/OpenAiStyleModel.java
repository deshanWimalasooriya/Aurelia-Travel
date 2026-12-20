package com.aureliatravel.backend.assistant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.json.JsonParser;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.*;

/**
 * Talks to any service with an OpenAI-style {@code /chat/completions} endpoint, such as Ollama.
 * Message contents are never logged.
 */
@Component
@EnableConfigurationProperties(AssistantProperties.class)
public class OpenAiStyleModel implements AssistantModel {

    private static final Logger log = LoggerFactory.getLogger(OpenAiStyleModel.class);

    private final RestClient client;
    private final AssistantProperties properties;
    private final JsonParser json = JsonParserFactory.getJsonParser();

    public OpenAiStyleModel(RestClient.Builder builder, AssistantProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(properties.timeoutSeconds()));
        this.client = builder.clone()
                .baseUrl(properties.baseUrl())
                .defaultHeaders(headers -> {
                    if (!properties.apiKey().isBlank()) headers.setBearerAuth(properties.apiKey().trim());
                })
                .requestFactory(factory)
                .build();
    }

    @Override
    public Reply chat(List<Map<String, Object>> messages, List<Map<String, Object>> tools) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.model());
        body.put("messages", messages);
        body.put("max_tokens", properties.maxOutputTokens());
        body.put("temperature", 0);
        body.put("stream", false);
        if (!tools.isEmpty()) body.put("tools", tools);

        String response;
        try {
            response = client.post().uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException ex) {
            // The status only: error bodies can repeat the request.
            log.warn("Assistant model refused the request: status={}", ex.getStatusCode());
            throw new UnavailableException("refused", false);
        } catch (RestClientException ex) {
            log.warn("Assistant model could not be reached: {}", ex.getClass().getSimpleName());
            throw new UnavailableException("unreachable", true);
        }
        try {
            return parse(response);
        } catch (RuntimeException ex) {
            log.warn("Assistant model sent an unreadable answer: {}", ex.getClass().getSimpleName());
            throw new UnavailableException("unreadable", true);
        }
    }

    Reply parse(String response) {
        Map<String, Object> root = json.parseMap(response);
        Map<?, ?> choice = (Map<?, ?>) ((List<?>) root.get("choices")).getFirst();
        Map<?, ?> message = (Map<?, ?>) choice.get("message");

        List<ToolCall> calls = new ArrayList<>();
        if (message.get("tool_calls") instanceof List<?> list) {
            for (Object o : list) {
                Map<?, ?> call = (Map<?, ?>) o;
                Map<?, ?> function = (Map<?, ?>) call.get("function");
                String raw = function.get("arguments") != null ? String.valueOf(function.get("arguments")) : "{}";
                String id = call.get("id") != null ? String.valueOf(call.get("id")) : "call_" + calls.size();
                calls.add(new ToolCall(id, String.valueOf(function.get("name")), raw, arguments(raw)));
            }
        }
        Map<?, ?> usage = root.get("usage") instanceof Map<?, ?> u ? u : Map.of();
        String text = message.get("content") != null ? String.valueOf(message.get("content")) : "";
        return new Reply(text, calls, number(usage.get("prompt_tokens")), number(usage.get("completion_tokens")));
    }

    private Map<String, Object> arguments(String raw) {
        try {
            return raw.isBlank() ? Map.of() : json.parseMap(raw);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static long number(Object value) {
        return value instanceof Number n ? n.longValue() : 0;
    }
}
