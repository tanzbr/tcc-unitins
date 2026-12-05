package br.edu.unitins.tcc.integrations.openai;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatMessage;

public final class OpenAiDtos {

    private OpenAiDtos() {
    }

    /** Corpo de {@code POST /v1/chat/completions}; {@code seed} nulo é omitido. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ChatCompletionRequest(
            String model,
            List<ChatMessage> messages,
            @JsonProperty("response_format") Object responseFormat,
            double temperature,
            @JsonProperty("reasoning_effort") String reasoningEffort,
            Long seed,
            @JsonProperty("max_completion_tokens") int maxCompletionTokens) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChatCompletionResponse(
            String model,
            @JsonProperty("system_fingerprint") String systemFingerprint,
            List<Choice> choices,
            Usage usage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(Message message, @JsonProperty("finish_reason") String finishReason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Message(String role, String content, String refusal) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(
            @JsonProperty("prompt_tokens") Integer promptTokens,
            @JsonProperty("completion_tokens") Integer completionTokens,
            @JsonProperty("completion_tokens_details") CompletionTokensDetails completionTokensDetails) {

        public Integer reasoningTokens() {
            return completionTokensDetails == null ? null : completionTokensDetails.reasoningTokens();
        }
    }

    /** {@code reasoning_tokens} = 0 confirma que o raciocínio ficou desligado. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CompletionTokensDetails(@JsonProperty("reasoning_tokens") Integer reasoningTokens) {
    }
}
