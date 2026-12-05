package br.edu.unitins.tcc.integrations.llm;

import java.util.UUID;

import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatRequest;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatResult;
import br.edu.unitins.tcc.recomendacao.GenerationSettings;

/**
 * Chamada de chat do gerador. Recebe as mesmas mensagens e restrições do schema em qualquer
 * provedor; timeout vira {@code LlmTimeoutException} e as demais falhas, {@code LlmUnavailableException}.
 */
public interface ChatGateway {

    ChatResult chat(ChatRequest request, GenerationSettings configuration, UUID alertId);

    LlmProvider provider();
}
