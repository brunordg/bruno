# Proposal

## Why

O `AGENTS.md` registra que não se sabe se valores de borda e inválidos estão cobertos em todas as regras de `ExampleValues`. É a classe que decide o valor de cada campo gerado; uma regressão ali muda o corpo de todas as requisições sem aviso.

## What Changes

- Levantar quais regras de `ExampleValues` (identificadores, datas, paginação, dicionário, tipos, constraints) têm teste de caso típico, de borda e inválido.
- Acrescentar testes que faltarem em `ExampleValuesTest`: nome vazio/só símbolos, tipo desconhecido/nulo-like, `min > max`, `minSize`/`maxSize` extremos, `pattern` inválido, nomes ambíguos (palavra inteira vs. substring).
- Se algum teste expuser bug, registrar e decidir correção em change própria.
- Sem mudança de comportamento: só testes e documentação.

## Capabilities

### New Capabilities

### Modified Capabilities

## Impact

- `src/test/kotlin/writer/ExampleValuesTest.kt` e, se preciso, `AGENTS.md` (remover a ressalva de "não verificado"). Nenhum código de produção.
