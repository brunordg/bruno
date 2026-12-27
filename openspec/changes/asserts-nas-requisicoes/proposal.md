# Proposal

## Why

As requisições geradas só disparam a chamada; o usuário precisa escrever à mão qualquer verificação. O Bruno suporta blocos `assert` e `tests`, então um status esperado por padrão transforma a coleção em um teste de fumaça sem custo extra.

## What Changes

- Cada request ganha um bloco `assert` com o status esperado: `res.status eq 200` (GET/PUT/PATCH/DELETE), `201` (POST), conforme o método; `@ResponseStatus` no handler sobrepõe o padrão.
- Nova opção no estado persistido, `generateAssertions` (padrão `false`), para não alterar a saída atual.
- No modo Add-only, o bloco só é gerado em arquivos novos (edições manuais preservadas, como hoje).
- Fora de escopo: asserts sobre o corpo da resposta, schema da resposta.

## Capabilities

### New Capabilities
- `request-assertions`: asserts de status gerados nas requisições, controlados por configuração.

### Modified Capabilities

## Impact

- `settings/BrunoGeneratorState` (campo novo com padrão: carregar XML antigo continua funcionando), `settings/BrunoGeneratorConfigurable`, `model/Endpoint` (`successStatus`), `scanner/ControllerScanner`, `writer/BrunoWriter`, bundle.
- Contratos: nenhum campo/enum existente renomeado; com a opção desligada o `.bru` é idêntico ao atual.
