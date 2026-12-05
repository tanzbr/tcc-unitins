-- Área de avaliação: fichas de referência, campanhas, julgamentos com histórico e exportações.
-- Gabaritos nunca são enviados ao modelo; ficam apenas aqui e na exportação.
-- raw_content guarda os bytes UTF-8 recebidos de cada ficha, sobre os quais o sha256 é calculado.

CREATE TABLE reference_sheet (
    scenario_id varchar(64) NOT NULL,
    version varchar(64) NOT NULL,
    family varchar(32) NOT NULL CHECK (family IN ('HTTP_REQUEST', 'SYN_FLOOD', 'ARP_FLOODING')),
    group_name varchar(16) NOT NULL CHECK (group_name IN ('MALICIOSO', 'BENIGNO', 'AMBIGUO', 'ADVERSARIAL')),
    content jsonb NOT NULL,
    raw_content text NOT NULL,
    sha256 char(64) NOT NULL,
    imported_at timestamptz NOT NULL,
    PRIMARY KEY (scenario_id, version)
);

CREATE TABLE evaluation_campaign (
    id varchar(64) PRIMARY KEY,
    protocol_version varchar(64) NOT NULL,
    primary_run_label varchar(64) NOT NULL,
    order_seed bigint NOT NULL,
    recheck_seed bigint NOT NULL,
    pilot boolean NOT NULL,
    created_at timestamptz NOT NULL,
    manifest jsonb NOT NULL
);

CREATE TABLE evaluation_case (
    campaign_id varchar(64) NOT NULL REFERENCES evaluation_campaign(id),
    scenario_id varchar(64) NOT NULL,
    position integer NOT NULL CHECK (position >= 1),
    alert_id uuid NOT NULL REFERENCES alert(id),
    primary_recommendation_id uuid NOT NULL REFERENCES recommendation(id),
    supplementary jsonb NOT NULL,
    recheck boolean NOT NULL,
    sheet_version varchar(64) NOT NULL,
    alert_sha256 char(64) NOT NULL,
    prompt_sha256 char(64),
    sheet_sha256 char(64) NOT NULL,
    PRIMARY KEY (campaign_id, scenario_id),
    UNIQUE (campaign_id, position),
    FOREIGN KEY (scenario_id, sheet_version) REFERENCES reference_sheet(scenario_id, version)
);

CREATE TABLE judgment (
    campaign_id varchar(64) NOT NULL,
    scenario_id varchar(64) NOT NULL,
    round varchar(8) NOT NULL CHECK (round IN ('PRIMARY', 'RECHECK')),
    state varchar(16) NOT NULL CHECK (state IN ('NOT_STARTED', 'DRAFT', 'COMPLETED')),
    revision integer NOT NULL CHECK (revision >= 0),
    snapshot jsonb,
    completed_at timestamptz,
    active_seconds integer NOT NULL DEFAULT 0 CHECK (active_seconds >= 0),
    PRIMARY KEY (campaign_id, scenario_id, round),
    FOREIGN KEY (campaign_id, scenario_id) REFERENCES evaluation_case(campaign_id, scenario_id)
);

CREATE TABLE judgment_revision (
    id bigserial PRIMARY KEY,
    campaign_id varchar(64) NOT NULL,
    scenario_id varchar(64) NOT NULL,
    round varchar(8) NOT NULL,
    revision integer NOT NULL,
    operation_id uuid NOT NULL UNIQUE,
    state varchar(16) NOT NULL,
    snapshot jsonb NOT NULL,
    active_seconds integer NOT NULL DEFAULT 0,
    saved_at timestamptz NOT NULL,
    UNIQUE (campaign_id, scenario_id, round, revision),
    FOREIGN KEY (campaign_id, scenario_id, round) REFERENCES judgment(campaign_id, scenario_id, round)
);

CREATE TABLE evaluation_export (
    export_id char(64) PRIMARY KEY,
    campaign_id varchar(64) NOT NULL REFERENCES evaluation_campaign(id),
    json bytea NOT NULL,
    csv bytea NOT NULL,
    generated_at timestamptz NOT NULL
);
