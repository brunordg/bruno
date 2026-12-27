# Design

## Context

`BrunoWriter.requestContent` monta o `.bru` em blocos; `BrunoGeneratorState` é persistido em XML e aceita campos novos com valor padrão.

## Goals / Non-Goals

**Goals:** assert de status opcional e sem efeito quando desligado. **Non-Goals:** asserts de corpo; scripts `tests`.

## Decisions

- `generateAssertions: Boolean = false` no estado (acrescentar campo é seguro; nada é renomeado). Alternativa de ligar por padrão rejeitada: mudaria a saída de todos os usuários.
- `Endpoint.successStatus: Int? = null`, lido de `@ResponseStatus` (valor do enum `HttpStatus` mapeado para código; `value`/`code` numéricos aceitos). Sem anotação, o writer aplica o padrão por método.
- Sintaxe `assert { res.status: eq 200 }` do Bruno; conferir no Bruno real antes de fechar.

## Risks / Trade-offs

- [Handler retorna `ResponseEntity` com outro status] → o assert pode falhar; é um padrão, editável.
- [Sintaxe `.bru` não verificada contra o app] → validar abrindo a coleção no Bruno.
