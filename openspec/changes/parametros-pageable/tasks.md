# Tasks

## 1. Scanner

- [ ] 1.1 Em `ControllerScanner`, expandir parâmetro `Pageable` em `page`/`size`/`sort` (opcionais) e ler `@PageableDefault(size)`. Verificar em `ControllerScannerTest`: só Pageable, com `@RequestParam` junto, `@PageableDefault(size=50)`, valor inválido, sem Pageable.
- [ ] 1.2 Conferir no `BrunoWriter` como query opcional sem valor é emitida e verificar em `BrunoWriterCollectionTest` que `sort` sai desabilitado e `?page=0&size=20` é gerado.

## 2. Ponta a ponta e docs

- [ ] 2.1 Acrescentar um endpoint com `Pageable` ao golden, atualizar `golden/widgets` e verificar que o teste passa.
- [ ] 2.2 Atualizar `README.md` (EN + PT), `knowledge-base.md` e `changeNotes`; rodar `bash ./gradlew test --no-daemon`.
