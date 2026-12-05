package br.edu.unitins.tcc.integrations.llm;

/** Provedor do modelo de chat ({@code tcc.llm.provider}). O embedding é sempre do Ollama. */
public enum LlmProvider {
    OLLAMA("ollama"),
    OPENAI("openai");

    private final String id;

    LlmProvider(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static LlmProvider of(String value) {
        for (LlmProvider provider : values()) {
            if (provider.id.equals(value)) {
                return provider;
            }
        }
        throw new IllegalStateException("tcc.llm.provider deve ser ollama ou openai: " + value);
    }
}
