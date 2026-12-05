# Instrumento de avaliação de recomendações para alertas do Wazuh

Trabalho de Conclusão de Curso de **Cauã Melo Fernandes**, do curso de Sistemas de Informação da **Universidade Estadual do Tocantins (UNITINS)**, com orientação do **Prof. Dr. Douglas Chagas da Silva**.

## Sobre o trabalho

O TCC avalia a qualidade das recomendações geradas por um modelo de linguagem local no apoio à triagem de alertas de segurança do Wazuh. O estudo considera 33 cenários controlados de HTTP, SYN e ARP, com respostas esperadas e critérios explícitos de avaliação.

Este repositório reúne o instrumento desenvolvido para a pesquisa e dados de exemplo. O aplicativo recebe os alertas, recupera casos históricos semelhantes, gera recomendações e permite registrar o julgamento e exportar os dados. A pesquisa tem dois ciclos de avaliação e uma comparação complementar com um modelo hospedado.

**As ações são apenas simuladas.** A aprovação humana registra uma prévia da chamada, sem enviá-la ao Wazuh. O aplicativo é local, sem login, e deve permanecer acessível somente em `127.0.0.1`.

## Organização

| Pasta | Conteúdo |
| --- | --- |
| [`projeto/backend`](projeto/backend/README.md) | API, geração, validação, persistência e testes |
| [`projeto/frontend`](projeto/frontend/README.md) | Interface de consulta, decisão e avaliação |
| [`projeto/infra`](projeto/infra/README.md) | Infraestrutura local de PostgreSQL e Ollama |
| [`projeto/evaluation`](projeto/evaluation/README.md) | Exemplo de histórico e limites dos dados publicados |

## Tecnologias

- Java 25 e Quarkus, com backend em monólito modular.
- Angular e Angular Material.
- PostgreSQL com pgvector para busca por similaridade.
- Ollama com `mistral:7b-instruct-v0.3-q4_K_M` e `nomic-embed-text:v1.5`.
- Wazuh Indexer para leitura opcional de alertas.

As versões e os parâmetros do gerador estão no código, nos arquivos de dependências e nos manifestos `frozen-runtime*.properties`. Os testes golden preservam os contratos do gerador.

## Executar localmente

Requer Windows/PowerShell para os launchers, JDK 25, Node.js 24, npm e Docker com Compose. O Compose do Ollama solicita GPU compatível com o Docker (`gpus: all`). Os modelos precisam ser baixados e demandam espaço e memória disponíveis.

Na raiz do repositório:

```powershell
Copy-Item projeto/.env.example projeto/.env
sfw npm --prefix projeto/frontend ci
```

Use o Socket Firewall (`sfw`) para a instalação das dependências Node.js. Edite `projeto/.env` e substitua `POSTGRES_PASSWORD` por uma senha local própria. O polling do Wazuh vem desativado; mantenha-o assim para iniciar sem um laboratório externo.

Inicie a infraestrutura e baixe os modelos:

```powershell
docker compose --env-file projeto/.env -f projeto/compose.infrastructure.yaml up -d
docker compose --env-file projeto/.env -f projeto/compose.infrastructure.yaml exec ollama ollama pull mistral:7b-instruct-v0.3-q4_K_M
docker compose --env-file projeto/.env -f projeto/compose.infrastructure.yaml exec ollama ollama pull nomic-embed-text:v1.5
.\projeto\dev.cmd
```

- Interface: <http://127.0.0.1:14200>
- Saúde da API: <http://127.0.0.1:18080/q/health>

A configuração padrão corresponde ao ciclo 1. Para o ciclo 2, defina `TCC_LLM_PROMPT_VERSION=recommendation-v6` e `OLLAMA_CONTEXT_LENGTH=8192` em `projeto/.env` antes de subir os serviços. Gerar recomendações exige importar histórico e alertas próprios nos formatos descritos na documentação de avaliação.

## Testes

Os testes do backend usam banco efêmero em Docker e um stub do Ollama:

```powershell
.\projeto\test.cmd
.\projeto\test.cmd "-Dtest=GeneratorGoldenTest"
npm.cmd --prefix projeto/frontend test -- --watch=false
```

## Escopo desta versão pública

Esta é uma cópia selecionada do instrumento, sem o histórico Git original. Inclui código, testes, configurações de exemplo e dados ilustrativos. O texto acadêmico, a bibliografia e as figuras da monografia não fazem parte deste repositório. Também foram excluídos credenciais, arquivos locais, registros internos, capturas de alertas, exportações das campanhas, julgamentos individuais, máquinas virtuais e scripts operacionais do laboratório.

Esta distribuição **não contém os dados brutos necessários para repetir integralmente a campanha**. O exemplo de histórico serve apenas para demonstrar o formato. As referências a ADRs nos comentários do código identificam decisões do desenvolvimento; o cofre interno não faz parte desta distribuição.

Não utilize este instrumento experimental como mecanismo autônomo de resposta a incidentes. Ao usar o provedor hospedado opcional, o conteúdo enviado ao modelo sai do ambiente local.
