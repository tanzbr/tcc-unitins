package br.edu.unitins.tcc.acao;

public sealed interface ActionParameters permits
        ActionParameters.BlockIpParameters,
        ActionParameters.DisableAccountParameters,
        ActionParameters.IntegrityScanParameters,
        ActionParameters.QuarantineParameters,
        ActionParameters.NotifyAnalystsParameters {

    record BlockIpParameters(String ip, String agentId, int timeoutSeconds) implements ActionParameters {
    }

    record DisableAccountParameters(String username, String agentId) implements ActionParameters {
    }

    record IntegrityScanParameters(String agentId) implements ActionParameters {
    }

    record QuarantineParameters(String agentId, String targetGroup) implements ActionParameters {
    }

    record NotifyAnalystsParameters(String subject, String summary) implements ActionParameters {
    }
}
