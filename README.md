# Bruno Generator

**ENGLISH**

Bruno Generator helps Spring Boot developers quickly create a [Bruno](https://www.usebruno.com/) collection from existing controllers.

The plugin scans Spring MVC endpoints, detects HTTP methods, paths, and request body parameters, and generates a ready-to-use Bruno collection with organized folders, request files, and example payloads. It also creates collection-level `baseUrl` variables so you can easily point requests to your local or remote environments.

## Features

- Automatically discovers Spring controller endpoints
- Generates Bruno requests from your API structure
- Expands Spring Data `Pageable` parameters into query params: `page=0` and `size=20` (or `@PageableDefault(size = n)`) enabled, `sort` disabled and empty
- Creates example JSON bodies with smart sample values: field names are matched by whole words in English or Portuguese (`firstName`/`primeiroNome`, `city`/`cidade`, `password`/`senha`...) to Bruno dynamic variables, `boolean` and `UUID` fields are filled by type, pagination params get `page=0`/`size=20`, and `@Past`/`@Future`/`@Positive`/`@Size` refine the value
- `java.time` dates in the format Spring expects: the generated `collection.bru` carries a `script:pre-request` that sets `randomDate`, `randomPastDate`, `randomFutureDate` (`yyyy-MM-dd`), `randomDateTime` (`yyyy-MM-ddTHH:mm:ss`) and `randomTime` (`HH:mm:ss`) before each request, used by `LocalDate`/`LocalDateTime`/`LocalTime` fields (`Instant`/`OffsetDateTime` keep `{{$isoTimestamp}}`). Period fields named with `start`/`begin`/`from`/`inicio` and `end`/`finish`/`until`/`fim`/`termino` share one random day: the start gets its first second and the end its last (`randomStartDateTime`/`randomEndDateTime`, plus `Date`, `Time` and `Timestamp` variants), so the start is never after the end. Regenerating an existing collection in Overwrite mode changes previously generated sample values
- Respects Jackson annotations on request bodies: `@JsonProperty` renames keys and `@JsonIgnore` / `access = READ_ONLY` fields are omitted (class-level `@JsonNaming` and `@JsonInclude` are not yet supported)
- Enriches requests from springdoc / OpenAPI 3 annotations: `@Operation(summary)` names the request, `@Operation`/`@Parameter`/`@Schema` descriptions fill the `docs` block, and `@Schema(example)` sets the field value (taking precedence over validation and heuristic fakes). `@Tag` names the folders with the **By tag** strategy. Swagger v2 is not covered.
- Configurable folder strategy for organizing requests — **By URL path** (default, nests folders mirroring the endpoint path), **By controller** (one folder per controller class), **By tag** (one folder per OpenAPI `@Tag`), or **Flat** (all requests directly under `requests/`); pick it per generation in the dialog or set the persisted default in Settings
- Configurable environments (Settings > Tools > Bruno Generator) — starts with a single `dev` environment, and you can add as many as you need
- Configurable authentication (None, Bearer, Basic, API Key): sets collection-level auth that every request inherits, with credential variables (`token` / `username`+`password` / `apiKey`) provisioned per environment for you to fill in (per-endpoint auth exceptions and Spring Security detection are out of scope)
- Optional status assertions (off by default): each request gets an `assert` block expecting the handler `@ResponseStatus`, else `201` for `POST` and `200` for other methods, turning the collection into a smoke test. In Add-only mode existing files are not touched. Response bodies are not asserted
- Optional output directory setting, so the collection can be generated outside the project root
- Builds URLs that work: constants and `${...}` placeholders come from `application.properties`/`.yml`, context path and port are applied, and mappings inherited from interfaces or base classes are read
- Keeps your secrets and edits: environment files are merged, credentials are declared as Bruno secrets (`vars:secret`), and only files the plugin generated are ever removed
- Reduces repetitive manual setup when documenting or testing APIs

## How to use

1. Open your Spring Boot project in IntelliJ IDEA. If the project lives in a subfolder (such as `mscadastro/app`) and was not imported, the plugin offers to import it.
2. (Optional) Go to **Settings > Tools > Bruno Generator**. The page is grouped into **Environments** (table plus a default-environment picker that follows your table edits), **Output** (directory with a folder browser, collection name with prefix/suffix and a live preview of the final folder name) and **Generation** (regeneration mode and default folder strategy as radio buttons, authentication and status assertions). Leave the output directory empty to generate the collection in the project root.
3. Run **Tools > Generate Bruno Collection**. In the dialog:
   - Endpoints are grouped by controller, with a selected/total counter per group, the HTTP method highlighted by color and the handler name in gray.
   - Type in the search field to filter by method, path, handler or controller. Hidden endpoints keep their selection. Use **Select all** / **Clear** for bulk changes.
   - Pick the folder strategy with the segmented buttons. The preview on the right shows how many files will be added, changed, removed or left unchanged, and a folder tree of them. The footer shows the full output path.
   - Double-click an endpoint (or press F4) to jump to its handler method in the editor.

     ![Endpoint selection](docs/images/dialog-select-endpoints.png)
     ![Filter and preview](docs/images/dialog-filter-and-diff.png)
     ![Settings](docs/images/settings.png)
   - The footer shows the active regeneration mode. The confirm button reads **Generate N requests** and is disabled when nothing is selected.
   - After generating, the notification reports the counts and offers **Open folder** and **Settings** actions.
4. Open the generated collection folder (`bruno-<project name>` by default) in Bruno.
5. Switch environments in Bruno, or edit the `baseUrl` variable directly, to point requests at your local or remote API.

Re-running the action regenerates the collection in place. Request files have **stable names** derived from the endpoint's method and path, so selecting a different subset no longer renumbers files (expect a one-time rename the first time you regenerate after upgrading from a version older than 1.3.0).

Two **regeneration modes** are available (Settings > Tools > Bruno Generator):

- **Overwrite** (default): rewrites `bruno.json`, `collection.bru` and all selected requests, and removes the requests and environments the plugin generated before that are no longer selected or configured. Files you added by hand are kept.
- **Add-only**: only creates files that don't exist yet, never overwriting or deleting.

In both modes, environment files are merged: `baseUrl` is updated and missing variables are added, while the values you typed stay. The plugin records what it generated in `.bruno-generator` inside the collection; commit it with the collection. A collection generated by an older version has no record, so **nothing is removed on the first run** — delete leftovers by hand.

Four **folder strategies** control how request files are grouped. Set a persisted default in **Settings > Tools > Bruno Generator**, or override it per generation from the dialog (the diff preview updates as you switch):

- **By URL path** (default): nests folders mirroring the endpoint path (e.g. `GET /api/widgets/{id}` → `requests/api/widgets/id/`).
- **By controller**: one folder per declaring controller class (e.g. `WidgetController` → `requests/widget-controller/`).
- **By tag**: one folder per OpenAPI `@Tag` name, taken from the handler first and the controller class otherwise (e.g. `@Tag(name = "Orders")` → `requests/orders/`); the first tag is used, and endpoints without a tag go to their controller folder.
- **Flat**: all request files directly under `requests/`, with no subfolders.

File names stay stable within a strategy; expect a one-time folder reshuffle the first time you regenerate after changing the strategy.

## Why use it?

Bruno Generator is ideal for teams that want to move faster when exploring, documenting, or testing Spring-based REST APIs with Bruno.

## Requirements

- IntelliJ IDEA
- Java / Kotlin project
- Spring Boot application with annotated controllers

## Output

The plugin generates a Bruno collection, in a `bruno-<project name>` folder by default, with:

- `bruno.json`
- `collection.bru`
- `environments/` — one `.bru` file per configured environment
- `requests/` — request files organized by the chosen folder strategy, with example payloads
- `.bruno-generator` — the list of generated files

## Local development

```bash
bash ./gradlew test --no-daemon
bash ./gradlew runIde --no-daemon
bash ./gradlew clean buildPlugin --no-daemon   # zip in build/distributions/
bash ./gradlew test verifyPlugin --no-daemon
```

Publishing to the JetBrains Marketplace is manual. Architecture: [knowledge-base.md](knowledge-base.md).

---

**PORTUGUÊS**

O Bruno Generator ajuda desenvolvedores Spring Boot a criar rapidamente uma collection do [Bruno](https://www.usebruno.com/) a partir de controllers já existentes.

O plugin analisa endpoints Spring MVC, identifica métodos HTTP, rotas e parâmetros de corpo, e gera uma collection do Bruno pronta para uso, com pastas organizadas, arquivos de request e exemplos de payloads. Ele também cria variáveis `baseUrl` no nível da collection, facilitando o apontamento para ambientes local ou remoto.

## Funcionalidades

- Descobre automaticamente endpoints de controllers Spring
- Gera requests do Bruno a partir da estrutura da sua API
- Expande parâmetros `Pageable` do Spring Data em query params: `page=0` e `size=20` (ou `@PageableDefault(size = n)`) habilitados, `sort` desabilitado e vazio
- Cria bodies JSON de exemplo com valores inteligentes: nomes de campo são comparados por palavra inteira, em inglês ou português (`firstName`/`primeiroNome`, `city`/`cidade`, `password`/`senha`...), com variáveis dinâmicas do Bruno; campos `boolean` e `UUID` são preenchidos pelo tipo; parâmetros de paginação recebem `page=0`/`size=20`; e `@Past`/`@Future`/`@Positive`/`@Size` refinam o valor
- Datas `java.time` no formato que o Spring espera: o `collection.bru` gerado traz um `script:pre-request` que define `randomDate`, `randomPastDate`, `randomFutureDate` (`yyyy-MM-dd`), `randomDateTime` (`yyyy-MM-ddTHH:mm:ss`) e `randomTime` (`HH:mm:ss`) antes de cada request, usadas por campos `LocalDate`/`LocalDateTime`/`LocalTime` (`Instant`/`OffsetDateTime` continuam com `{{$isoTimestamp}}`). Campos de período com `start`/`begin`/`from`/`inicio` e `end`/`finish`/`until`/`fim`/`termino` no nome compartilham um mesmo dia sorteado: o início recebe o primeiro segundo e o fim o último (`randomStartDateTime`/`randomEndDateTime`, além das variantes `Date`, `Time` e `Timestamp`), então o início nunca fica depois do fim. Regenerar uma collection existente no modo Overwrite altera os valores de exemplo gerados anteriormente
- Respeita anotações Jackson no request body: `@JsonProperty` renomeia as chaves e campos `@JsonIgnore` / `access = READ_ONLY` são omitidos (`@JsonNaming` no nível da classe e `@JsonInclude` ainda não são suportados)
- Enriquece os requests com anotações springdoc / OpenAPI 3: `@Operation(summary)` nomeia o request, descrições de `@Operation`/`@Parameter`/`@Schema` preenchem o bloco `docs`, e `@Schema(example)` define o valor do campo (com precedência sobre validação e fakes heurísticos). `@Tag` nomeia as pastas na estratégia **Por tag**. Swagger v2 não é coberto.
- Estratégia de agrupamento configurável para organizar os requests — **Por rota (URL)** (padrão, aninha pastas espelhando a rota do endpoint), **Por controller** (uma pasta por classe de controller), **Por tag** (uma pasta por `@Tag` do OpenAPI) ou **Plano** (todos os requests direto em `requests/`); escolha por geração no diálogo ou defina o padrão persistido nas Configurações
- Ambientes configuráveis (Settings > Tools > Bruno Generator) — começa com um único ambiente `dev`, e você pode adicionar quantos precisar
- Autenticação configurável (None, Bearer, Basic, API Key): define a auth no nível da collection que todo request herda, com variáveis de credencial (`token` / `username`+`password` / `apiKey`) provisionadas por ambiente para você preencher (exceções de auth por endpoint e detecção de Spring Security estão fora do escopo)
- Asserts de status opcionais (desligados por padrão): cada request ganha um bloco `assert` esperando o `@ResponseStatus` do handler ou, sem ele, `201` para `POST` e `200` para os demais métodos, transformando a collection em um teste de fumaça. No modo Add-only os arquivos existentes não são alterados. O corpo da resposta não é verificado
- Diretório de saída opcional, permitindo gerar a collection fora da raiz do projeto
- Monta URLs que funcionam: constantes e `${...}` são lidas de `application.properties`/`.yml`, context path e porta são aplicados, e mapeamentos herdados de interfaces ou classes base são lidos
- Preserva segredos e edições: os arquivos de ambiente são mesclados, as credenciais são declaradas como segredos do Bruno (`vars:secret`) e só arquivos gerados pelo plugin são removidos
- Reduz o trabalho manual repetitivo na documentação e no teste de APIs

## Como usar

1. Abra o seu projeto Spring Boot no IntelliJ IDEA. Se o projeto está numa subpasta (como `mscadastro/app`) e não foi importado, o plugin oferece a importação.
2. (Opcional) Vá em **Settings > Tools > Bruno Generator**. A página é organizada em **Environments** (tabela e seletor do ambiente padrão, que acompanha as edições da tabela), **Output** (diretório com seletor de pasta, nome da collection com prefixo/sufixo e prévia ao vivo do nome final da pasta) e **Generation** (modo de regeneração e folder strategy padrão em radio buttons, autenticação e asserts de status). Deixe o diretório de saída vazio para gerar a collection na raiz do projeto.
3. Execute **Tools > Generate Bruno Collection**. No diálogo:
   - Os endpoints aparecem agrupados por controller, com contador de selecionados/total por grupo, o método HTTP destacado por cor e o nome do handler em cinza.
   - Digite no campo de busca para filtrar por método, rota, handler ou controller. Endpoints ocultos mantêm a seleção. Use **Select all** / **Clear** para mudanças em lote.
   - Escolha a folder strategy nos botões segmentados. O preview à direita mostra quantos arquivos serão adicionados, alterados, removidos ou mantidos, e uma árvore de pastas com eles. O rodapé mostra o caminho completo de saída.
   - Dê duplo clique num endpoint (ou pressione F4) para abrir o método handler no editor.
   - O rodapé mostra o modo de regeneração ativo. O botão de confirmação mostra **Generate N requests** e fica desabilitado quando nada está selecionado.
   - Após gerar, a notificação informa as contagens e oferece as ações **Open folder** e **Settings**.
4. Abra a pasta da collection gerada (`bruno-<nome do projeto>` por padrão) no Bruno.
5. Troque de ambiente no Bruno, ou edite a variável `baseUrl` diretamente, para apontar os requests para a API local ou remota.

Executar a ação novamente regenera a collection no lugar. Os arquivos de request têm **nomes estáveis** derivados do método e da rota do endpoint, então selecionar um subconjunto diferente não renumera mais os arquivos (espere uma renomeação única na primeira regeneração após atualizar de uma versão anterior à 1.3.0).

Há dois **modos de regeneração** (Settings > Tools > Bruno Generator):

- **Overwrite** (padrão): reescreve `bruno.json`, `collection.bru` e todos os requests selecionados, e remove os requests e ambientes gerados antes pelo plugin que não estão mais selecionados ou configurados. Arquivos criados à mão são mantidos.
- **Add-only**: apenas cria os arquivos que ainda não existem, sem sobrescrever nem remover.

Nos dois modos os arquivos de ambiente são mesclados: o `baseUrl` é atualizado e as variáveis que faltam são acrescentadas, e os valores que você digitou permanecem. O plugin registra o que gerou em `.bruno-generator`, dentro da collection; versione esse arquivo junto. Uma collection gerada por versão anterior não tem esse registro, então **nada é removido na primeira execução** — apague sobras à mão.

Quatro **estratégias de agrupamento** controlam como os arquivos de request são organizados. Defina o padrão persistido em **Settings > Tools > Bruno Generator**, ou sobrescreva por geração no diálogo (o preview do diff atualiza ao trocar):

- **Por rota (URL)** (padrão): aninha pastas espelhando a rota do endpoint (ex.: `GET /api/widgets/{id}` → `requests/api/widgets/id/`).
- **Por controller**: uma pasta por classe de controller declarante (ex.: `WidgetController` → `requests/widget-controller/`).
- **Por tag**: uma pasta por nome de `@Tag` do OpenAPI, lido primeiro do handler e, na falta, da classe do controller (ex.: `@Tag(name = "Pedidos")` → `requests/pedidos/`); vale a primeira tag, e endpoints sem tag vão para a pasta do controller.
- **Plano**: todos os arquivos de request direto em `requests/`, sem subpastas.

Os nomes dos arquivos permanecem estáveis dentro de cada estratégia; espere um rearranjo único de pastas na primeira regeneração após trocar a estratégia.

## Por que usar?

O Bruno Generator é ideal para equipes que querem ganhar velocidade ao explorar, documentar ou testar APIs REST baseadas em Spring com Bruno.

## Requisitos

- IntelliJ IDEA
- Projeto Java ou Kotlin
- Aplicação Spring Boot com controllers anotados

## Saída gerada

O plugin gera uma collection do Bruno, por padrão na pasta `bruno-<nome do projeto>`, contendo:

- `bruno.json`
- `collection.bru`
- `environments/` — um arquivo `.bru` por ambiente configurado
- `requests/` — arquivos de request organizados pela estratégia escolhida, com payloads de exemplo
- `.bruno-generator` — a lista dos arquivos gerados

---

## Desenvolvimento local

Use os comandos abaixo na raiz do projeto:

```bash
bash ./gradlew test --no-daemon
bash ./gradlew runIde --no-daemon
```

## Build para distribuição

```bash
bash ./gradlew clean buildPlugin --no-daemon
```

Artefato gerado em:

- `build/distributions/`

## Publicação no JetBrains Marketplace

1. Ajuste metadados em `src/main/resources/META-INF/plugin.xml` (`id`, `name`, `vendor`, `description`).
2. Garanta o ícone em `src/main/resources/META-INF/pluginIcon.svg`.
3. Execute validações:

```bash
bash ./gradlew test verifyPlugin --no-daemon
```

4. Gere o pacote com `buildPlugin`.
5. Publique manualmente no Marketplace.

## Arquivos principais

- `src/main/kotlin/GenerateBrunoCollectionAction.kt`
- `src/main/kotlin/scanner/ControllerScanner.kt` e `SpringConfig.kt`
- `src/main/kotlin/writer/BrunoWriter.kt`, `BruFormat.kt` e `ExampleValues.kt`
- `src/main/kotlin/ui/` e `src/main/kotlin/model/`
- `src/main/kotlin/settings/BrunoGeneratorSettings.kt`
- `src/main/kotlin/settings/BrunoGeneratorConfigurable.kt`
- `src/main/resources/META-INF/plugin.xml`
