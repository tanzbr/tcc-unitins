package br.edu.unitins.tcc.integrations.wazuh;

@FunctionalInterface
public interface WazuhAgentDirectory {

    boolean agentExists(String agentId);
}
