# Design

## Context

`ExampleValues.valueFor(name, type, constraints)` tem 18 testes hoje e é puro, então é barato testar de forma caracterizadora.

## Goals / Non-Goals

**Goals:** mapa de cobertura por regra e testes dos buracos. **Non-Goals:** mudar valores gerados ou refatorar a classe.

## Decisions

- Testes de caracterização: congelam o comportamento atual, inclusive os estranhos; qualquer bug achado vira item separado em vez de correção silenciosa.
- Seguir `docs/agents/testing.md` (cenários típicos, bordas, inválidos).

## Risks / Trade-offs

- [Congelar comportamento ruim] → marcar o caso no nome/comentário e abrir issue.
