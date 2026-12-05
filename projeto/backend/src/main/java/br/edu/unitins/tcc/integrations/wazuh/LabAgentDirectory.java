package br.edu.unitins.tcc.integrations.wazuh;

import java.util.List;
import java.util.Set;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Agentes conhecidos do laboratório, configurados localmente. Substitui a consulta ao
 * Wazuh Server: a validação de parâmetros continua exigindo agente conhecido, sem I/O externo.
 */
@ApplicationScoped
public class LabAgentDirectory implements WazuhAgentDirectory {

    private final Set<String> agents;

    @Inject
    public LabAgentDirectory(@ConfigProperty(name = "tcc.wazuh.lab-agents") List<String> agents) {
        this.agents = Set.copyOf(agents.stream().map(String::trim).filter(value -> !value.isEmpty()).toList());
    }

    @Override
    public boolean agentExists(String agentId) {
        return agents.contains(agentId);
    }
}
