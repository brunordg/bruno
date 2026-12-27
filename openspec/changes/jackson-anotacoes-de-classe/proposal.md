# Proposal

## Why

O plugin respeita `@JsonProperty`/`@JsonIgnore` por campo, mas ignora anotações Jackson de classe. Com `@JsonNaming(SnakeCaseStrategy)` o corpo gerado usa `firstName` em vez de `first_name`, e com `@JsonInclude(NON_NULL)` campos opcionais aparecem no corpo sem necessidade: a requisição gerada falha ou foge do contrato real.

## What Changes

- `@JsonNaming` na classe do corpo (estratégias `SnakeCaseStrategy`, `KebabCaseStrategy`, `LowerCaseStrategy`, `UpperCamelCaseStrategy`) altera o nome dos campos que não têm `@JsonProperty` explícito.
- `@JsonInclude` não altera o corpo (decisão no design): todos os campos continuam gerados para facilitar o teste manual.
- Aplica-se também aos campos aninhados, cada classe com a sua própria anotação.
- Fora de escopo: `@JsonNaming` global via `application.properties`/`ObjectMapper`, `@JsonUnwrapped`, `@JsonTypeInfo`.

## Capabilities

### New Capabilities

### Modified Capabilities
- `request-body-generation`: nomes de propriedade passam a honrar `@JsonNaming` da classe.

## Impact

- `scanner/ControllerScanner` (`resolvedJsonName`, `extractFields`), testes do scanner e golden.
- Contratos: nomes de arquivo e layout não mudam; só o conteúdo do corpo de classes anotadas.
