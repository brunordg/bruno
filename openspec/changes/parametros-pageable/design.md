# Design

## Context

`extractParams(annotationFqn, kind)` só considera parâmetros com a anotação dada. `ExampleValues` já devolve `0` para `page` e `20` para `size`.

## Goals / Non-Goals

**Goals:** expandir `Pageable` reutilizando `RequestParameter`. **Non-Goals:** `Sort` solto; dependência do Spring Data.

## Decisions

- Comparar o tipo pelo FQN `org.springframework.data.domain.Pageable`; sem dependência de compilação. Os testes usam um stub no fixture (como os jars já anexados).
- Gerar `RequestParameter(name, QUERY, type, ...)` em `queryParams`, para o writer não mudar: `page` e `size` com `required = true` (vão na URL) e `sort` com `required = false` e valor vazio (sai `~sort:`).
- `@PageableDefault.size` lido como texto numérico; inválido ignora e usa 20.

## Risks / Trade-offs

- [Prefixo de qualifier `@Qualifier("a")`] → ignorado; aceitável.
- [Como o writer trata opcionais] → conferir no código e ajustar o design se `sort` não puder ficar sem valor.
