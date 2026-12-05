package br.edu.unitins.tcc.integrations.ollama;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;

class OllamaCallBudgetTest {

    @Test
    void defaultTimeoutDefinesExactClientDeadline() {
        OllamaCallBudget budget = new OllamaCallBudget();
        GenerationSettings configuration = configuration(Duration.ofSeconds(120));

        assertEquals(Duration.ofSeconds(120), budget.callDeadline(configuration));
        assertEquals(120_000L, budget.timeoutMillis(configuration));
        assertEquals(120_000, budget.connectTimeoutMillis(configuration));
    }

    @Test
    void rejectsNullZeroNegativeAndTruncatedMillisecondTimeouts() {
        OllamaCallBudget budget = new OllamaCallBudget();
        assertThrows(IllegalStateException.class, () -> budget.callDeadline(configuration(null)));
        assertThrows(IllegalStateException.class, () -> budget.callDeadline(configuration(Duration.ZERO)));
        assertThrows(IllegalStateException.class, () -> budget.callDeadline(configuration(Duration.ofNanos(-1))));
        assertThrows(IllegalStateException.class, () -> budget.callDeadline(configuration(Duration.ofNanos(999_999))));
        assertThrows(IllegalStateException.class, () -> budget.callDeadline(configuration(Duration.ofNanos(1_500_000))));
    }

    @Test
    void acceptsOneMillisecondWithoutTruncation() {
        assertEquals(1, new OllamaCallBudget().connectTimeoutMillis(configuration(Duration.ofMillis(1))));
    }

    @Test
    void rejectsTimeoutThatDoesNotFitConnectTimeoutInteger() {
        assertThrows(IllegalStateException.class,
                () -> new OllamaCallBudget().connectTimeoutMillis(
                        configuration(Duration.ofMillis((long) Integer.MAX_VALUE + 1))));
    }

    private static GenerationSettings configuration(Duration timeout) {
        return new GenerationSettings("fixture-llm", "fixture-embedding", "fixture", "/prompts/fixture.txt", "{{ALERT}} {{HISTORICAL_CASES}} {{ALLOWED_CATALOG}}", 5, 0.0, 42L, timeout, "fixture");
    }
}
