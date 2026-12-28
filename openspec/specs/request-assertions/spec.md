# request-assertions Specification

## Purpose
Define os asserts de status que o plugin pode incluir nas requisições geradas para que a coleção sirva como teste de fumaça da API.

## Requirements

### Requirement: Status assertions are opt-in

The system SHALL provide a setting to generate assertions, defaulting to off. When off, generated requests SHALL be identical to the output without this feature.

#### Scenario: Default off

- **WHEN** the setting is not changed
- **THEN** no request contains an `assert` block

### Requirement: Expected status is asserted

When the setting is on, each request SHALL contain an `assert` block with `res.status: eq <code>`. The code SHALL be the handler's `@ResponseStatus` value when present, else 201 for POST and 200 for other methods.

#### Scenario: POST default

- **WHEN** the setting is on and the endpoint is a POST without `@ResponseStatus`
- **THEN** the request asserts `res.status: eq 201`

#### Scenario: GET default

- **WHEN** the setting is on and the endpoint is a GET
- **THEN** the request asserts `res.status: eq 200`

#### Scenario: Declared response status

- **WHEN** a DELETE handler is annotated `@ResponseStatus(HttpStatus.NO_CONTENT)`
- **THEN** the request asserts `res.status: eq 204`

#### Scenario: Add-only keeps edited files

- **WHEN** a request file already exists and the mode is Add-only
- **THEN** the file is not rewritten
