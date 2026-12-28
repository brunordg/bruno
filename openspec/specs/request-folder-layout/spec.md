# request-folder-layout Specification

## Purpose
Define em qual pasta de `requests/` cada request gerado é gravado para cada estratégia de pastas, mantendo o nome do arquivo estável entre estratégias.

## Requirements

### Requirement: By-tag strategy groups requests by OpenAPI tag

With the By Tag strategy, a request SHALL be written under `requests/<slug(tag)>/`, where the tag is the first `@Tag` name on the handler, else on the controller class. An endpoint without any `@Tag` SHALL be placed in the folder it would get under the By Controller strategy. The file name SHALL NOT depend on the strategy.

#### Scenario: Handler tag

- **WHEN** a handler is annotated `@Tag(name = "Pedidos")`
- **THEN** its file is written under `requests/pedidos/`

#### Scenario: Class tag

- **WHEN** only the controller class has `@Tag(name = "Clientes")`
- **THEN** all its handlers are written under `requests/clientes/`

#### Scenario: Handler tag overrides class tag

- **WHEN** the class has `@Tag(name = "A")` and a handler has `@Tag(name = "B")`
- **THEN** that handler's file is under `requests/b/`

#### Scenario: No tag

- **WHEN** neither handler nor class has `@Tag`
- **THEN** the file is placed as under By Controller

#### Scenario: Stable file name

- **WHEN** the same endpoint is generated with By Tag and with By Controller
- **THEN** the file name is identical and only the folder differs
