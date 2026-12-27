## ADDED Requirements

### Requirement: Public endpoints opt out of collection auth

When the authentication mode is not None, a request for an endpoint explicitly marked as public SHALL declare `auth: none` instead of `auth: inherit`. An endpoint is public when its handler declares an empty security requirement (`@Operation(security = {})` or empty `@SecurityRequirements`) or `@PreAuthorize("permitAll()")`. A class-level marker applies to every handler of the class unless the handler declares its own.

#### Scenario: Handler with empty security requirement

- **WHEN** the mode is Bearer and a handler is annotated `@Operation(security = {})`
- **THEN** its request declares `auth: none` and other requests still declare `auth: inherit`

#### Scenario: permitAll handler

- **WHEN** the mode is Bearer and a handler is annotated `@PreAuthorize("permitAll()")`
- **THEN** its request declares `auth: none`

#### Scenario: No recognized annotation

- **WHEN** a handler has no security annotation
- **THEN** its request declares `auth: inherit` (unchanged)

#### Scenario: Mode is None

- **WHEN** the mode is None
- **THEN** every request declares `auth: none` regardless of annotations
