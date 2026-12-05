-- ADR-012: metadados da resposta do provedor de chat (provider, modelo devolvido, impressão do
-- sistema, tokens, modo do schema). Recomendações anteriores ficam com NULL: todas foram geradas
-- pelo Ollama antes de existir o braço hospedado.

ALTER TABLE recommendation ADD COLUMN generation_metadata jsonb;
