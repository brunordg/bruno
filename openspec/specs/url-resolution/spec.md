# url-resolution Specification

## Purpose
Define como o plugin monta a URL de cada requisição para que ela funcione contra a aplicação do projeto.

## Requirements

### Requirement: Placeholders and constants are resolved
Mapping paths, parameter names and default values SHALL resolve compile-time constants and `${key:default}` placeholders from the module's `application.*`/`bootstrap.*` files (properties or YAML), including the active profiles named there. Test sources SHALL be ignored. A placeholder without value SHALL become a `{{key}}` variable declared in every environment.

#### Scenario: Prefix from YAML
- **WHEN** the class maps `${api.prefix}/users` and `application.yml` sets `api.prefix: /api/v1`
- **THEN** the URL is `{{baseUrl}}/api/v1/users`

### Requirement: Server configuration is applied
`server.servlet.context-path` + `spring.mvc.servlet.path`, or `spring.webflux.base-path`, SHALL prefix the URL without changing file names, unless the default environment URL already ends with it. `server.port` and SSL SHALL replace only the untouched default `http://localhost:8080`.

#### Scenario: Context path

- **WHEN** `server.servlet.context-path` is `/shop` and the handler maps `/a`
- **THEN** the URL is `{{baseUrl}}/shop/a`

### Requirement: Path patterns become valid Bruno URLs
A segment that is one variable SHALL become `:name` with an enabled entry in `params:path`, declared in the code or not. A variable sharing its segment SHALL receive its value inline. Regexes SHALL be removed and `*` segments replaced by a sample. A trailing slash of a mapping SHALL be kept.

#### Scenario: Regex variable

- **WHEN** a path is `/x/{code:\d{4}}`
- **THEN** the URL is `{{baseUrl}}/x/:code`

### Requirement: Inherited mappings are read
Mappings declared in a superclass or interface of a `@RestController` SHALL produce endpoints, with generic types resolved for the controller.

#### Scenario: Interface mapping

- **WHEN** an interface declares `@GetMapping` and the controller implements it
- **THEN** the endpoint is generated
