# pageable-parameters Specification

## Purpose
Define como parâmetros de paginação do Spring Data (`Pageable`) aparecem como query params nas requisições geradas, já que não têm `@RequestParam`.

## Requirements

### Requirement: Pageable expands to paging query parameters

A handler parameter of type `Pageable` SHALL produce query parameters `page`, `size` and `sort` in the generated request: `page` and `size` enabled (part of the URL), `sort` disabled. `page` SHALL use `0` and `size` SHALL use `20`, unless `@PageableDefault(size = n)` is present, in which case `size` SHALL use `n`. `sort` SHALL be generated without a value.

#### Scenario: Plain Pageable

- **WHEN** a GET handler has a `Pageable` parameter
- **THEN** the URL has `?page=0&size=20`, and `sort` is a disabled param without value

#### Scenario: PageableDefault size

- **WHEN** the parameter is annotated `@PageableDefault(size = 50)`
- **THEN** `size` is `50`

#### Scenario: Other parameters preserved

- **WHEN** the handler also has `@RequestParam String name`
- **THEN** the request has `name` and the paging params

#### Scenario: Handler without Pageable

- **WHEN** no parameter is a `Pageable`
- **THEN** no paging params are added
