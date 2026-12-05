package br.edu.unitins.tcc.golden;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Goldens de caracterização do núcleo gerador. Os arquivos são gravados uma única vez
 * (com {@code -Dgolden.record=true} e somente quando ainda não existem) e, depois, comparados
 * byte a byte, em UTF-8, sem normalizar quebras de linha. Um golden divergente indica código
 * errado: nunca regenere o arquivo.
 */
public final class Golden {

    static final Path DIRECTORY = Path.of("src", "test", "resources", "golden");

    private Golden() {
    }

    public static void assertMatches(String name, String actual) {
        assertMatches(name, actual.getBytes(StandardCharsets.UTF_8));
    }

    public static void assertMatches(String name, byte[] actual) {
        Path file = DIRECTORY.resolve(name);
        try {
            if (!Files.exists(file)) {
                if (!Boolean.getBoolean("golden.record")) {
                    fail("Golden ausente: " + file + " (grave uma única vez com -Dgolden.record=true)");
                }
                Files.createDirectories(DIRECTORY);
                Files.write(file, actual);
                return;
            }
            byte[] expected = Files.readAllBytes(file);
            assertEquals(
                    new String(expected, StandardCharsets.UTF_8),
                    new String(actual, StandardCharsets.UTF_8),
                    "Divergência no golden " + name);
            if (!java.util.Arrays.equals(expected, actual)) {
                fail("Divergência de bytes no golden " + name);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
