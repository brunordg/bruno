# Design

## Context

`BrunoWriter.requestFolder` decide a pasta por `FolderStrategy` (FLAT, BY_CONTROLLER, BY_URL_PATH); `Endpoint` já carrega `controllerName`. A estratégia chega ao writer como parâmetro explícito.

## Goals / Non-Goals

**Goals:** nova estratégia com o mesmo caminho de código das existentes. **Non-Goals:** Swagger v2; várias tags; mudar o padrão (`BY_URL_PATH`).

## Decisions

- Campo `Endpoint.tag: String? = null`, preenchido no scanner (método > classe), assim o writer não conhece PSI.
- Fallback para a pasta do controller em vez de `root`, para que projetos parcialmente anotados não percam o agrupamento.
- Só se acrescenta o valor ao enum; nada é renomeado (`BrunoGeneratorState` é persistido).

## Risks / Trade-offs

- [Tags com mesmo slug de controllers] → as pastas se misturam; aceitável, é o que o usuário declarou.
- [Mudar a estratégia reorganiza pastas na regeneração] → comportamento já documentado.
