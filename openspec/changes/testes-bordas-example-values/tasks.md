# Tasks

## 1. Cobertura

- [ ] 1.1 Listar as regras de `ExampleValues` e o que `ExampleValuesTest` já cobre, registrando os buracos no PR; verificar que cada regra tem pelo menos um caso típico.
- [ ] 1.2 Acrescentar testes de borda/inválidos para os buracos (nome vazio, tipo desconhecido, `min > max`, `minSize`/`maxSize`, `pattern` inválido, palavra inteira vs. substring) e verificar com `bash ./gradlew test --no-daemon --tests 'writer.ExampleValuesTest'`.
- [ ] 1.3 Remover a ressalva "não verificado" do `AGENTS.md` se tudo estiver coberto; senão, atualizá-la com o que resta.
