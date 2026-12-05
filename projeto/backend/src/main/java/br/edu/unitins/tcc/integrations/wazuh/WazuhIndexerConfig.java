package br.edu.unitins.tcc.integrations.wazuh;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "tcc.wazuh-indexer")
public interface WazuhIndexerConfig {

    Optional<URI> baseUrl();

    Optional<String> username();

    Optional<String> password();

    Duration connectTimeout();

    Duration readTimeout();

    @WithDefault("500")
    int pageSize();

    @WithDefault("true")
    boolean verifyTls();
}
