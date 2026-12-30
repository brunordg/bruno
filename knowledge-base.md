# Base de conhecimento — Bruno Generator

Plugin do IntelliJ IDEA que lê os `@RestController` do projeto aberto e gera uma coleção do [Bruno](https://www.usebruno.com/). Não expõe API, não tem banco de dados nem faz chamadas de rede; a única saída é o relato de erro ao JetBrains Marketplace, quando o usuário aciona.

As regras detalhadas, com cenários, estão em `openspec/specs/`. Este arquivo é o mapa.

## Fluxo

1. `GenerateBrunoCollectionAction` roda o scan em background (cancelável, espera a indexação).
2. `ControllerScanner` transforma o PSI em `Endpoint`s; `SpringConfig` lê `application.*`.
3. `EndpointSelectionDialog` mostra a seleção e o preview (`BrunoWriter.computeDiff`).
4. `BrunoWriter.writeCollection` grava a coleção e a notificação resume o resultado.

## Arquivos

| Arquivo (`src/main/kotlin/`) | Responsabilidade |
|---|---|
| `GenerateBrunoCollectionAction.kt` | Ação, tarefas em background, notificações e erros |
| `scanner/ControllerScanner.kt` | Controllers, mapeamentos herdados, parâmetros, corpo, validações |
| `scanner/SpringConfig.kt` | Placeholders, perfis, context path, porta |
| `writer/BrunoWriter.kt` | Plano de escrita, nomes de arquivo, URL, requests, remoção |
| `writer/BruFormat.kt` | Escapes, nomes seguros, mescla de ambientes |
| `writer/ExampleValues.kt` | Valores de exemplo e o script de datas |
| `settings/` | Estado persistido e página de Settings |
| `ui/` | Diálogo e apresentação (grupos, filtro, árvore do diff) |
| `model/` | `Endpoint` e tipos relacionados |

## Regras principais

**Descoberta.** Só `@RestController` do código do projeto, incluindo mapeamentos declarados em classes base e interfaces. `@RequestMapping` sem `method` é GET; com vários verbos ou paths vale um. Endpoints com mesmo verbo e caminho são unificados.

**URL.** `{{baseUrl}}` + context path + caminho. Constantes e `${chave:padrão}` são resolvidos pelos arquivos do módulo (perfis de `spring.profiles.active` incluídos, fontes de teste excluídas); sem valor, viram `{{chave}}` e são declarados nos ambientes. Segmento `{id}` vira `:id`; variável que divide o segmento recebe o valor no próprio texto.

**Nomes de arquivo.** `slug(VERBO caminho).bru`, sem o context path. Colisões recebem sufixo, decidido sobre todos os endpoints lidos. A pasta depende da estratégia (rota, controller, tag, plano).

**Regeneração.** O preview e a escrita saem do mesmo plano.

| Arquivo | Overwrite | Add-only |
|---|---|---|
| `bruno.json`, `collection.bru`, requests | regrava | só cria o que falta |
| `environments/*.bru` | mescla | mescla |
| Remoção | só o que está em `.bruno-generator` e deixou de ser esperado | nada |

**Segurança.** Credenciais vão em `vars:secret`. Texto vindo do código fica em uma linha e é escapado. Nome de coleção com separador de pasta é recusado, assim como escrita através de link simbólico. O registro de geração é tratado como entrada não confiável.

**Valores de exemplo.** `@Schema(example)` vence; depois enum, `@Email`, limites numéricos, datas, nome do campo (inglês e português) e tipo.

**Autenticação.** Só no nível da coleção (nenhuma, Bearer, Basic, API Key). Não há exceção por endpoint nem leitura do Spring Security.

## Testes

Ver `AGENTS.md`. O golden em `src/test/resources/golden/widgets` compara a árvore gerada byte a byte.

## Limitações

- Sem `@JsonNaming`/`@JsonInclude`, Swagger v2, `@SortDefault` e `@PageableDefault(n)`.
- URL: sem `addPathPrefix`, `spring.data.rest.base-path`, variáveis de ambiente do sistema ou perfis passados só na execução.
- Parâmetros sem anotação (query implícita, `@ModelAttribute`) não são incluídos.
- Projetos-alvo em Kotlin não têm teste automatizado.
