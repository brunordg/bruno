## ADDED Requirements

### Requirement: JSON property names honor class-level @JsonNaming

When a request body class is annotated `@JsonNaming` with a supported strategy, the generated body SHALL name each field without an explicit `@JsonProperty` according to that strategy. An explicit `@JsonProperty` value SHALL take precedence over the strategy. Supported strategies: snake case, kebab case, lower case, upper camel case. An unsupported strategy SHALL leave names unchanged.

#### Scenario: Snake case strategy

- **WHEN** a body class is annotated `@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)` and has a field `firstName`
- **THEN** the generated body contains `first_name`

#### Scenario: Explicit property name wins

- **WHEN** the same class has a field `zipCode` annotated `@JsonProperty("cep")`
- **THEN** the generated body contains `cep`

#### Scenario: Nested class has its own strategy

- **WHEN** a nested body class has no `@JsonNaming` while the outer class is snake case
- **THEN** the nested fields keep their Java names

#### Scenario: Unsupported strategy

- **WHEN** the strategy cannot be resolved to a supported one
- **THEN** names are unchanged
