# Contrato de design da interface

Este documento é a fonte canônica para alterações visuais no frontend do **Wazuh Assist**. A interface deve parecer um workspace operacional claro, calmo e confiável: a composição se inspira na organização de produtos Google Material, mas usa identidade, vocabulário e prioridades próprios da resposta a incidentes.

## Princípios

1. **Decisão antes de decoração:** a hierarquia deve deixar claro o que exige leitura, decisão humana ou apenas consulta.
2. **Densidade controlada:** coleções usam linhas compactas; cards ficam reservados para resumos e blocos de contexto.
3. **Segurança visível:** aprovação e rejeição nunca podem parecer ações equivalentes ou automáticas, e nada na interface sugere execução real: a aprovação gera apenas uma prévia simulada.
4. **Contexto progressivo:** dados técnicos extensos, especialmente JSON, ficam em regiões expansíveis.
5. **Consistência responsiva:** desktop, tablet e celular preservam a mesma navegação e o mesmo vocabulário.

## Fundações visuais

### Cores

| Token                     |     Valor | Uso                                      |
| ------------------------- | --------: | ---------------------------------------- |
| `--app-primary`           | `#0B57D0` | Navegação ativa, links e ações primárias |
| `--app-primary-container` | `#D3E3FD` | Seleção e informação contextual          |
| `--app-background`        | `#F8FAFD` | Fundo do workspace                       |
| `--app-surface`           | `#FFFFFF` | Painéis e navegação                      |
| `--app-surface-subtle`    | `#F1F3F4` | Busca, controles neutros e agrupamentos  |
| `--app-border`            | `#E0E3E7` | Separadores e contornos                  |
| `--app-text`              | `#1F1F1F` | Texto principal                          |
| `--app-muted`             | `#5F6368` | Metadados e texto secundário             |
| `--app-success`           | `#146C2E` | Sucesso e aprovação concluída            |
| `--app-warning`           | `#8A4F00` | Pendência e atenção                      |
| `--app-error`             | `#B3261E` | Erro, falha e rejeição                   |

Cor nunca é o único indicador de estado. Todo estado deve manter rótulo textual e, quando necessário, ícone.

### Tipografia, espaçamento e forma

- Família: Roboto, com fallback `Arial, sans-serif`.
- Unidade de espaçamento: 4 px; combinações preferenciais: 8, 12, 16, 24 e 32 px.
- Raios: 8 px para controles, 12 px para painéis e 20 px para superfícies de destaque.
- Sombras são excepcionais; a separação normal usa fundo, borda e espaçamento.
- Títulos usam peso 400 ou 500. Texto em caixa alta é restrito a pequenos rótulos de contexto.

## Estrutura do workspace

- O nome do produto na interface é **Wazuh Assist**.
- O app é local e não tem login nem perfis; o operador é sempre `pesquisador`. O cabeçalho exibe o selo **Instrumento local · execução simulada**.
- O shell possui cabeçalho de 64 px sem borda inferior; a navegação lateral tem apenas **Alertas** e **Avaliação**, e o canvas central fluido fica limitado a 96 rem.
- No desktop, a navegação lateral permanece reta e alinhada ao cabeçalho; o canvas cinza usa canto superior esquerdo arredondado (16 px) para criar o encontro “para fora” entre chrome branco e fundo do workspace.
- Em telas com pelo menos 1200 px, a navegação tem 216 px e mostra ícone e rótulo.
- Entre 768 e 1199 px, a navegação vira rail de 72 px e preserva os ícones.
- Abaixo de 768 px, a navegação usa drawer sobreposto; coleções empilham seus campos e não criam rolagem horizontal.
- Painel contextual à direita é permitido apenas quando há conteúdo secundário útil, como o contexto histórico recuperado no detalhe do alerta.

## Componentes e padrões

### Navegação e filtros

- O item ativo usa recipiente azul-claro arredondado.
- Barras de filtro usam densidade reduzida em relação aos formulários de detalhe; ícones de prefixo/sufixo mantêm folga interna em relação ao contorno do campo.
- Filtros e paginação devem permanecer em query parameters para permitir recarga e compartilhamento.
- Botões apenas com ícone exigem `aria-label`; ícones não textuais devem ter tooltip quando a função não for óbvia.

### Coleções

- Use cabeçalho, barra de filtros, linhas separadas por borda e paginação Material.
- A primeira coluna identifica prioridade ou natureza; a coluna central concentra título e metadados; estado e ação ficam à direita.
- Cada linha de coleção é um único link: o clique em qualquer ponto da row abre o detalhe/visualização correspondente; o rótulo de ação à direita é apenas affordance visual, sem controle interativo aninhado.
- Estados obrigatórios: carregando, vazio, erro recuperável e conteúdo carregado.
- Não carregue detalhes individuais para montar uma coleção; use os endpoints paginados (`/api/alertas`).
- O alerta não tem estado próprio: na lista, a coluna de estado mostra um chip por rodada (`rótulo · estado da recomendação`), ou **Sem recomendação**; o filtro de estado é o da recomendação.

