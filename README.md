# Testsquire

Autonomous API testing framework that reads an OpenAPI/Swagger spec, generates test cases with full dependency resolution, and executes them end-to-end — with zero hardcoded IDs or manual wiring.

---

## How It Works

```
OpenAPI Spec (URL)
      │
      ▼
  OpenApiParser          ← filters by tags / disabled endpoints
      │
      ▼
  TestCaseBuilder        ← builds TestCase objects from paths/methods
      │                     claims response fields for extraction
      ▼
  RoleSetupGenerator     ← prepends register+login TCs per configured role
      │
      ▼
  DataSetupLoader        ← prepends manually-authored setup TCs (setup.testcases.file)
      │
      ▼
  DependencyPlanner      ← 4-pass resolver: wires {{TC_xxx.field}} placeholders
      │                     and builds dependsOn graphs
      ▼
  TestExecutionPlanner   ← topological sort
      │
      ▼
  AuthInjector           ← injects role-aware Bearer tokens
      │
      ▼
  all-api-tests.json     ← generated test suite
      │
      ▼
  ApiTestSuite           ← JUnit 5 runner (REST-assured + Allure)
```

---

## Prerequisites

- Java 17+
- Maven 3.8+

---

## Quick Start

### 1. Configure

Create `testsquire.properties` in the directory where you run the tool:

```properties
swagger.url=http://localhost:8080/v3/api-docs
swagger.output=src/test/resources/swagger/swagger.json
suite.output=src/test/resources/testcases/all-api-tests.json

# Comma-separated OpenAPI tags to include (leave empty = include all)
test.tags=User API, Restaurants, Orders

# Roles to auto-register/login before running tests
test.roles=USER,ADMIN
role.USER.password=SecurePass123!
role.ADMIN.self.register=false
role.ADMIN.email=admin@example.com
role.ADMIN.password=adminpass
```

> The framework always prints the absolute path of the config file it loaded so you know exactly which one is active.

### 2. Build

```bash
mvn clean package
```

### 3. Generate test cases

```bash
mvn exec:java -Dmode=generate
```

This downloads the swagger spec, generates `all-api-tests.json`, and prints the full dependency-resolved execution order.

### 4. Run tests

```bash
mvn exec:java -Dmode=run
```

### 5. Generate and run in one shot

```bash
mvn exec:java -Dmode=all
```

---

## Run Modes

| Mode       | What it does                                                    |
|------------|-----------------------------------------------------------------|
| `generate` | Downloads swagger, generates test cases, writes suite JSON      |
| `run`      | Loads existing suite JSON, executes tests, prints summary       |
| `all`      | `generate` followed by `run` in one command                     |

Default mode when `-Dmode` is omitted: **`generate`**

To skip re-downloading the swagger (e.g. server is unreachable, or you just changed properties):

```bash
mvn exec:java -Dmode=generate -Dswagger.skip-download=true
```

---

## Configuration Reference

All settings live in `testsquire.properties` in the current working directory.

### Swagger / OpenAPI

| Property                | Default                                           | Description                                           |
|-------------------------|---------------------------------------------------|-------------------------------------------------------|
| `swagger.url`           | `http://localhost:8080/v3/api-docs`               | URL to download the OpenAPI spec                      |
| `swagger.output`        | `src/test/resources/swagger/swagger.json`         | Local path to save the downloaded spec                |
| `swagger.skip-download` | `false`                                           | Reuse existing spec file instead of re-downloading    |

### Test Suite Output

| Property              | Default                                              | Description                                 |
|-----------------------|------------------------------------------------------|---------------------------------------------|
| `suite.output`        | `src/test/resources/testcases/all-api-tests.json`    | Path to write the generated test suite JSON |
| `suite.name`          | `API Tests`                                          | Suite display name                          |
| `suite.epic`          | `API`                                                | Allure epic label                           |
| `suite.feature`       | `API Management`                                     | Allure feature label                        |
| `suite.description`   | `Auto-generated API test suite`                      | Suite description                           |

### Test Filtering

| Property              | Default            | Description                                              |
|-----------------------|--------------------|----------------------------------------------------------|
| `test.tags`           | _(empty = all)_    | Comma-separated OpenAPI tags to include                  |
| `disabled.endpoints`  | _(empty)_          | Comma-separated endpoint paths to exclude from generation|

### Test Execution

