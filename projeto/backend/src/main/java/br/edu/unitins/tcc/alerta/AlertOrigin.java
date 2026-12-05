package br.edu.unitins.tcc.alerta;

/** Origem do alerta: polling do Wazuh Indexer ou importação do corpus capturado. */
public enum AlertOrigin {
    WAZUH,
    CORPUS
}
