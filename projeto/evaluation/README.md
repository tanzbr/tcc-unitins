# Dados de avaliação

Esta pasta contém dados de exemplo para experimentar com o instrumento. Os dados brutos de laboratório, as campanhas exportadas e os julgamentos individuais foram omitidos desta distribuição. Portanto, ela permite estudar o instrumento, mas não reproduzir integralmente os resultados da pesquisa. O texto acadêmico não faz parte deste repositório.

## Histórico de exemplo

[`historico/historico-exemplo.json`](historico/historico-exemplo.json) demonstra o formato de importação. É um exemplo de laboratório, sem valor de evidência da campanha. Os testes automatizados usam fixtures próprias em `backend/src/test/resources`.

Para experimentar com seus próprios dados, envie JSON aos endpoints do backend. Todas as mutações exigem os cabeçalhos `X-TCC-Client: web` e `Origin: http://127.0.0.1:14200`.

| Endpoint | Corpo da requisição |
| --- | --- |
| `POST /api/historico/importacao` | Histórico no formato do exemplo |
| `POST /api/corpus/importacao` | Lote de alertas no formato descrito abaixo |
| `POST /api/rodadas` | `{"runLabel":"principal-42"}` |

Formato mínimo de lote de alertas para experimentação (identificadores e dados ilustrativos):

```json
{
  "alerts": [
    {
      "scenarioId": "EXEMPLO-01",
      "source": {
        "id": "exemplo-alerta-01",
        "timestamp": "2026-01-01T00:00:00Z",
        "agent": {"id": "001", "name": "agente-exemplo"},
        "rule": {"id": "100001", "level": 5, "description": "Evento de teste"}
      }
    }
  ]
}
```

A geração requer os dois modelos disponíveis no Ollama e histórico ativo. O rótulo da rodada deve corresponder à semente configurada. Campanhas oficiais exigem os 33 casos e as rodadas suplementares; um lote de exemplo não atende a esses requisitos.
