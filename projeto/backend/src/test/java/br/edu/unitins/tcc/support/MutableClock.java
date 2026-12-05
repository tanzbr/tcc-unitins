package br.edu.unitins.tcc.support;

import java.time.Duration;
import java.time.Instant;

import br.edu.unitins.tcc.shared.ClockPort;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

/** Relógio de teste: segue o relógio do sistema, mais um deslocamento ajustável. */
@Alternative
@Priority(1)
@ApplicationScoped
public class MutableClock implements ClockPort {

    private volatile Duration offset = Duration.ZERO;

    @Override
    public Instant now() {
        return Instant.now().plus(offset);
    }

    public void advance(Duration duration) {
        offset = offset.plus(duration);
    }

    public void reset() {
        offset = Duration.ZERO;
    }
}
