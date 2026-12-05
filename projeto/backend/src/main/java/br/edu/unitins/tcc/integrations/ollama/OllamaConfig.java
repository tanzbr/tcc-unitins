package br.edu.unitins.tcc.integrations.ollama;

import java.net.URI;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "tcc.ollama")
public interface OllamaConfig {
    URI baseUrl();
}
