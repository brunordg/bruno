# Tasks

## 1. Configuração

- [x] 1.1 Adicionar `generateAssertions` (padrão `false`) a `BrunoGeneratorState` e uma checkbox em `BrunoGeneratorConfigurable` com texto no bundle. Verificar em `settings/*Test` o padrão e que XML sem o campo carrega.

## 2. Scanner e writer

- [x] 2.1 Adicionar `successStatus: Int? = null` em `Endpoint` e ler `@ResponseStatus` em `ControllerScanner`. Verificar em `ControllerScannerTest`: enum `NO_CONTENT`, ausente, valor inválido.
- [x] 2.2 Emitir o bloco `assert` em `BrunoWriter.requestContent` apenas quando a opção está ligada. Verificar em `BrunoWriterTest`/`BrunoWriterCollectionTest`: desligada (saída idêntica), POST, GET, DELETE com 204, Add-only.
- [x] 2.3 Abrir uma coleção gerada no Bruno e confirmar que o assert é executado (verificado em 2026-12-27 com `@usebruno/cli`; app gráfico não aberto). Atualizar `README.md` (EN + PT), `knowledge-base.md`, `AGENTS.md` (estado persistido) e `changeNotes`.
