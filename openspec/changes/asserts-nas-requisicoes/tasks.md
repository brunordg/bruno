# Tasks

## 1. Configuração

- [ ] 1.1 Adicionar `generateAssertions` (padrão `false`) a `BrunoGeneratorState` e uma checkbox em `BrunoGeneratorConfigurable` com texto no bundle. Verificar em `settings/*Test` o padrão e que XML sem o campo carrega.

## 2. Scanner e writer

- [ ] 2.1 Adicionar `successStatus: Int? = null` em `Endpoint` e ler `@ResponseStatus` em `ControllerScanner`. Verificar em `ControllerScannerTest`: enum `NO_CONTENT`, ausente, valor inválido.
- [ ] 2.2 Emitir o bloco `assert` em `BrunoWriter.requestContent` apenas quando a opção está ligada. Verificar em `BrunoWriterTest`/`BrunoWriterCollectionTest`: desligada (saída idêntica), POST, GET, DELETE com 204, Add-only.
- [ ] 2.3 Abrir uma coleção gerada no Bruno e confirmar que o assert é executado (verificação manual). Atualizar `README.md` (EN + PT), `knowledge-base.md`, `AGENTS.md` (estado persistido) e `changeNotes`.
