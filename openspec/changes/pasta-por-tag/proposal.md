# Proposal

## Why

Projetos documentados com springdoc usam `@Tag` para agrupar a API por domínio, que muitas vezes difere da classe controller. Hoje as pastas só podem ser por caminho, por controller ou planas, então a coleção não reflete o agrupamento que a equipe já definiu.

## What Changes

- Nova estratégia de pastas `BY_TAG`: a pasta é o `name` do `@Tag` do handler, ou, se faltar, o da classe; sem `@Tag`, cai na pasta do controller.
- Acrescentar o valor ao enum `FolderStrategy`, ao segmented control do diálogo e à tela de configurações, com texto no bundle.
- Sem renomear nada: o enum persistido só ganha um valor novo; valores antigos continuam válidos.
- Fora de escopo: Swagger v2 (`@Api`) e múltiplas tags por endpoint (usa a primeira).

## Capabilities

### New Capabilities
- `request-folder-layout`: onde cada request é gravado dentro de `requests/` conforme a estratégia de pastas escolhida.

### Modified Capabilities

## Impact

- `settings/BrunoGeneratorState` (enum), `model/Endpoint` (campo `tag`), `scanner/ControllerScanner`, `writer/BrunoWriter` (`requestFolder`), `ui/EndpointSelectionDialog`, `settings/BrunoGeneratorConfigurable`, `MyMessageBundle.properties`.
- Contratos: nome de arquivo (`slug`) inalterado; só a pasta muda, como já avisa o AGENTS.md. Estado persistido: valores existentes intactos.
