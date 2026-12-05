-- Catálogo das cinco ações no estado efetivo após V4..V8 do instrumento anterior,
-- inclusive o comando corrigido de desativação de conta (disable-account0).
-- Nenhuma ação é executada: o catálogo alimenta o prompt, a validação e a prévia simulada.
INSERT INTO catalog_action (
    id, slug, name, description, strategy, execution_config,
    parameter_schema, risk_level, active, created_at, updated_at
) VALUES
(
    '2c852543-c705-48fb-83a0-0aaaf0cc09a1',
    'bloquear-ip-firewall',
    'Bloquear IP no firewall',
    'Bloqueia temporariamente um IP externo no agente selecionado.',
    'WAZUH_ACTIVE_RESPONSE',
    '{"command":"firewall-drop60","timeoutSeconds":60}'::jsonb,
    '{"type":"object","required":["ip","agentId","timeoutSeconds"],"additionalProperties":false,"properties":{"ip":{"type":"string"},"agentId":{"type":"string"},"timeoutSeconds":{"type":"integer"}}}'::jsonb,
    'ALTO', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
),
(
    'c19f7a04-825c-4b15-bb0c-41c376778a90',
    'desabilitar-conta',
    'Desabilitar conta descartável',
    'Desabilita exclusivamente a conta controlada tcc-action-test.',
    'WAZUH_ACTIVE_RESPONSE',
    '{"command":"disable-account0"}'::jsonb,
    '{"type":"object","required":["username","agentId"],"additionalProperties":false,"properties":{"username":{"type":"string"},"agentId":{"type":"string"}}}'::jsonb,
    'ALTO', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
),
(
    'fa2802b7-4a33-4070-bc97-87a4295775ce',
    'forcar-scan-integridade',
    'Forçar scan de integridade',
    'Solicita uma nova varredura FIM no agente selecionado.',
    'WAZUH_API',
    '{"operation":"syscheck"}'::jsonb,
    '{"type":"object","required":["agentId"],"additionalProperties":false,"properties":{"agentId":{"type":"string"}}}'::jsonb,
    'BAIXO', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
),
(
    'ed853fb7-2190-4fb3-b1b9-fbd74a2f2302',
    'isolar-agente-quarentena',
    'Mover agente para quarentena',
    'Move o agente para o grupo administrativo quarentena; não realiza isolamento de rede.',
    'WAZUH_API',
    '{"operation":"move-agent","targetGroup":"quarentena"}'::jsonb,
    '{"type":"object","required":["agentId","targetGroup"],"additionalProperties":false,"properties":{"agentId":{"type":"string"},"targetGroup":{"type":"string"}}}'::jsonb,
    'MEDIO', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
),
(
    '4cc0bbf6-4f47-405a-b22d-56ad8c95ffec',
    'notificar-analistas',
    'Notificar analistas',
    'Envia notificação aos destinatários configurados no servidor.',
    'NOTIFICACAO',
    '{"priority":"high"}'::jsonb,
    '{"type":"object","required":["subject","summary"],"additionalProperties":false,"properties":{"subject":{"type":"string"},"summary":{"type":"string"}}}'::jsonb,
    'MEDIO', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);
