-- Baseline consolidada da V5 (ADR-009). Substitui V1..V13 do instrumento anterior;
-- o banco local deve ser recriado (volume do Compose apagado) para aplicá-la.

CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE alert (
    id uuid PRIMARY KEY,
    external_id varchar(255) NOT NULL UNIQUE,
    origin varchar(16) NOT NULL CHECK (origin IN ('WAZUH', 'CORPUS')),
    scenario_id varchar(64) UNIQUE,
    content_sha256 char(64) NOT NULL,
    rule_id varchar(128) NOT NULL,
    level integer NOT NULL CHECK (level >= 0),
    description text NOT NULL,
    agent_id varchar(32),
    occurred_at timestamptz NOT NULL,
    received_at timestamptz NOT NULL,
    payload jsonb NOT NULL,
    -- Texto original do _source (corpus) ou do payload recebido (polling); fonte do prompt na geração.
    payload_raw text NOT NULL,
    state varchar(32) NOT NULL CHECK (state IN ('RECEBIDO', 'PROCESSANDO', 'PROCESSADO', 'ERRO')),
    CHECK (origin = 'CORPUS' OR scenario_id IS NULL)
);

CREATE TABLE alert_poll_cursor (
    id smallint PRIMARY KEY CHECK (id = 1),
    cursor_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);

INSERT INTO alert_poll_cursor (id, cursor_at, updated_at)
VALUES (1, '1970-01-01T00:00:00Z', CURRENT_TIMESTAMP);

CREATE TABLE catalog_action (
    id uuid PRIMARY KEY,
    slug varchar(100) NOT NULL UNIQUE,
    name varchar(150) NOT NULL,
    description text NOT NULL,
    strategy varchar(40) NOT NULL CHECK (strategy IN ('WAZUH_ACTIVE_RESPONSE', 'WAZUH_API', 'NOTIFICACAO')),
    execution_config jsonb NOT NULL,
    parameter_schema jsonb NOT NULL,
    risk_level varchar(10) NOT NULL CHECK (risk_level IN ('BAIXO', 'MEDIO', 'ALTO')),
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);

CREATE TABLE recommendation (
    id uuid PRIMARY KEY,
    alert_id uuid NOT NULL REFERENCES alert(id),
    run_label varchar(64) NOT NULL,
    seed bigint NOT NULL,
    state varchar(32) NOT NULL CHECK (state IN ('GERANDO', 'AGUARDANDO', 'INFORMATIVO', 'ERRO_GERACAO')),
    type varchar(32) CHECK (type IN ('COM_ACAO', 'COM_NOTIFICACAO', 'INFORMATIVO')),
    classification varchar(100),
    summary text,
    rationale text,
    action_slug varchar(100) REFERENCES catalog_action(slug),
    parameters jsonb,
    historical_case_ids jsonb,
    raw_response text,
    llm_model varchar(150),
    prompt_version varchar(100),
    prompt_text text,
    prompt_sha256 char(64),
    model_options jsonb,
    retrieved_context jsonb,
    error_code varchar(100),
    config_fingerprint char(64),
    historical_version varchar(64),
    historical_sha256 char(64),
    created_at timestamptz NOT NULL,
    finished_at timestamptz,
    UNIQUE (alert_id, run_label)
);

CREATE INDEX idx_recommendation_run_label ON recommendation(run_label);

CREATE TABLE decision (
    id uuid PRIMARY KEY,
    recommendation_id uuid NOT NULL UNIQUE REFERENCES recommendation(id),
    outcome varchar(20) NOT NULL CHECK (outcome IN ('APROVADA', 'REJEITADA')),
    justification text,
    simulated_call jsonb,
    operator varchar(64) NOT NULL,
    created_at timestamptz NOT NULL,
    CHECK (outcome <> 'REJEITADA' OR length(trim(coalesce(justification, ''))) > 0)
);

CREATE TABLE historical_import (
    version varchar(64) PRIMARY KEY,
    file_sha256 char(64) NOT NULL,
    embedding_model varchar(120) NOT NULL,
    input_version integer NOT NULL,
    imported_at timestamptz NOT NULL,
    active boolean NOT NULL
);

CREATE UNIQUE INDEX uq_historical_import_active ON historical_import(active) WHERE active;

CREATE TABLE historical_case (
    id uuid NOT NULL,
    import_version varchar(64) NOT NULL REFERENCES historical_import(version),
    rule_id varchar(128) NOT NULL,
    level integer NOT NULL CHECK (level >= 0),
    description text NOT NULL,
    agent_id varchar(32),
    payload jsonb NOT NULL,
    factual_summary text NOT NULL,
    previous_action varchar(100),
    previous_decision varchar(20) CHECK (previous_decision IN ('APROVADA', 'REJEITADA')),
    occurred_at timestamptz NOT NULL,
    canonical_sha256 char(64) NOT NULL,
    embedding vector(768) NOT NULL,
    input_version integer NOT NULL,
    model_name varchar(120) NOT NULL,
    PRIMARY KEY (import_version, id)
);

CREATE INDEX historical_case_cosine_idx
    ON historical_case USING hnsw (embedding vector_cosine_ops);

CREATE TABLE corpus_import (
    id uuid PRIMARY KEY,
    file_sha256 char(64) NOT NULL,
    imported_at timestamptz NOT NULL,
    alert_count integer NOT NULL CHECK (alert_count >= 0)
);

-- Reaberturas de rodada: falhas sem saída do modelo apagadas para serem regeradas.
CREATE TABLE run_reopening (
    id uuid PRIMARY KEY,
    run_label varchar(64) NOT NULL,
    quantity integer NOT NULL CHECK (quantity >= 0),
    recommendation_ids jsonb NOT NULL,
    reopened_at timestamptz NOT NULL
);
