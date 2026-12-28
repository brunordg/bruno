# Tasks

## 1. Modelo e scanner

- [x] 1.1 Adicionar `tag: String? = null` em `Endpoint` e ler `@Tag(name)` do método e da classe em `ControllerScanner`. Verificar em `ControllerScannerTest`: tag no método, só na classe, nas duas, ausente, nome em branco.

## 2. Estratégia e UI

- [x] 2.1 Adicionar `BY_TAG` ao final de `FolderStrategy` e tratar em `BrunoWriter.requestFolder`. Verificar em `BrunoWriterCollectionTest` os cenários da spec (inclusive fallback e nome de arquivo estável).
- [x] 2.2 Os textos (label e description) de `BY_TAG` ficam em `ui/EndpointPresentation.kt`, seguindo o padrão atual, e não em `MyMessageBundle.properties` (decisão do usuário); o diálogo e `BrunoGeneratorConfigurable` já percorrem `FolderStrategy.entries`. Verificar em `EndpointSelectionDialogTest` e `BrunoGeneratorSettings*Test` que a opção existe e que o valor antigo continua carregando.
- [x] 2.3 Atualizar `README.md` (EN + PT), `knowledge-base.md`, limitações do `AGENTS.md` e `changeNotes`; rodar `bash ./gradlew test --no-daemon`.
