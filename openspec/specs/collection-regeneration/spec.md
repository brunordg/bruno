# collection-regeneration Specification

## Purpose
Define how the plugin names request files and reconciles an existing Bruno collection across repeated regenerations — which files it creates, overwrites, preserves, and removes — so that regeneration stays idempotent without destroying hand edits.

## Requirements

### Requirement: Request file names are stable and selection-independent

The system SHALL derive each request's file name deterministically from the endpoint's HTTP method and path. The file name SHALL NOT depend on which endpoints are selected, nor on the number or ordering of selected endpoints. The folder that contains the file SHALL be determined by the active folder organization strategy. Within a given strategy, regenerating the same endpoint SHALL always target the same file path.

#### Scenario: Same endpoint, different selection

- **WHEN** an endpoint is generated as part of a full selection, and later generated again as part of a smaller selection, under the same strategy
- **THEN** its request file has the same path in both runs

#### Scenario: Distinct endpoints do not collide

- **WHEN** two different endpoints map (by method and path) to request files in the same folder
- **THEN** they are written to two different files, and neither overwrites the other

#### Scenario: Ordering metadata remains present

- **WHEN** a request file is generated
- **THEN** its `meta {}` block still contains a `seq` value for ordering, computed deterministically rather than from the selection index

### Requirement: Regeneration mode controls overwrite and removal

The system SHALL provide a configurable regeneration mode with two values, defaulting to Overwrite.

In **Overwrite** mode, regeneration SHALL rewrite `bruno.json`, `collection.bru` and every request file for the selected endpoints, and SHALL remove the request and environment files that the generator created before and no longer expects. Files the generator did not create SHALL NOT be removed.

In **Add-only** mode, regeneration SHALL create files that do not yet exist, SHALL NOT overwrite an existing `bruno.json`, `collection.bru` or request file, and SHALL NOT remove any file. Environment files are merged in both modes.

#### Scenario: Overwrite mode rewrites and prunes

- **WHEN** the mode is Overwrite and an endpoint is removed from the code or deselected
- **THEN** its request file, previously created by the generator, is deleted and existing request files are rewritten from the current code

#### Scenario: Overwrite keeps hand-made files

- **WHEN** the mode is Overwrite and the user added a `.bru` file by hand
- **THEN** regeneration does not delete it

#### Scenario: Collection without a generation record

- **WHEN** the collection has no `.bruno-generator` record (created by an older version)
- **THEN** nothing is removed, and the record is written for the next run

#### Scenario: Add-only preserves an edited request

- **WHEN** the mode is Add-only and a request file that already exists was edited by hand
- **THEN** regeneration leaves that file untouched

#### Scenario: Add-only still creates new requests

- **WHEN** the mode is Add-only and a newly added endpoint has no request file yet
- **THEN** regeneration creates the new request file

#### Scenario: Add-only does not delete manual files

- **WHEN** the mode is Add-only and a request file exists for an endpoint that is no longer selected, or was added manually by the user
- **THEN** regeneration does not delete it

### Requirement: Diff preview reflects the regeneration mode

The pre-generation diff preview SHALL reflect the active regeneration mode: it SHALL list every file that will be created, changed or removed, and in Add-only mode it SHALL NOT list existing files as removed.

#### Scenario: Add-only diff shows no removals

- **WHEN** the mode is Add-only and the diff preview is shown
- **THEN** the "removed" section is empty and files that will not be rewritten appear as unchanged

### Requirement: Folder organization strategy

The system SHALL support four folder organization strategies that determine the directory a request file is placed in under `requests/`, while the file name itself remains `<method>-<path>` derived (unchanged across strategies):

- **By URL path**: the request is placed in a nested folder mirroring the endpoint's path segments; path-variable segments contribute a folder named after the variable with its braces removed (e.g. `{id}` becomes `id`).
- **By controller**: the request is placed in a single folder named after the controller class that declares the endpoint.
- **By tag**: the request is placed in a folder named after its OpenAPI `@Tag`, falling back to the controller folder.
- **Flat**: the request is placed directly under `requests/` with no subfolder.

#### Scenario: By URL path groups a resource together

- **WHEN** the strategy is By URL path and the endpoints `GET /api/widgets` and `POST /api/widgets` are generated
- **THEN** both request files are placed in the same `requests/api/widgets/` folder

#### Scenario: By URL path nests a path variable

- **WHEN** the strategy is By URL path and the endpoint `GET /api/widgets/{id}` is generated
- **THEN** its request file is placed under `requests/api/widgets/id/`

#### Scenario: By controller groups by declaring class

- **WHEN** the strategy is By controller and two endpoints declared by the same controller class are generated
- **THEN** both request files are placed in the same folder named after that controller

#### Scenario: Flat places everything at the root

- **WHEN** the strategy is Flat and any endpoint is generated
- **THEN** its request file is placed directly under `requests/` with no subfolder

### Requirement: Folder strategy has a configurable default

The system SHALL expose the folder organization strategy as a setting with the values By URL path, By controller, By tag, and Flat, defaulting to By URL path.

#### Scenario: Default strategy

- **WHEN** the plugin is used without changing the folder strategy setting
- **THEN** the strategy is By URL path

### Requirement: Folder strategy is chosen at generation time with live preview

The generation dialog SHALL present a folder strategy selector, initialized from the configured default. The user MAY choose a different strategy for the current generation; that per-generation choice SHALL determine the folders written for that run and SHALL NOT change the saved default. The pre-generation diff preview SHALL reflect the currently selected strategy, updating when the selection changes.

#### Scenario: Preview updates when the strategy changes

- **WHEN** the user changes the selected strategy in the generation dialog
- **THEN** the diff preview updates to show the file paths that the newly selected strategy would produce

#### Scenario: Per-generation choice does not change the default

- **WHEN** the user overrides the strategy in the generation dialog and generates
- **THEN** the collection is written using the chosen strategy and the saved default strategy is unchanged

#### Scenario: Generation uses the selected strategy

- **WHEN** the user selects By controller in the dialog and generates
- **THEN** the written request files are organized into per-controller folders

### Requirement: Environment files keep what the user typed

Regeneration SHALL NOT discard values of an existing environment file. It SHALL update `baseUrl`, add the variables that are missing and keep everything else.

#### Scenario: Filled credential survives

- **WHEN** an environment holds a filled `token` and the collection is regenerated, in either mode
- **THEN** the `token` value is unchanged

### Requirement: Names that collide are told apart

When two endpoints would be written to the same path, all but the first in a fixed order SHALL receive a suffix derived from method and path. The choice SHALL NOT depend on the selection.

#### Scenario: Braces and literal segment

- **WHEN** `GET /users/{id}` and `GET /users/id` share a folder
- **THEN** two files are written, one with a suffix

### Requirement: Writing stays inside the collection

The generator SHALL refuse a collection name containing `/` or `\\` or equal to `.` or `..`, SHALL refuse to write through a symbolic link inside the collection, and SHALL ignore entries of the generation record that are not `.bru` files under `requests/` or `environments/`. Text read from source code SHALL NOT be able to open a new `.bru` block or break `bruno.json`.

#### Scenario: Unsafe name

- **WHEN** the collection name is `../x`
- **THEN** the generation is refused and nothing is written