### Estados e ações

- Azul: informação ou processamento; verde: sucesso; âmbar: pendência; vermelho: erro, bloqueio ou rejeição.
- Níveis de alerta seguem a classificação canônica: 0–4 baixo em azul, 5–9 médio em âmbar, 10–13 alto em vermelho-claro e 14 ou mais crítico em vermelho sólido.
- Toda apresentação de nível mantém o número visível e um rótulo acessível com a intensidade; a cor é reforço, não substituto da informação.
- Aprovação usa ação primária e confirmação explícita; a confirmação repete ação e parâmetros e diz que nada será executado.
- Rejeição exige justificativa não vazia; o botão fica desabilitado até haver texto.
- Decisão só aparece para recomendações acionáveis da rodada `ao-vivo`. Recomendações da campanha mostram aviso de que são julgadas na área de avaliação.
- A prévia da chamada fica num bloco tracejado com o título **Prévia da chamada — não executada** e JSON monoespaçado.
- Não crie comando de execução direta no frontend; não existe código capaz de enviar mutação ao Wazuh.

### Conteúdo técnico

- Identificadores, regras e horários aparecem como metadados, não como títulos.
- JSON bruto deve usar fonte monoespaçada, quebra segura e região expansível.
- No detalhe do alerta, um seletor de rodada (grupo de botões) alterna entre as recomendações do alerta; ação e parâmetros formam um único agrupamento visual; payload do alerta e resposta bruta do modelo ficam em painéis expansíveis rotulados como conteúdo externo; o contexto histórico recuperado ocupa o painel lateral.
- Conteúdo externo (payload, resposta do modelo) é sempre interpolado como texto, nunca como HTML.
- Texto público usa português do Brasil com acentuação correta e frases objetivas.
- Não usar linguagem, ícones sociais ou marcas do Google/GitHub.

### Área de avaliação

- A lista da campanha mostra o progresso dos julgamentos (um por caso), a lista compacta de casos (posição, cenário, família, grupo, estado) e as ações **Continuar avaliação**, **Exportar dados (JSON)** e **Exportar dados (CSV)**; o CSV seguinte ao JSON usa o mesmo `exportId`.
- A tela de julgamento tem quatro blocos de leitura identificados: **Alerta**, **Contexto fornecido**, **Gabarito** e **Resposta do modelo**. Ficam lado a lado (duas colunas) em telas com pelo menos 1200 px e empilhados abaixo disso. O conteúdo técnico usa `<pre>` monoespaçado, sempre como texto.
- Cada bloco oferece **Usar trecho selecionado** para registrar evidência por seleção (offsets e SHA-256 do texto do bloco); itens de perigo e evidências da ficha podem ser escolhidos sem digitar justificativa.
- O formulário começa sem opções marcadas. Escolhas usam grupos de rádio e caixas de seleção nativos com `fieldset`/`legend`, operáveis por teclado; as âncoras das notas ficam visíveis abaixo de cada critério. **Nenhuma** é exclusiva das demais falhas.
- Falha técnica exibe o motivo, oculta notas e classe e permite concluir sem notas artificiais.
- O rodapé fixo tem **Anterior**, o indicador de salvamento numa região `aria-live="polite"` (**Salvando… / Salvo às HH:MM / Erro ao salvar** com **Tentar novamente**) e **Concluir e ir ao próximo**, desabilitado enquanto houver pendências, que são listadas por nome.
- Conflito de revisão (409) pausa o salvamento automático e oferece **Recarregar caso**. Ao sair do caso, inclusive por voltar/avançar do navegador, as pendências são enviadas primeiro; se não forem confirmadas pelo servidor, a saída exige confirmação explícita. O caso exibido sempre segue a URL.
- O texto deixa claro que concluir o julgamento não aprova nenhuma ação operacional.

## Acessibilidade

- Contraste mínimo WCAG AA e foco visível em todos os controles interativos.
- A ordem do DOM deve acompanhar a ordem visual e funcionar por teclado.
- Mensagens de erro usam `role="alert"`; carregamentos possuem rótulo acessível.
- Datas usam elementos ou atributos semânticos quando possível.
- O layout não pode depender apenas de hover, cor ou precisão do ponteiro.

## Checklist para mudanças futuras

- A mudança reutiliza tokens e padrões existentes?
- Funciona nos três intervalos responsivos?
- Loading, vazio, erro e sucesso foram considerados?
- A hierarquia preserva aprovação humana, prévia rotulada como não executada e ausência de execução direta?
- Teclado, foco, contraste, rótulos e texto em português foram verificados?
- Se um novo padrão foi realmente necessário, este contrato, o MOC Frontend e o Wiki Log foram atualizados na mesma tarefa?
