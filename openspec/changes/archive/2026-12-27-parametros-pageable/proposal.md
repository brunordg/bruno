# Proposal

## Why

Endpoints Spring Data costumam receber `Pageable` (sem `@RequestParam`) e o scanner só enxerga parâmetros anotados. A requisição gerada sai sem `page`, `size` e `sort`, e o usuário precisa adicioná-los à mão em toda listagem paginada.

## What Changes

- Parâmetro do tipo `org.springframework.data.domain.Pageable` (ou `PageRequest`) vira três query params: `page` e `size` habilitados, `sort` desabilitado.
- Os valores seguem a regra existente de paginação (`page=0`, `size=20`); `sort` vem vazio/desabilitado.
- `@PageableDefault(size = n)` ajusta o `size` de exemplo.
- Fora de escopo: `Sort` isolado, `Specification`, e `Page<T>` como resposta.

## Capabilities

### New Capabilities
- `pageable-parameters`: expansão de `Pageable` em query params da requisição gerada.

### Modified Capabilities

## Impact

- `scanner/ControllerScanner` (`extractParams`), testes do scanner e golden. O `ExampleValues` já cobre `page`/`size`.
- Contratos: nenhum; só endpoints com `Pageable` ganham query params. O Spring Data não é dependência do plugin: tipo resolvido por nome qualificado.
