package br.edu.unitins.tcc.integrations.llm;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import br.edu.unitins.tcc.integrations.ollama.OllamaClient;
import br.edu.unitins.tcc.integrations.openai.OpenAiChatClient;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

/** Escolhe o cliente de chat por {@code tcc.llm.provider}. */
@ApplicationScoped
class ChatGatewayProducer {

    @ConfigProperty(name = "tcc.llm.provider")
    String provider;

    @Produces
    @Singleton
    ChatGateway gateway(OllamaClient ollama, OpenAiChatClient openai) {
        return switch (LlmProvider.of(provider)) {
            case OLLAMA -> ollama;
            case OPENAI -> openai;
        };
    }
}
