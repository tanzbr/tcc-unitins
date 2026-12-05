package br.edu.unitins.tcc.shared;

import java.time.Instant;

public interface ClockPort {
    Instant now();
}
