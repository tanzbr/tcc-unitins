package br.edu.unitins.tcc.integrations.wazuh;

import java.util.concurrent.TimeUnit;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

@ApplicationScoped
@IfBuildProfile("prod")
class WazuhClientProducer {

    @Produces
    @ApplicationScoped
    WazuhIndexerRestClient indexerClient(WazuhIndexerConfig config) {
        return QuarkusRestClientBuilder.newBuilder()
                .baseUri(config.baseUrl().orElseThrow(() -> new IllegalStateException(
                        "O polling do Wazuh exige WAZUH_INDEXER_BASE_URL")))
                .connectTimeout(config.connectTimeout().toMillis(), TimeUnit.MILLISECONDS)
                .readTimeout(config.readTimeout().toMillis(), TimeUnit.MILLISECONDS)
                .trustAll(!config.verifyTls())
                .verifyHost(config.verifyTls())
                .build(WazuhIndexerRestClient.class);
    }
}
