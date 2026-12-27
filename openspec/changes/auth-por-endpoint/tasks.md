# Tasks

## 1. Scanner e modelo

- [ ] 1.1 Adicionar `isPublic: Boolean = false` em `Endpoint` e verificar que os testes existentes continuam passando (`bash ./gradlew test --no-daemon`).
- [ ] 1.2 Em `ControllerScanner`, detectar `@Operation(security = {})`, `@SecurityRequirements` vazio e `@PreAuthorize("permitAll()")` (método sobrepõe classe). Verificar com fixtures em `ControllerScannerTest`: público, protegido, sem anotação, anotação só na classe, `@PreAuthorize("hasRole('X')")` (não público).

## 2. Writer e ponta a ponta

- [ ] 2.1 Em `BrunoWriter.requestContent`, emitir `auth: none` quando `isPublic`. Verificar em `BrunoWriterCollectionTest`: modo Bearer com um endpoint público e um protegido; modo None.
- [ ] 2.2 Incluir um endpoint público no fixture de `golden/ScannerToWriterGoldenTest`, atualizar `src/test/resources/golden/widgets` e verificar que o golden passa.
- [ ] 2.3 Atualizar `README.md` (EN + PT), `knowledge-base.md`, a seção de limitações do `AGENTS.md` e `changeNotes`; verificar que as duas metades do README ficaram iguais.
