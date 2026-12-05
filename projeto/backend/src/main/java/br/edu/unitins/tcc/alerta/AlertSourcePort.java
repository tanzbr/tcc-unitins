package br.edu.unitins.tcc.alerta;

import java.time.Instant;
import java.util.List;

public interface AlertSourcePort {
    List<IncomingAlert> fetchAfter(Instant cursor);
}
