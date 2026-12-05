# Backend do instrumento

Backend Quarkus do instrumento local da V5 (ADR-009). Ele recebe alertas do Wazuh (polling opcional) ou do corpus capturado, gera a recomendação com a configuração congelada, registra a decisão humana com **prévia simulada** (nada é executado), executa as rodadas da campanha e oferece a área de avaliação com exportação.

## Pré-requisitos

- JDK 25 no `PATH`;
- Docker com Compose para PostgreSQL/pgvector e Ollama;
- modelos no Ollama: `mistral:7b-instruct-v0.3-q4_K_M` e `nomic-embed-text:v1.5`.

## Configuração congelada

A configuração do gerador fica em `src/main/resources/application.properties` (`tcc.llm.*`) e é conferida no startup contra `frozen-runtime.properties` e o SHA-256 do template `prompts/recommendation-v5.txt`. **Qualquer divergência, exceto a semente, impede o startup.** O prompt do ciclo 2 (`recommendation-v6`, ADR-013) é escolhido por `TCC_LLM_PROMPT_VERSION` e conferido contra `frozen-runtime-v6.properties` (Ollama) ou `frozen-runtime-hosted-v6.properties` (OpenAI); o manifesto depende do provedor e da versão, e os do v6 só mudam `prompt.*`. A semente vem de `TCC_LLM_SEED` (padrão `42`); valores diferentes ficam registrados em log e em cada recomendação (`seed`, `model_options`, `config_fingerprint`). Desde a V6, cada recomendação grava também `generation_metadata` (provider, modelo devolvido, `system_fingerprint`, tokens de entrada, saída e raciocínio e se o schema foi imposto na decodificação), fora do parser e dos goldens.

| Variável | Uso | Padrão |
|---|---|---|
| `TCC_LLM_SEED` | Semente da rodada: 42 (principal), 43 ou 44 (suplementares) | `42` |
| `OLLAMA_BASE_URL` | Endereço do Ollama | `http://localhost:11434` |
| `TCC_LLM_PROMPT_VERSION` | Versão do prompt: `recommendation-v5` (ciclo 1) ou `recommendation-v6` (ciclo 2, ADR-013); outra versão impede o boot. No ciclo 2 o Ollama do braço local roda com `OLLAMA_CONTEXT_LENGTH=8192` (variável do contêiner do Ollama, não do backend) | `recommendation-v5` |
| `TCC_LLM_PROVIDER` | Provedor do chat: `ollama` (braço local) ou `openai` (braço hospedado, ADR-012, manifesto `frozen-runtime-hosted.properties` e `TCC_LLM_MODEL=gpt-6-luna`); o embedding é sempre do Ollama | `ollama` |
| `OPENAI_API_KEY` | Chave da API da OpenAI, lida só do ambiente no braço hospedado; nunca é gravada nem registrada | vazia |
| `TCC_LLM_HOSTED_SEND_SEED` | Envia a semente da rodada à OpenAI; congelado em `true` no manifesto hospedado (outro valor impede o boot) | `true` |
| `TCC_WAZUH_POLLING_ENABLED` | Liga o polling do Wazuh Indexer (rodada `ao-vivo`) | `false` |
| `WAZUH_INDEXER_BASE_URL`, `WAZUH_INDEXER_USERNAME`, `WAZUH_INDEXER_PASSWORD`, `WAZUH_INDEXER_VERIFY_TLS` | Leitura do Indexer; exigidos só com polling ativo | vazios |
| `TCC_WAZUH_LAB_AGENTS` | Agentes conhecidos do laboratório usados na validação de parâmetros, no lugar do antigo `GET /agents` do Wazuh Server (manager `000` e agentes `001`, `002`) | `000,001,002` |
| `TCC_ALLOWED_ORIGINS` | Origens aceitas em mutações | `localhost`/`127.0.0.1` nas portas 4200 e 8080 |
| `TCC_ALLOWED_HOSTS` | Nomes aceitos no cabeçalho `Host`, em qualquer porta; demais requisições recebem `400` (proteção contra DNS rebinding) | `127.0.0.1,localhost,::1` |

O servidor escuta somente em `127.0.0.1`. No contêiner, o Compose define `QUARKUS_HTTP_HOST=0.0.0.0` e publica a porta só em `127.0.0.1`. Toda requisição precisa de um `Host` local permitido. Mutações exigem também o cabeçalho `X-TCC-Client: web` e um `Origin` da lista permitida; não há CORS aberto. Não existe código capaz de enviar mutação ao Wazuh: só a leitura do Indexer permanece.

## Banco de dados: baseline nova

A V5 consolidou as migrations numa baseline (`V1__schema.sql`, `V2__seed_catalog.sql`, `V3__evaluation.sql`). Um banco criado pelo instrumento anterior **não é compatível**: recrie o volume local do PostgreSQL antes de subir a V5.

```powershell
# Apaga os volumes deste projeto Compose (PostgreSQL e Ollama). Os modelos do Ollama precisarão ser baixados de novo.
docker compose --env-file projeto/.env -f projeto/compose.infrastructure.yaml down -v
```

As evidências brutas de calibração não são distribuídas na versão pública.

## Execução