| Property            | Default   | Description                                                                                          |
|---------------------|-----------|------------------------------------------------------------------------------------------------------|
| `test.failFast`     | `false`   | Stop the suite on the first unexpected failure                                                       |
| `test.skip`         | _(empty)_ | Endpoints to skip at runtime (ABORTED). Format: `METHOD /path/{var}`, comma-separated               |
| `test.knownIssues`  | _(empty)_ | Endpoints expected to fail — won't trigger fail-fast but still marked FAILED. Same format as skip   |

**Example:**
```properties
test.failFast=true
test.skip=POST /api/admin/applications/{id}/reject, \
          DELETE /api/admin/locations/{locationId}
test.knownIssues=GET /api/legacy/deprecated-endpoint
```

### Role Setup

Testsquire auto-generates register + login test cases for each configured role. These run before all business tests and produce role-specific tokens that are injected into the correct endpoints based on swagger security scopes.

| Property                          | Default                  | Description                                              |
|-----------------------------------|--------------------------|----------------------------------------------------------|
| `test.roles`                      | _(empty)_                | Comma-separated roles, ordered low → high privilege      |
| `role.register.endpoint`          | `/users/register`        | Registration endpoint                                    |
| `role.login.endpoint`             | `/users/login`           | Login endpoint                                           |
| `role.<ROLE>.password`            | `SecurePass123!`         | Password used for register and login                     |
| `role.<ROLE>.self.register`       | `true`                   | `true` = auto-register via API; `false` = pre-seeded user, login only |
| `role.<ROLE>.email`               | _(required if not self-registering)_ | Email for pre-seeded accounts              |
| `role.<ROLE>.username`            | _(optional)_             | Username for pre-seeded accounts                         |

**Example:**
```properties
test.roles=USER,ADMIN,NUTRITIONIST

role.USER.password=SecurePass123!

role.ADMIN.self.register=false
role.ADMIN.username=admin
role.ADMIN.email=admin@example.com
role.ADMIN.password=adminpass

role.NUTRITIONIST.self.register=false
role.NUTRITIONIST.email=nutritionist@example.com
role.NUTRITIONIST.password=nutripass
```

### Data Setup Test Cases

