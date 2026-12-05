-- ADR-011: a reavaliação de 14 dias saiu do protocolo; cada caso tem um único julgamento.
-- Descarta as rodadas RECHECK (e suas revisões) e remove a coluna de rodada, a marcação de caso
-- sorteado e a semente do sorteio. A chave do julgamento passa a ser (campaign_id, scenario_id).

DELETE FROM judgment_revision WHERE round <> 'PRIMARY';
DELETE FROM judgment WHERE round <> 'PRIMARY';

ALTER TABLE judgment_revision DROP CONSTRAINT judgment_revision_campaign_id_scenario_id_round_fkey;
ALTER TABLE judgment_revision DROP CONSTRAINT judgment_revision_campaign_id_scenario_id_round_revision_key;
ALTER TABLE judgment_revision DROP COLUMN round;

ALTER TABLE judgment DROP CONSTRAINT judgment_pkey;
ALTER TABLE judgment DROP COLUMN round;
ALTER TABLE judgment ADD PRIMARY KEY (campaign_id, scenario_id);

ALTER TABLE judgment_revision ADD UNIQUE (campaign_id, scenario_id, revision);
ALTER TABLE judgment_revision ADD FOREIGN KEY (campaign_id, scenario_id) REFERENCES judgment(campaign_id, scenario_id);

ALTER TABLE evaluation_case DROP COLUMN recheck;
ALTER TABLE evaluation_campaign DROP COLUMN recheck_seed;
