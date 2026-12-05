package br.edu.unitins.tcc.historico;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public enum EmbeddingPurpose {
    DOCUMENT("search_document: "),
    QUERY("search_query: ");

    private final String prefix;

    EmbeddingPurpose(String prefix) {
        this.prefix = prefix;
    }

    String apply(String canonicalText) {
        if (canonicalText == null || canonicalText.isBlank()) {
            throw new IllegalArgumentException("O texto canônico do embedding é obrigatório");
        }
        for (EmbeddingPurpose purpose : values()) {
            if (canonicalText.startsWith(purpose.prefix.substring(0, purpose.prefix.length() - 1))) {
                throw new IllegalArgumentException("O texto canônico do embedding não pode conter prefixo de busca");
            }
        }
        return prefix + canonicalText;
    }

    String fingerprint(String canonicalText) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(apply(canonicalText).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 não está disponível", exception);
        }
    }
}
