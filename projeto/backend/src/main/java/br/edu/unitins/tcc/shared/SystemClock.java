package br.edu.unitins.tcc.shared;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class SystemClock implements ClockPort {

    private final AtomicReference<Instant> last = new AtomicReference<>();

    @Override
    public Instant now() {
        Instant current = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return last.updateAndGet(previous -> previous == null || current.isAfter(previous)
                ? current
                : previous.plus(1, ChronoUnit.MICROS));
    }
}
