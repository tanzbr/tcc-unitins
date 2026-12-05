package br.edu.unitins.tcc.integrations.wazuh;

import java.time.Instant;
import java.util.List;

public interface WazuhAlertQuery {

    List<WazuhAlertDto> alertsAfter(Instant cursor);
}
