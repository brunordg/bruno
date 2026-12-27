# Proposal

## Why

A autenticação é só no nível da coleção: todo request gerado herda o mesmo auth, inclusive endpoints públicos (login, health, docs). O usuário precisa editar à mão cada request público, o que anula parte do ganho do plugin.

## What Changes

- O scanner passa a detectar, por endpoint, se ele é público: `@SecurityRequirements` vazio / `@Operation(security = {})` (Swagger) e `@PreAuthorize("permitAll()")`.
- Endpoints detectados como públicos saem com `auth: none`; os demais continuam com `auth: inherit` (modo diferente de None) — comportamento atual.
- Sem anotação reconhecida, nada muda (herda o auth da coleção).
- Fora de escopo: ler `SecurityFilterChain`/`requestMatchers` (configuração programática) e auth específico por endpoint (ex.: Basic num endpoint e Bearer em outro).

## Capabilities

### New Capabilities

### Modified Capabilities
- `collection-auth`: requests de endpoints marcados como públicos declaram `auth: none` mesmo com modo de autenticação ativo.

## Impact

- `model/Endpoint` (novo campo), `scanner/ControllerScanner`, `writer/BrunoWriter` (`requestContent`).
- Contratos: nenhum nome de campo persistido muda; layout e nomes de arquivo inalterados. O conteúdo do `.bru` de endpoints públicos muda na regeneração em Overwrite.
