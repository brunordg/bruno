# Design

## Context

`ControllerScanner.resolvedJsonName()` resolve `@JsonProperty` no campo ou nos accessors. Não há leitura de anotações da classe dona do campo.

## Goals / Non-Goals

**Goals:** nomes corretos para `@JsonNaming`. **Non-Goals:** configuração global do `ObjectMapper`; `@JsonInclude` (ver abaixo).

## Decisions

- Resolver a estratégia pelo nome simples da classe no atributo `value` (`SnakeCaseStrategy`, `KebabCaseStrategy`, `LowerCaseStrategy`, `UpperCamelCaseStrategy`, inclusive via `PropertyNamingStrategies.X`). Alternativa: instanciar a estratégia do Jackson; rejeitada, pois o plugin não carrega classes do projeto analisado.
- `@JsonInclude` não muda o corpo: o valor gerado é um exemplo para teste; omitir campos esconderia justamente os campos que o usuário quer preencher.
- Conversão de casing em função pura e testável, sem PSI.

## Risks / Trade-offs

- [Siglas e dígitos (`userID`, `address2`)] → regra simples documentada; cobrir em teste de borda.
- [Estratégia customizada] → ignora e mantém o nome (falha segura).