```powershell
Copy-Item projeto/.env.example projeto/.env   # ajuste senhas e endereços
.\projeto\dev.cmd                             # empacota backend e frontend e sobe tudo no Compose
```

O backend responde em `http://127.0.0.1:18080` e o frontend em `http://127.0.0.1:14200`. A saúde fica em `GET /q/health`. Para baixar os modelos no Ollama do Compose, veja `projeto/infra/README.md`.

Para as rodadas suplementares, reinicie só o backend com outra semente, por exemplo `TCC_LLM_SEED=43` no `projeto/.env`.

## Fluxo da campanha

Os exemplos usam o backend do Compose; todas as mutações precisam de `X-TCC-Client: web` e `Origin`.

1. **Histórico fixo:** `POST /api/historico/importacao` com dados próprios no formato do exemplo de `projeto/evaluation/historico/`. Os embeddings de documento são calculados na importação; sem Ollama, a resposta é `503` e nada é gravado.
2. **Corpus:** `POST /api/corpus/importacao` com um lote de alertas próprios (contrato em `CorpusImportService` e exemplos em `CorpusImportTest`). Cria alertas `CORPUS` sem processá-los. Os dados originais da campanha não são distribuídos; consulte `projeto/evaluation/README.md`.
3. **Rodadas:** os rótulos aceitos são só `principal-42`, `suplementar-43` e `suplementar-44` (`ao-vivo` é interno ao polling), e o sufixo precisa ser a semente efetiva. Antes de começar, `POST /api/rodadas {"runLabel":"principal-42"}` confere se o Ollama responde com os dois modelos e se há histórico ativo; senão responde `422` explicando o que falta. A rodada gera, em série, uma recomendação por alerta `CORPUS` pendente e **para na primeira falha de infraestrutura** (`LLM_UNAVAILABLE`), deixando os demais pendentes; `GET /api/rodadas/principal-42` mostra o progresso. Reenviar retoma só os pendentes. Falhas ficam como `ERRO_GERACAO` com o código, sem retry. O chat que estoura o limite congelado de 120 s grava `LLM_TIMEOUT`: é resultado do modelo, não interrompe a rodada e entra na avaliação como `TIMEOUT`. Uma geração interrompida por queda do processo vira `ERRO_GERACAO/INTERROMPIDO` no próximo startup.
   - **Reabertura:** `POST /api/rodadas/principal-42/reabertura` apaga só as falhas de infraestrutura (`INTERROMPIDO`, `LLM_UNAVAILABLE`), registra a operação em `run_reopening` e permite reenviar a rodada. Erros de formato ou do parser e `LLM_TIMEOUT` nunca são reabertos: são dados da avaliação. A reabertura é recusada com `409` se uma campanha já referenciar a rodada, e a campanha oficial recusa falhas de infraestrutura nas três rodadas.
   - Repita para `suplementar-43` e `suplementar-44`, reiniciando o backend com `TCC_LLM_SEED=43` e `44`.
4. **Gabaritos e campanha:** `POST /api/avaliacao/gabaritos/importacao` e `POST /api/avaliacao/campanhas` (contratos em `ReferenceSheetImportService` e `EvaluationResource`). A campanha oficial exige as três rodadas concluídas, sem `GERANDO`, para todos os casos; crie-a só depois de `suplementar-43` e `suplementar-44`. Gabaritos em JSON e julgamentos originais não acompanham esta cópia.
5. **Julgamento:** pela interface, em `/avaliacao`.
6. **Exportação:** `GET /api/avaliacao/campanhas/{id}/export?format=json|csv[&exportId=]`.

Alertas `WAZUH` do polling geram a rodada `ao-vivo`, a única em que a decisão humana está disponível: `POST /api/recomendacoes/{id}/decisao {"resultado":"APROVADA"|"REJEITADA","justificativa":"..."}`. A aprovação valida os parâmetros contra o catálogo e grava a prévia da chamada que seria feita; a rejeição exige justificativa. Decisões não alimentam o histórico.

## Testes

Execute a suíte pelo launcher do repositório; ele roda `clean test`, o que evita migrations antigas em `target/`:

```powershell
.\projeto\test.cmd
.\projeto\test.cmd "-Dtest=GeneratorGoldenTest"
```

Os testes usam PostgreSQL efêmero pelo Dev Services (`reuse=false`) e um stub HTTP local no lugar do Ollama. `GeneratorGoldenTest` compara byte a byte o prompt, os corpos de `/api/chat` e `/api/embed` e o resultado do parser com os goldens de `src/test/resources/golden/`, gravados antes da simplificação. O prompt v6 tem goldens próprios, com sufixo `-v6` (prompt, SHA-256, corpo de `/api/chat` e resultado do adaptador), gravados nas mesmas seis entradas. **Esses arquivos nunca são regenerados:** se divergirem, o código está errado.

Após uma interrupção abrupta, inspecione resíduos antes de removê-los:

```powershell
.\projeto\cleanup-test-containers.ps1
.\projeto\cleanup-test-containers.ps1 -Remove
```

O smoke com Ollama real é opcional:

```powershell
$env:TCC_RUN_OLLAMA_SMOKE='true'
.\projeto\test.cmd "-Dtest=OllamaSmokeTest"
Remove-Item Env:TCC_RUN_OLLAMA_SMOKE
```
