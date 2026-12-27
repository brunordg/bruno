# Design

## Context

`BrunoWriter.requestContent(endpoint, seq, authMode)` decide `auth:` só pelo modo. O scanner já lê `@Operation` (Swagger) e anotações de parâmetro via `findAnnotation`.

## Goals / Non-Goals

**Goals:** marcar endpoints públicos por anotação, sem tocar nos modos de auth nem no estado persistido.
**Non-Goals:** analisar `SecurityFilterChain`; auth distinto por endpoint; nova opção de configuração.

## Decisions

- Novo campo `Endpoint.isPublic: Boolean = false` (valor padrão mantém os testes e o golden atuais). Alternativa `auth: AuthKind?` rejeitada: só existe o caso "público" hoje.
- Detecção no scanner: `@Operation.security` presente e vazio, `@SecurityRequirements` sem valor, ou `@PreAuthorize` com texto `permitAll()`; método tem prioridade sobre a classe.
- Sem nova configuração: marcar como público é decisão do código do usuário, não do plugin.

## Risks / Trade-offs

- [`@PreAuthorize` com SpEL composto] → só o literal `permitAll()` é reconhecido; o resto herda (falha segura: mantém auth).
- [Regenerar em Overwrite muda o `.bru` público] → documentar no README/changeNotes.
