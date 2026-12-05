package br.edu.unitins.tcc.integrations.ollama;

import java.time.Duration;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class OllamaCallBudget {

    public Duration callDeadline(GenerationSettings configuration) {
        return runtimeTimeout(configuration);
    }

    public long timeoutMillis(GenerationSettings configuration) {
        return timeoutMillis(runtimeTimeout(configuration));
    }

    public int connectTimeoutMillis(GenerationSettings configuration) {
        long timeoutMillis = timeoutMillis(configuration);
        if (timeoutMillis > Integer.MAX_VALUE) {
            throw new IllegalStateException(
                    "O timeout runtime excede o limite do timeout de conexão");
        }
        return Math.toIntExact(timeoutMillis);
    }

    private static Duration runtimeTimeout(GenerationSettings configuration) {
        if (configuration == null) {
            throw new IllegalStateException("A configuração runtime é obrigatória");
        }
        Duration timeout = configuration.timeout();
        validateResolution(timeout);
        return timeout;
    }

    private static void validateResolution(Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalStateException("tcc.llm.timeout deve ser uma duração positiva");
        }
        if (timeout.getNano() % 1_000_000 != 0) {
            throw new IllegalStateException(
                    "tcc.llm.timeout deve ter resolução exata de milissegundos");
        }
    }

    private static long timeoutMillis(Duration timeout) {
        try {
            return timeout.toMillis();
        } catch (ArithmeticException exception) {
            throw new IllegalStateException(
                    "tcc.llm.timeout excede o intervalo representável em milissegundos", exception);
        }
    }
}
