# Tasks

## 1. Conversão de nomes

- [ ] 1.1 Criar função pura de conversão (camel -> snake/kebab/lower/UpperCamel) e verificar com teste unitário: valores típicos, sigla (`userID`), dígito (`address2`), nome de uma letra, string vazia.

## 2. Scanner

- [ ] 2.1 Ler `@JsonNaming` da classe dona do campo em `resolvedJsonName` (`@JsonProperty` explícito tem precedência) e verificar em `ControllerScannerTest` com jar real do Jackson: snake, kebab, estratégia desconhecida, aninhado com e sem anotação, `@JsonProperty` explícito.
- [ ] 2.2 Cobrir um DTO `@JsonNaming` no golden (`golden/widgets`), atualizar a pasta golden e verificar que o teste passa.
- [ ] 2.3 Remover `@JsonNaming` das limitações do `AGENTS.md` (manter `@JsonInclude` como "ignorado de propósito"), atualizar `README.md` (EN + PT), `knowledge-base.md` e `changeNotes`.
