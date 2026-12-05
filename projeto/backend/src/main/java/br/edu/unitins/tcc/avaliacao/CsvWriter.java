package br.edu.unitins.tcc.avaliacao;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * CSV UTF-8 (RFC 4180, CRLF) com nulos explícitos ({@code NA}) e proteção contra fórmula de
 * planilha: células iniciadas por {@code =}, {@code +}, {@code -}, {@code @}, tab ou CR recebem
 * o prefixo {@code '}.
 */
public final class CsvWriter {

    private static final String NULL = "NA";
    private final StringBuilder output = new StringBuilder();
    private final int columns;

    public CsvWriter(List<String> header) {
        this.columns = header.size();
        append(List.copyOf(header));
    }

    public void row(List<?> values) {
        if (values.size() != columns) {
            throw new IllegalArgumentException("Linha com quantidade de colunas diferente do cabeçalho");
        }
        append(values);
    }

    private void append(List<?> values) {
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                output.append(',');
            }
            output.append(cell(values.get(index)));
        }
        output.append("\r\n");
    }

    private static String cell(Object value) {
        if (value == null) {
            return NULL;
        }
        String text = String.valueOf(value);
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            text = "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    public byte[] bytes() {
        return output.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return output.toString();
    }
}
