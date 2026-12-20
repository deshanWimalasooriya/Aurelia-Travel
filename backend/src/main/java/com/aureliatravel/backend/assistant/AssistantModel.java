package com.aureliatravel.backend.assistant;

import java.util.List;
import java.util.Map;

/** The language model behind the assistant. Tests use a scripted one, so they need no AI. */
public interface AssistantModel {

    /** @param arguments what the model sent, or null if it wasn't a JSON object */
    record ToolCall(String id, String name, String rawArguments, Map<String, Object> arguments) {}

    record Reply(String text, List<ToolCall> toolCalls, long inputTokens, long outputTokens) {}

    /** Messages and tools are in the OpenAI chat format. An empty tool list means "answer in words". */
    Reply chat(List<Map<String, Object>> messages, List<Map<String, Object>> tools);

    class UnavailableException extends RuntimeException {
        private final boolean mayBeCharged;

        /** @param mayBeCharged false when the provider refused the request, so it can't have cost anything */
        public UnavailableException(String message, boolean mayBeCharged) {
            super(message);
            this.mayBeCharged = mayBeCharged;
        }

        public boolean mayBeCharged() { return mayBeCharged; }
    }
}