For tests that need pre-existing reference data (e.g. a country's ID to use as `parentId` when creating sub-locations), you can define setup test cases in a separate JSON file. These run before all swagger-generated tests, and variables they extract are available to the main suite.

| Property                  | Default    | Description                                             |
|---------------------------|------------|---------------------------------------------------------|
| `setup.testcases.file`    | _(empty)_  | Path to a JSON file of data setup test cases            |

**Convention:** prefix IDs with `DATA_SETUP_` (e.g. `DATA_SETUP_001`).

The file uses the same JSON format as the generated suite:

```json
{
  "suite": { "name": "Data Setup" },
  "testCases": [
    {
      "id": "DATA_SETUP_001",
      "name": "Fetch country location for parentId",
      "method": "GET",
      "endpoint": "/api/admin/locations/country/India",
      "requiredRoles": ["ROLE_ADMIN"],
      "dependsOn": ["SETUP_ADMIN_LOGIN"],
      "expectedStatus": 200,
      "extract": {
        "parentId": "$.locationId"
      }
    }
  ]
}
```

Variables extracted here (e.g. `parentId`) are automatically picked up by DependencyPlanner — any swagger-generated test whose body contains a `parentId` field will be wired to `{{DATA_SETUP_001.parentId}}`.

The file is re-read fresh at runtime, so you can update it without regenerating the full suite.

### JVM System Properties

| Property       | Default    | Description                                    |
|----------------|------------|------------------------------------------------|
| `mode`         | `generate` | Run mode: `generate`, `run`, or `all`          |
| `test.env`     | `local`    | Environment: `local`, `staging`, or `prod`     |
| `api.base.url` | _(auto)_   | Override the base URL for API calls            |
| `server.port`  | `8080`     | Port for local environment                     |

**Targeting environments:**
```bash
# Staging
java -Dmode=run -Dtest.env=staging -jar target/testsquire-1.0-SNAPSHOT.jar

# Production
java -Dmode=run -Dtest.env=prod -Dapi.base.url=https://api.example.com -jar target/testsquire-1.0-SNAPSHOT.jar
```

---

## Dependency Resolution

Testsquire automatically links test cases using a `{{TC_xxx.fieldName}}` placeholder syntax — no manual wiring needed.

**Example:** A `GET /restaurants/{id}/menu` test will have its `{id}` automatically replaced with `{{TC_012.restaurantId}}` if `TC_012` is a `POST /restaurants` test that extracts `restaurantId` from its response.

Resolution happens in 4 passes at generation time:

1. **Producer discovery** — collects all test cases that extract variables. `POST`/`PUT`/`PATCH` operations and `DATA_SETUP_` test cases are producers.
2. **Schema inference** — any request body or query field ending in `Id` is wired to the best matching producer. Scoring: `POST` > `PUT/PATCH` > `GET`.
3. **Path variable replacement** — `{id}` and `{resourceId}` in endpoint paths are replaced with the correct `{{TC_xxx.fieldId}}` placeholder. For sub-resource paths like `/restaurants/{id}/ratings`, the segment before the variable (`restaurants`) is used to find the right producer.
4. **Dependency graph** — `dependsOn` is built by scanning all resolved placeholders in body, path, query params, and headers.

The same resolution runs again at runtime (in `ApiTestSuite`) to handle any setup test cases loaded fresh from `setup.testcases.file`.

### Placeholder Formats

| Format | Where used | Example |
|--------|-----------|---------|
| `{{TC_xxx.field}}` | Swagger-generated test cases | `{{TC_012.restaurantId}}` |
| `{{DATA_SETUP_xxx.field}}` | Variables from data setup file | `{{DATA_SETUP_001.parentId}}` |
| `{{SETUP_ROLE_LOGIN.token}}` | Auth tokens from role setup | `{{SETUP_ADMIN_LOGIN.token}}` |
| `{{runId}}` | Unique run ID to prevent collisions | `user_{{runId}}@test.com` |

---

## Project Structure

```
testsquire/
├── testsquire.properties                    # Main config (read from CWD at runtime)
├── src/main/java/com/bytesquire/testsquire/
│   ├── generator/
│   │   ├── Main.java                        # Entry point — generate / run / all modes
│   │   ├── OpenApiParser.java               # Parses OpenAPI spec, filters by tags
│   │   ├── TestCaseBuilder.java             # Builds TestCase objects, claims extract fields
│   │   ├── DependencyPlanner.java           # 4-pass resolver: placeholders & dependsOn
│   │   ├── TestExecutionPlanner.java        # Topological sort
│   │   ├── SwaggerFetcher.java              # Downloads swagger from URL
│   │   ├── RoleSetupGenerator.java          # Generates register+login TCs per role
│   │   ├── AuthInjector.java                # Injects role-aware auth headers
│   │   ├── OperationIntentResolver.java     # Detects CREATE/UPDATE/READ intent
│   │   └── PlaceholderResolver.java         # Generator-phase placeholder resolution
│   └── testing/
│       ├── suite/ApiTestSuite.java          # JUnit 5 parameterized runner
│       ├── ApiTestRunner.java               # Base class (REST-assured, env setup)
│       ├── TestDataLoader.java              # Loads suite JSON files
│       ├── core/ExecutionContext.java        # Runtime variable store
│       ├── core/VariableResolver.java        # Resolves {{TC_xxx.field}} at runtime
│       └── core/Extractor.java              # Extracts values from responses
└── src/test/resources/
    ├── swagger/swagger.json                  # Downloaded swagger spec
    └── testcases/
        ├── all-api-tests.json               # Generated test suite (do not edit manually)
        └── data-setup.json                  # Hand-authored data setup test cases
```

---

## Trace Logs

All verbose output is written to `./logs/` (created automatically). The console stays clean — only high-level progress is shown.

| Log file                    | What it contains                                                                          |
|-----------------------------|-------------------------------------------------------------------------------------------|
| `logs/dependency_graph.log` | Pass 1–4 of dependency resolution: producers, schema inference, path vars, final graph   |
| `logs/execution_plan.log`   | Topological sort order, cycle detection                                                   |
| `logs/schema_fields.log`    | Per-TC request body schema and extract field mappings                                     |
| `logs/test_generation.log`  | Tag filter config, skipped endpoints, full list of generated test cases                   |
| `logs/test_execution.log`   | Runtime variable resolution, HTTP calls, response assertions, extractions                 |
| `logs/test_results.log`     | Final pass/fail table with failure details                                                |

To watch a log live during a run:
```bash
tail -f logs/test_execution.log
tail -f logs/test_results.log
```

---

## Allure Reports

Allure integration is built in. After running tests:

```bash
# Install Allure CLI (once)
brew install allure

# Open the report
allure serve allure-results/
```
