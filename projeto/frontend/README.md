# Frontend do instrumento

Interface Angular do instrumento local da V5: consulta de alertas e recomendações por rodada, decisão humana com prévia simulada (nada é executado) e a área de avaliação das recomendações da campanha. O backend é a autoridade sobre catálogo, validação e persistência.

O contrato visual e de interação está em [`DESIGN.md`](DESIGN.md). Toda alteração de interface deve preservar seus tokens, responsividade, estados e regras de acessibilidade.

## Pré-requisitos

- Node.js 24 LTS e npm 12;
- dependências instaladas com Socket Firewall quando houver download:

```powershell
sfw npm --prefix projeto/frontend ci
```

Não use `npm` ou `npx` diretamente para instalar, atualizar ou baixar pacotes.

## Comandos

Após a instalação, estes comandos usam somente dependências locais:

```powershell
# Servidor Angular em http://localhost:4200, com proxy de /api para http://127.0.0.1:8080
npm.cmd --prefix projeto/frontend start

# Suíte unitária sem watch
npm.cmd --prefix projeto/frontend test -- --watch=false

# Build de produção em projeto/frontend/dist/frontend/browser
npm.cmd --prefix projeto/frontend run build
```

O fluxo integrado em contêineres usa `projeto\dev.cmd`: o Nginx serve o build e encaminha `/api/` ao backend na mesma origem.

## Fluxo disponível

- `/alertas`: lista paginada com filtros de estado e origem (`WAZUH` ou `CORPUS`), preservados na URL;
- `/alertas/:id`: dados do alerta, seletor de rodada, recomendação, contexto histórico recuperado, resposta bruta expansível e, para recomendações acionáveis da rodada `ao-vivo`, o formulário de decisão;
- `/avaliacao`: área de julgamento das recomendações da campanha.

Não há login nem perfis: o app é local (`127.0.0.1`) e o operador é sempre `pesquisador`.

## Decisão e segurança

- A aprovação exige confirmação explícita; a rejeição exige justificativa.
- A aprovação não executa nada: o backend devolve a **prévia da chamada**, exibida com o rótulo "Prévia da chamada — não executada".
- Recomendações das rodadas da campanha (`principal-*`, `suplementar-*`) não são decididas; são julgadas na área de avaliação.
- Toda mutação envia `X-TCC-Client: web` (interceptor `clientHeaderInterceptor`); o navegador envia `Origin`, que o backend confere contra a lista permitida.
- Conteúdo externo (payload do alerta, resposta do modelo) é sempre renderizado como texto.

O bundle não contém senha, chave nem configuração secreta. O Nginx expõe `/health` apenas para o healthcheck do contêiner.
