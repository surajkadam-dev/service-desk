# Secure IT Service Desk 2.0 · Backend

Employees report incidents, administrators dispatch work against capacity and service deadlines, and engineers return a resolution for acceptance. The API connects tickets to an equipment register, keeps an activity trail and generates management reports. This repository delivers the backend only.

Java 21 · Spring Boot 4.1.3 · MVC · Security Resource Server · Data JPA · Hibernate · JDBC · MySQL 8.4 · Maven

```text
Client → request context → security chain → MVC controllers and validated records
                                            ↓
                      transactional services → Ticket and User domain methods
                            ↓          ↓                  ↓
                     notifications   JPA + JDBC      analytics → report exporters
                            ↓          ↓
                          MySQL ← scheduled SLA monitor
```

Java sources live in src/main/java/com/servicedesk. The config, security and exception packages provide infrastructure. controller and dto define the HTTP boundary. service, entity and enums enforce business rules. repository manages JPA access. analytics and reports handle aggregate queries and files. See [database design](docs/DATABASE_DESIGN.md), [architecture decisions](docs/ARCHITECTURE_DECISIONS.md), [audit](docs/EXISTING_CODE_AUDIT.md) and [progress](docs/IMPLEMENTATION_PROGRESS.md).

## First run on Windows

Use JDK 21, MySQL and PowerShell 7. The default database is service_desk on localhost port 3307. Hibernate uses spring.jpa.hibernate.ddl-auto=update locally. Back up existing records and rehearse on an isolated copy before upgrading. Follow the [database runbook](docs/DATABASE_DESIGN.md). No baseline command is needed. For a separate demo use a dedicated database with local CREATE, ALTER, INDEX, REFERENCES and application data privileges.

```sql
CREATE DATABASE service_desk_demo CHARACTER SET utf8mb4;
```

```powershell
Set-Location D:\service-desk
$env:DB_URL='jdbc:mysql://localhost:3307/service_desk_demo?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
$env:DB_USERNAME=Read-Host 'Database username'
$env:DB_PASSWORD=Read-Host 'Database password' -MaskInput
$env:JWT_SECRET=[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:ADMIN_ENABLED='true'
$env:ADMIN_EMAIL=Read-Host 'First administrator email'
$env:ADMIN_PASSWORD=Read-Host 'First administrator password' -MaskInput
$env:DOCS_ENABLED='true'
$env:COOKIE_SECURE='false'
.\mvnw.cmd spring-boot:run
```

Use COOKIE_SECURE=false only over HTTP on a trusted local machine. Keep the signing key stable in private environment settings. After successful startup stop with Ctrl+C, disable bootstrap and restart.

```powershell
Remove-Item Env:ADMIN_ENABLED,Env:ADMIN_EMAIL,Env:ADMIN_PASSWORD
.\mvnw.cmd spring-boot:run
```

An existing administrator is unchanged. Bootstrap refuses to promote an existing non-admin. In IntelliJ open pom.xml, choose SDK 21 and Maven wrapper, set the same private run variables and launch ServiceDeskApplication. Never put real values in version control. An ordinary .env file is only read by Compose.

Optional demo data requires both SPRING_PROFILES_ACTIVE=demo and DEMO_SEED=true before startup on an empty demo schema. Do this before registering accounts. The transactional runner inserts two departments, three demo accounts with unusable random credentials, two assets, 60 historical incidents and related activity. Sign in with the separately bootstrapped admin and create your own interactive users. Disable seeding after use. The prod profile blocks the runner.

|Setting|Behavior|
|---|---|
|DB_USERNAME, DB_PASSWORD, JWT_SECRET|Required. Secret is Base64 of at least 32 random bytes.|
|DB_URL|Defaults to local service_desk on 3307 with UTC session settings.|
|JWT_ISSUER, JWT_AUDIENCE, JWT_EXPIRATION|Defaults service-desk, desk-api, 900 seconds. Range 1–3600.|
|ADMIN_ENABLED, ADMIN_EMAIL, ADMIN_PASSWORD|Off by default. Supply both values when enabled.|
|FRONTEND_ORIGIN|Empty by default. One exact HTTP(S) origin without trailing slash.|
|COOKIE_SECURE, DOCS_ENABLED|Defaults true and false respectively.|
|DESK_LOG_FORMAT|Defaults logstash JSON.|
|DISPATCH_AUTOMATIC, RANKING_SKILL, RANKING_CAPACITY|Defaults false, 40, 25.|
|SLA_INTERVAL|Milliseconds between scans, default 60000.|

## Hibernate schema management

The existing local database can be selected by omitting DB_URL. The example above deliberately selects a separate demonstration database. Hibernate updates the tables in the selected database during startup. It does not create the database itself. Leave the existing database and any prior schema history table in place.

ReferenceData initializes missing SLA targets and default category and skill codes on local startup. Custom policy values and disabled catalogue entries survive restarts. DemoSeed and first-administrator bootstrap are separate opt-in operations. A narrow MySQL compatibility check handles the original four-state ticket enum. Historical deadlines and ownership are never guessed.

In production set SPRING_PROFILES_ACTIVE=prod. Provision reviewed schema changes and default data separately, then use an application account without DDL privileges. Production validates the schema and mandatory reference data. Hibernate update cannot safely infer renames, arbitrary conversions or data repairs. Review indexes, constraints and existing data before and after changes.

## Verification and deployment

```powershell
.\mvnw.cmd clean test
.\mvnw.cmd clean verify
pwsh -NoProfile -File scripts/mysql-test.ps1
```

The first two commands use isolated H2 databases. SchemaStartupTests boots the HTTP server on a random loopback port, reopens a populated test schema and checks production validation. The third needs local MySQL 8.4 binaries and free port 13317. It initializes a separate disposable MySQL data directory under ignored .local, generates credentials, runs the integration tests and shuts that instance down. It leaves its data directory for inspection. Do not set DESK_UPGRADE_TEST_PASSWORD or DESK_EPHEMERAL_TEST_PASSWORD during ordinary development. See target/surefire-reports and the test-generated target/openapi.json.

For Compose copy .env.example to .env, fill DB_PASSWORD, MYSQL_ROOT_PASSWORD and JWT_SECRET, choose a dedicated non-root DB_USERNAME and enable bootstrap for the first launch. Use the local cookie override for plain HTTP. Run `docker compose up --build -d`, then `docker compose logs backend`. Disable bootstrap, remove admin credentials from .env and run `docker compose up -d backend`. The internal database uses a separate named volume. Stop with `docker compose down`. Only port 8080 is bound to loopback. Check [health](http://localhost:8080/actuator/health). The backend CI workflow runs H2 and MySQL verification. For future cloud hosting use a private managed MySQL subnet, TLS ingress, managed secrets, least-privilege runtime grants and a controlled schema review. No cloud resources were provisioned.

## Security and access

POST login sets desk_refresh, an HttpOnly SameSite=Strict cookie scoped to /api/auth/refresh. Its family expires seven days after login. The server stores only SHA-256 digests of random refresh secrets. POST refresh requires the cookie and X-Desk: refresh. This non-simple header requires browser preflight across origins. Bearer endpoints never authenticate by cookie. The resource server validates HS256 signature, expiry, audience, issuer and session, then reloads current authorities. Tokens issued before this upgrade require a new login. Revocation, logout and deactivation take effect on subsequent protected requests. Password change revokes every session. Role changes apply immediately to existing sessions, including promotions.

For a future same-site browser client keep the access token in memory. Use Axios with credentials on login and refresh. Serialize refresh across requests and tabs. Retry once after a successful refresh. Replay of a consumed cookie invalidates the entire family, including the winner of a simultaneous rotation. A browser with different accounts shares one refresh cookie per host and path. Use isolated cookie jars for multi-role tests.

All /api/auth POSTs share 30 requests per remote address per fixed minute per process. Use a trusted gateway for distributed enforcement. Supply Content-Length for bodies. The request filter rejects chunked requests and declared lengths above 64 KiB. Never send secrets in query strings. API docs are public when explicitly enabled at [Swagger UI](http://localhost:8080/swagger-ui/index.html) and [OpenAPI](http://localhost:8080/v3/api-docs). Keep docs disabled on public servers.

|Capability|Employee|Engineer|Admin|
|---|---|---|---|
|Create, read own, comment, accept and cancel own|Yes|Yes|Yes|
|Read assigned, start, hold, resume, resolve|No|Own assignments|No|
|Read and post internal notes|No|Assigned only|Yes|
|All tickets, assignments, directory, policies, inventory changes, audit, analytics and reports|No|No|Yes|

## Workflow rules

|Action|From|To|Actor|
|---|---|---|---|
|Create|New|OPEN|Any authenticated user|
|Assign|OPEN|ASSIGNED|Admin or enabled automatic dispatch|
|Reassign|ASSIGNED, IN_PROGRESS, ON_HOLD, REOPENED|ASSIGNED|Admin, different eligible engineer|
|Start|ASSIGNED or REOPENED|IN_PROGRESS|Assignee|
|HOLD|IN_PROGRESS|ON_HOLD|Assignee|
|RESUME|ON_HOLD|IN_PROGRESS|Assignee|
|Resolve|IN_PROGRESS|RESOLVED|Assignee|
|CLOSE (accept)|RESOLVED|CLOSED|Creator|
|REOPEN|RESOLVED|REOPENED|Creator, original engineer must still be eligible|
|CANCEL|OPEN or ASSIGNED|CANCELLED|Creator|

CLOSED and CANCELLED are terminal. Edit is limited to OPEN. The ticket stores its current resolution. Reopening clears that text. Activity preserves state changes and hold reasons. The public number INC-{id} uses the identity PK. Version guards simultaneous writes. A workflow conflict returns 409.

Dispatch considers active, available engineers below capacity. Missing profiles default to five slots and no skills. Active means assigned, in progress, on hold or reopened. Score is the rounded sum of 40 for matching the ticket category as a skill, 15 for matching specialty, 25 times free capacity fraction, up to ten years of experience doubled for CRITICAL, and up to ten points for timely resolutions after five measured completions. Equal scores sort by ascending ID. Recommendations are advisory. Assignment locks the user and checks eligibility again.

SLA operates 24/7 in UTC. First start counts as response. Deadlines use priority policy at creation. Editing priority recalculates from creation. Holding and reassignment keep deadlines running. Reopening resets both clocks and clears current resolution. Existing pre-upgrade tickets without deadlines remain unmeasured. The monitor records risk within ten minutes and breach at or after due time for still-outstanding work. A unique event key includes ticket, deadline kind, instant and severity.

## Shared request rules

JSON examples show field types. Fields shown are required unless marked optional below. IDs are positive integer row identifiers except session UUIDs. Unknown body fields and numeric enum ordinals fail validation. For a body send Content-Type application/json. Any means authenticated, creator means the ticket author, participant means a permitted reader subject to workflow checks. Examples use Bash curl with TOKEN set locally. Independent response examples use illustrative IDs, dates and redacted tokens. Missing query parameters mean no query string is required.

* Registration requires a nonblank name up to 100 characters, valid email up to 255 and password of 8–72 characters with at most 72 UTF-8 bytes. Login requires the email and nonblank password within that byte limit. Roles are ADMIN, EMPLOYEE or ENGINEER.
* Ticket title and description are nonblank strings up to 150 and 4000. Priority is LOW, MEDIUM, HIGH or CRITICAL. Optional category is an active uppercase code defaulting to OTHER. Optional assetId is an integer for an asset assigned to the creator. Assignment requires positive engineerId. Resolution is nonblank up to 4000.
* User and ticket list query options are page (0–100000), size (1–100, default 20), direction (asc or default desc), sort (id by default, createdAt, user name or ticket title/updatedAt). Tickets also accept status, priority and q (title substring or INC-number up to 150). Other paged lists accept zero-based page with fixed 50 rows. History with no page parameter uses the limit stated on that operation.
* Inventory types are LAPTOP, DESKTOP, ROUTER, SWITCH, PRINTER, SERVER, MONITOR, FIREWALL and OTHER. Optional manufacturer/model strings up to 100, unique serialNumber up to 120, location up to 150, departmentId, purchased and warranty ISO dates and nonnegative cost decimal(14,2). Warranty cannot precede purchase. ASSIGN requires AVAILABLE, TRANSFER requires ASSIGNED. Both need active ownerId. RETURN clears an assignment or maintenance. MAINTENANCE clears owner and requires note up to 1000 and engineerId. Optional cost, maintenanceDate (today or earlier), ticketId for the same asset. RETIRE requires an unassigned asset and is terminal.
* Errors include 400 validation, 401 missing or invalid credentials, 403 access denied, 404 missing resources, 409 uniqueness or state conflicts, 413 body limits, 415 unsupported media, 429 throttling and 500 unexpected errors. Responses include X-Correlation-ID. The fieldErrors map is populated for DTO validation.

## Analytics and reports

All analytics routes except personal summary require ADMIN. Filters are optional fromDate and toDate (inclusive ISO dates, default last 30 days, maximum 366 days), departmentId, engineerId, status, priority, category, assetType and grouping DAY, WEEK or MONTH. The time window is UTC midnight inclusive to the next midnight exclusive. Groups begin Monday or the first day of the month. Trends fill gaps with zero. Ticket cohorts use creation time. Resolutions use latest resolvedAt inside that cohort and range. Breach and reopening trends count matching activity events within the cohort. The at_risk metric counts each active ticket once if an outstanding response or resolution deadline falls in the next ten minutes. A ticket can have an overdue response and a resolution approaching its deadline. Backlog excludes resolved, closed and cancelled. Response and resolution means use whole elapsed minutes from original creation for non-null timestamps. Grouped minutes use integer division. Resolution rate is 100 × rows with resolvedAt / total. Compliance is 100 × rows meeting both deadlines / completed rows with response deadlines. Empty denominators return zero. Breached counts noncancelled tickets past either deadline, including pending work. Late completion may count even if a scheduled scan missed it. Active engineer count is global. Asset metrics are current snapshots scoped by department and type, with warranties due today through 30 days ahead. Incident frequency counts linked tickets by tag.

Report bodies require reportType, format, fromDate and toDate. Other ticket filters are optional. Inventory is a snapshot and maintenance uses service dates. Asset reports reject ticket-specific filters. Audit accepts only dates. Preview shows up to 25 records. More than 1000 rows or 366 days fails with 400. Transactions for report SQL have a 20-second timeout. PDF, XLSX and CSV downloads use application/pdf, application/vnd.openxmlformats-officedocument.spreadsheetml.sheet and text/csv;charset=UTF-8. Content-Disposition is attachment with an enum-derived filename. In Postman select Send and Download. Use the [demo script](docs/PROJECT_DEMO_SCRIPT.md), [request flows](docs/REQUEST_FLOW.md), [learning guide](docs/LEARNING_GUIDE.md), [interview questions](docs/INTERVIEW_PREPARATION.md), [revision plan](docs/PLACEMENT_REVISION_PLAN.md) and [limitations](docs/KNOWN_LIMITATIONS.md).

## Endpoint reference

### POST auth/register

Create an employee. Supplying role fails. Public.

`POST http://localhost:8080/api/auth/register`

No path parameters. No query parameters.

Request body (application/json)
```json
{"name":"Sam","email":"sam@example.org","password":"example-only"}
```

Success 201
```json
{"id":2,"name":"Sam","email":"sam@example.org","role":"EMPLOYEE","createdAt":"2026-12-16T10:00:00"}
```

Possible errors include 400, 401, 409, 413, 415, 429, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/auth/register","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/auth/register' -H 'Content-Type: application/json' -d '{"name":"Sam","email":"sam@example.org","password":"example-only"}'
```

### POST auth/login

Exchange credentials for a bearer token. Public.

`POST http://localhost:8080/api/auth/login`

No path parameters. No query parameters.

Request body (application/json)
```json
{"email":"sam@example.org","password":"example-only"}
```

Success 200
```json
{"accessToken":"REDACTED","expiresIn":900}
```

Possible errors include 400, 401, 409, 413, 415, 429, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/auth/login","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/auth/login' -c cookies.txt -H 'Content-Type: application/json' -d '{"email":"sam@example.org","password":"example-only"}'
```

### GET auth/me

Read your profile. Access for **any** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/auth/me`

No path parameters. No query parameters.

No request body required.

Success 200
```json
{"id":2,"name":"Sam","email":"sam@example.org","role":"EMPLOYEE","createdAt":"2026-12-16T10:00:00"}
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/auth/me","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/auth/me' -H "Authorization: Bearer $TOKEN"
```

### GET users

List accounts. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/users`

No path parameters. Optional list filters above.

No request body required.

Success 200
```json
{"items":[{"id":2,"name":"Sam","email":"sam@example.org","role":"EMPLOYEE","createdAt":"2026-12-16T10:00:00"}],"total":1,"page":0,"size":20}
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/users","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/users' -H "Authorization: Bearer $TOKEN"
```

### GET users/engineers

List engineers including busy ones. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/users/engineers`

No path parameters. Optional list filters above.

No request body required.

Success 200
```json
{"items":[{"id":3,"name":"Lee","email":"lee@example.org","role":"ENGINEER","createdAt":"2026-12-16T10:00:00"}],"total":1,"page":0,"size":20}
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/users/engineers","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/users/engineers' -H "Authorization: Bearer $TOKEN"
```

### PATCH users/{id}/role

Change role. Preserve the last admin and active assignments. Access for **admin** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/users/{id}/role`

Path parameter id is the user ID. No query parameters.

Request body (application/json)
```json
{"role":"ENGINEER"}
```

Success 200
```json
{"id":3,"name":"Lee","email":"lee@example.org","role":"ENGINEER","createdAt":"2026-12-16T10:00:00"}
```

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/users/3/role","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/users/3/role' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"role":"ENGINEER"}'
```

### POST tickets

Report an issue as yourself. Access for **any** with Authorization: Bearer <token>.

`POST http://localhost:8080/api/tickets`

No path parameters. No query parameters.

Request body (application/json)
```json
{"title":"VPN","description":"Connection times out","priority":"HIGH"}
```

Success 201
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"OPEN","createdBy":2,"assignedTo":null,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":0,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":null,"firstResponse":null,"responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}
```

Possible errors include 400, 401, 403, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":400,"error":"Bad Request","message":"Invalid request","path":"/api/tickets","code":"BAD_REQUEST","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/tickets' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"title":"VPN","description":"Connection times out","priority":"HIGH"}'
```

### GET tickets

List all tickets. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets`

No path parameters. Optional list filters above.

No request body required.

Success 200
```json
{"items":[{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"OPEN","createdBy":2,"assignedTo":null,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":0,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":null,"firstResponse":null,"responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}],"total":1,"page":0,"size":20}
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/tickets","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets' -H "Authorization: Bearer $TOKEN"
```

### GET tickets/me

List tickets you created. Access for **any** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets/me`

No path parameters. Optional list filters above.

No request body required.

Success 200
```json
{"items":[{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"OPEN","createdBy":2,"assignedTo":null,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":0,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":null,"firstResponse":null,"responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}],"total":1,"page":0,"size":20}
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/tickets/me","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets/me' -H "Authorization: Bearer $TOKEN"
```

### GET tickets/assigned

List your assignments including resolved work. Access for **engineer** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets/assigned`

No path parameters. Optional list filters above.

No request body required.

Success 200
```json
{"items":[{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"ASSIGNED","createdBy":2,"assignedTo":3,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":1,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":"2026-12-16T10:01:00Z","firstResponse":null,"responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}],"total":1,"page":0,"size":20}
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/tickets/assigned","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets/assigned' -H "Authorization: Bearer $TOKEN"
```

### GET tickets/{id}

Read as creator, assigned engineer or admin. Access for **any** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets/{id}`

Path parameter id is the ticket ID. No query parameters.

No request body required.

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"RESOLVED","createdBy":2,"assignedTo":3,"resolution":"Renewed certificate","createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":"2026-12-16T10:01:00Z","version":3,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":"2026-12-16T10:01:00Z","firstResponse":"2026-12-16T10:01:00Z","responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}
```

Possible errors include 400, 401, 403, 404, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/tickets/1","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets/1' -H "Authorization: Bearer $TOKEN"
```

### PATCH tickets/{id}/assign

Assign an OPEN ticket to an engineer. Access for **admin** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/tickets/{id}/assign`

Path parameter id is the ticket ID. No query parameters.

Request body (application/json)
```json
{"engineerId":3}
```

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"ASSIGNED","createdBy":2,"assignedTo":3,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":1,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":"2026-12-16T10:01:00Z","firstResponse":null,"responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}
```

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/tickets/1/assign","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/tickets/1/assign' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"engineerId":3}'
```

### PATCH tickets/{id}/start

Start your ASSIGNED ticket. Access for **engineer** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/tickets/{id}/start`

Path parameter id is the ticket ID. No query parameters.

No request body required.

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"IN_PROGRESS","createdBy":2,"assignedTo":3,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":2,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":"2026-12-16T10:01:00Z","firstResponse":"2026-12-16T10:01:00Z","responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}
```

Possible errors include 400, 401, 403, 404, 409, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/tickets/1/start","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/tickets/1/start' -H "Authorization: Bearer $TOKEN"
```

### PATCH tickets/{id}/resolve

Resolve your IN_PROGRESS ticket. Access for **engineer** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/tickets/{id}/resolve`

Path parameter id is the ticket ID. No query parameters.

Request body (application/json)
```json
{"resolution":"Renewed certificate"}
```

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"RESOLVED","createdBy":2,"assignedTo":3,"resolution":"Renewed certificate","createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":"2026-12-16T10:01:00Z","version":3,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":"2026-12-16T10:01:00Z","firstResponse":"2026-12-16T10:01:00Z","responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}
```

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/tickets/1/resolve","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/tickets/1/resolve' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"resolution":"Renewed certificate"}'
```

### GET dashboard/stats

Count tickets per state. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/dashboard/stats`

No path parameters. No query parameters.

No request body required.

Success 200
```json
{"open":0,"assigned":0,"inProgress":0,"resolved":1}
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/dashboard/stats","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/dashboard/stats' -H "Authorization: Bearer $TOKEN"
```

### POST auth/refresh

Rotate a single-use refresh cookie. Replaying it revokes the family. Send desk_refresh and X-Desk: refresh.

`POST http://localhost:8080/api/auth/refresh`

No path parameters. No query parameters.

No request body required.

Success 200
```json
{"accessToken":"REDACTED","expiresIn":900}
```

Possible errors include 400, 401, 403, 409, 429, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/auth/refresh","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/auth/refresh' -b cookies.txt -c cookies.txt -H 'X-Desk: refresh'
```

### POST auth/logout

Revoke the caller session and clear the cookie. Optional boolean all defaults false. Access for **any** with Authorization: Bearer <token>.

`POST http://localhost:8080/api/auth/logout`

No path parameters. Query example `?all=false`.

No request body required.

Success 204 with no body.

Possible errors include 400, 401, 403, 409, 429, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/auth/logout","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/auth/logout?all=false' -H "Authorization: Bearer $TOKEN"
```

### GET auth/sessions

List your active session families. Access for **any** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/auth/sessions`

No path parameters. No query parameters.

No request body required.

Success 200
```json
[{"id":"882c5f40-c133-4742-9206-99a39b70fbd0","created_at":"2026-12-16T10:01:00Z","expires_at":"2026-12-23T10:01:00Z"}]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/auth/sessions","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/auth/sessions' -H "Authorization: Bearer $TOKEN"
```

### DELETE auth/sessions/{id}

Revoke your own UUID session. Unknown and unrelated IDs have no effect. Access for **any** with Authorization: Bearer <token>.

`DELETE http://localhost:8080/api/auth/sessions/{id}`

Path parameter id is the session UUID. No query parameters.

No request body required.

Success 204 with no body.

Possible errors include 400, 401, 403, 404, 409, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":400,"error":"Bad Request","message":"Invalid request","path":"/api/auth/sessions/882c5f40-c133-4742-9206-99a39b70fbd0","code":"BAD_REQUEST","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X DELETE 'http://localhost:8080/api/auth/sessions/882c5f40-c133-4742-9206-99a39b70fbd0' -H "Authorization: Bearer $TOKEN"
```

### POST auth/password

Verify current password and revoke all sessions. Both strings required, next follows registration length. Access for **any** with Authorization: Bearer <token>.

`POST http://localhost:8080/api/auth/password`

No path parameters. No query parameters.

Request body (application/json)
```json
{"current":"example-only","next":"changed-example"}
```

Success 204 with no body.

Possible errors include 400, 401, 403, 409, 413, 415, 429, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/auth/password","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/auth/password' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"current":"example-only","next":"changed-example"}'
```

### GET tickets/{id}/recommendations

Rank eligible engineers for a ticket. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets/{id}/recommendations`

Path parameter id is the ticket ID. No query parameters.

No request body required.

Success 200
```json
[{"id":3,"name":"Lee","matchingSkills":"VPN","workload":0,"remaining":5,"score":82,"explanation":"Skill match, specialist, 2 years, 5 free slots, history +0"}]
```

Possible errors include 400, 401, 403, 404, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/tickets/1/recommendations","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets/1/recommendations' -H "Authorization: Bearer $TOKEN"
```

### PATCH tickets/{id}/reassign

Move active work to a different eligible engineer and reset status to ASSIGNED. Access for **admin** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/tickets/{id}/reassign`

Path parameter id is the ticket ID. No query parameters.

Request body (application/json)
```json
{"engineerId":3}
```

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"ASSIGNED","createdBy":2,"assignedTo":3,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":1,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":"2026-12-16T10:01:00Z","firstResponse":null,"responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}
```

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/tickets/1/reassign","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/tickets/1/reassign' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"engineerId":3}'
```

### PATCH tickets/{id}

Edit OPEN ticket details. Preserve the original assetId. Access for **creator** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/tickets/{id}`

Path parameter id is the ticket ID. No query parameters.

Request body (application/json)
```json
{"title":"VPN","description":"Connection times out","priority":"HIGH"}
```

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"OPEN","createdBy":2,"assignedTo":null,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":0,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":null,"firstResponse":null,"responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":null,"holdReason":null,"cancellationReason":null,"reopenReason":null}
```

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/tickets/1","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/tickets/1' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"title":"VPN","description":"Connection times out","priority":"HIGH"}'
```

### PATCH tickets/{id}/action

Use the transition matrix. reason is required for HOLD, REOPEN and CANCEL, up to 1000 characters. Access for **participant** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/tickets/{id}/action`

Path parameter id is the ticket ID. No query parameters.

Request body (application/json)
```json
{"action":"CLOSE"}
```

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"CLOSED","createdBy":2,"assignedTo":3,"resolution":"Renewed certificate","createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":"2026-12-16T10:01:00Z","version":4,"number":"INC-1","category":"OTHER","departmentId":null,"assetId":null,"reason":null,"assignedAt":"2026-12-16T10:01:00Z","firstResponse":"2026-12-16T10:01:00Z","responseDue":"2026-12-16T10:31:00Z","resolutionDue":"2026-12-16T14:01:00Z","closedAt":"2026-12-16T10:01:00Z","holdReason":null,"cancellationReason":null,"reopenReason":null}
```

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/tickets/1/action","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/tickets/1/action' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"action":"CLOSE"}'
```

### GET tickets/{id}/history

Read up to 50 activities per page. Internal notes only for admin and current assigned engineer. Access for **participant** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets/{id}/history`

Path parameter id is the ticket ID. Query example `?page=0`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 404, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/tickets/1/history","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets/1/history?page=0' -H "Authorization: Bearer $TOKEN"
```

### POST tickets/{id}/comments

Post nonblank text up to 2000 characters. Optional boolean internal defaults false and requires admin or assigned engineer. Access for **participant** with Authorization: Bearer <token>.

`POST http://localhost:8080/api/tickets/{id}/comments`

Path parameter id is the ticket ID. No query parameters.

Request body (application/json)
```json
{"text":"Issue reproduced","internal":false}
```

Success 204 with no body.

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/tickets/1/comments","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/tickets/1/comments' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"text":"Issue reproduced","internal":false}'
```

### GET work/catalogue

List SKILL or CATEGORY codes. kind is required. Access for **any** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/work/catalogue`

No path parameters. Query example `?kind=CATEGORY`.

No request body required.

Success 200
```json
[{"code":"VPN","active":true}]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":400,"error":"Bad Request","message":"Invalid request","path":"/api/work/catalogue","code":"BAD_REQUEST","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/work/catalogue?kind=CATEGORY' -H "Authorization: Bearer $TOKEN"
```

### PUT admin/catalogue

Create or toggle CATEGORY or SKILL. Use 1–50 uppercase letters, digits or underscore starting with a letter. OTHER category stays active. Access for **admin** with Authorization: Bearer <token>.

`PUT http://localhost:8080/api/admin/catalogue`

No path parameters. No query parameters.

Request body (application/json)
```json
{"kind":"CATEGORY","code":"TELEPHONY","active":true}
```

Success 204 with no body.

Possible errors include 400, 401, 403, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":400,"error":"Bad Request","message":"Invalid request","path":"/api/admin/catalogue","code":"BAD_REQUEST","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PUT 'http://localhost:8080/api/admin/catalogue' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"kind":"CATEGORY","code":"TELEPHONY","active":true}'
```

### GET admin/departments

List departments including inactive units. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/admin/departments`

No path parameters. No query parameters.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/admin/departments","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/admin/departments' -H "Authorization: Bearer $TOKEN"
```

### POST admin/departments

Create or supply optional numeric id to update. Unique name up to 100, code up to 32, optional description up to 500. Access for **admin** with Authorization: Bearer <token>.

`POST http://localhost:8080/api/admin/departments`

No path parameters. No query parameters.

Request body (application/json)
```json
{"name":"Operations","code":"OPS","active":true}
```

Success 204 with no body.

Possible errors include 400, 401, 403, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/admin/departments","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/admin/departments' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"name":"Operations","code":"OPS","active":true}'
```

### GET admin/people

Directory and engineer profiles. Optional departmentId and page. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/admin/people`

No path parameters. Query example `?page=0`.

No request body required.

Success 200
```json
[{"role":"ENGINEER","name":"Lee","id":3,"active":true,"department_id":1,"skills":"VPN","specialty":"VPN","capacity":5,"experience":2,"available":true}]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/admin/people","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/admin/people?page=0' -H "Authorization: Bearer $TOKEN"
```

### PATCH admin/people/{id}

Set active and optional departmentId. Omission clears membership. Protect final active admin and assigned engineers. Access for **admin** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/admin/people/{id}`

Path parameter id is the user ID. No query parameters.

Request body (application/json)
```json
{"active":true,"departmentId":1}
```

Success 204 with no body.

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/admin/people/2","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/admin/people/2' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"active":true,"departmentId":1}'
```

### PUT admin/engineers/{id}

Set profile for an engineer. Comma-separated active skill codes up to 500, specialty up to 60, capacity 1–100, experience 0–80 years. Access for **admin** with Authorization: Bearer <token>.

`PUT http://localhost:8080/api/admin/engineers/{id}`

Path parameter id is the user ID. No query parameters.

Request body (application/json)
```json
{"skills":"VPN,NETWORKING","specialty":"VPN","capacity":5,"experience":2,"available":true}
```

Success 204 with no body.

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/admin/engineers/3","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PUT 'http://localhost:8080/api/admin/engineers/3' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"skills":"VPN,NETWORKING","specialty":"VPN","capacity":5,"experience":2,"available":true}'
```

### PATCH work/availability

Change your own availability. Required boolean available. Access for **engineer** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/work/availability`

No path parameters. Query example `?available=true`.

No request body required.

Success 204 with no body.

Possible errors include 400, 401, 403, 409, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/work/availability","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/work/availability?available=true' -H "Authorization: Bearer $TOKEN"
```

### GET admin/policies

List all four priority targets in minutes. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/admin/policies`

No path parameters. No query parameters.

No request body required.

Success 200
```json
[{"priority":"LOW","response_minutes":240,"resolution_minutes":2880},{"priority":"MEDIUM","response_minutes":120,"resolution_minutes":1440},{"priority":"HIGH","response_minutes":30,"resolution_minutes":240},{"priority":"CRITICAL","response_minutes":15,"resolution_minutes":120}]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/admin/policies","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/admin/policies' -H "Authorization: Bearer $TOKEN"
```

### PUT admin/policies

Update targets for a priority. Integer minutes 1–525600. Resolution must be at least response. Access for **admin** with Authorization: Bearer <token>.

`PUT http://localhost:8080/api/admin/policies`

No path parameters. No query parameters.

Request body (application/json)
```json
{"priority":"HIGH","responseMinutes":30,"resolutionMinutes":240}
```

Success 204 with no body.

Possible errors include 400, 401, 403, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":400,"error":"Bad Request","message":"Invalid request","path":"/api/admin/policies","code":"BAD_REQUEST","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PUT 'http://localhost:8080/api/admin/policies' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"priority":"HIGH","responseMinutes":30,"resolutionMinutes":240}'
```

### GET admin/escalations

Read SLA events newest first. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/admin/escalations`

No path parameters. Query example `?page=0`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/admin/escalations","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/admin/escalations?page=0' -H "Authorization: Bearer $TOKEN"
```

### POST admin/assets

Register or replace details with optional id. Required unique tag up to 64, name up to 120, type. See inventory rules. Access for **admin** with Authorization: Bearer <token>.

`POST http://localhost:8080/api/admin/assets`

No path parameters. No query parameters.

Request body (application/json)
```json
{"tag":"LT-042","name":"Support laptop","type":"LAPTOP","cost":68000,"warranty":"2027-12-16"}
```

Success 204 with no body.

Possible errors include 400, 401, 403, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/admin/assets","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/admin/assets' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"tag":"LT-042","name":"Support laptop","type":"LAPTOP","cost":68000,"warranty":"2027-12-16"}'
```

### GET work/assets

Admin sees all, employees see personal assets, engineers also see assets on assigned tickets. Optional q, status and page. Access for **any** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/work/assets`

No path parameters. Query example `?page=0`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/work/assets","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/work/assets?page=0' -H "Authorization: Bearer $TOKEN"
```

### PATCH admin/assets/{id}

Record an asset movement. See inventory rules. Access for **admin** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/admin/assets/{id}`

Path parameter id is the asset ID. No query parameters.

Request body (application/json)
```json
{"action":"ASSIGN","ownerId":2}
```

Success 204 with no body.

Possible errors include 400, 401, 403, 404, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/admin/assets/1","code":"CONFLICT","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/admin/assets/1' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"action":"ASSIGN","ownerId":2}'
```

### GET admin/assets/{id}/history

Latest 100 transfers and maintenance records. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/admin/assets/{id}/history`

Path parameter id is the asset ID. No query parameters.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 404, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/admin/assets/1/history","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/admin/assets/1/history' -H "Authorization: Bearer $TOKEN"
```

### GET admin/assets/{id}/incidents

Latest 100 linked incidents. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/admin/assets/{id}/incidents`

Path parameter id is the asset ID. No query parameters.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 404, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/admin/assets/1/incidents","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/admin/assets/1/incidents' -H "Authorization: Bearer $TOKEN"
```

### GET admin/audit

Filter by optional action prefix and page. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/admin/audit`

No path parameters. Query example `?action=LOGIN&page=0`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/admin/audit","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/admin/audit?action=LOGIN&page=0' -H "Authorization: Bearer $TOKEN"
```

### GET work/notifications

Your notification history, newest first. Access for **any** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/work/notifications`

No path parameters. Query example `?page=0`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/work/notifications","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/work/notifications?page=0' -H "Authorization: Bearer $TOKEN"
```

### GET work/notifications/unread

Count your unread notifications. Access for **any** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/work/notifications/unread`

No path parameters. No query parameters.

No request body required.

Success 200
```json
0
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/work/notifications/unread","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/work/notifications/unread' -H "Authorization: Bearer $TOKEN"
```

### PATCH work/notifications

Mark your own notification read. Omit optional notificationId to mark all. Access for **any** with Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/work/notifications`

No path parameters. Query example `?notificationId=1`.

No request body required.

Success 204 with no body.

Possible errors include 400, 401, 403, 409, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/work/notifications","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/work/notifications?notificationId=1' -H "Authorization: Bearer $TOKEN"
```

### GET work/summary

Lifetime assignment counts for engineers and authored counts otherwise. Access for **any** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/work/summary`

No path parameters. No query parameters.

No request body required.

Success 200
```json
{"total":1,"resolved":1,"responded":1}
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/work/summary","code":"UNAUTHORIZED","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/work/summary' -H "Authorization: Bearer $TOKEN"
```

### GET reports/types

Enumerate export strategies by report type. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/reports/types`

No path parameters. No query parameters.

No request body required.

Success 200
```json
["TICKET_SUMMARY","DETAILED_INCIDENT","ENGINEER_PERFORMANCE","ENGINEER_WORKLOAD","SLA_COMPLIANCE","SLA_ESCALATION","ASSET_INVENTORY","ASSET_MAINTENANCE","DEPARTMENT_PERFORMANCE","AUDIT_SECURITY","EXECUTIVE_SUMMARY"]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/reports/types","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/reports/types' -H "Authorization: Bearer $TOKEN"
```

### POST reports/preview

Preview first 25 rows of a valid export selection. Access for **admin** with Authorization: Bearer <token>.

`POST http://localhost:8080/api/reports/preview`

No path parameters. No query parameters.

Request body (application/json)
```json
{"reportType":"TICKET_SUMMARY","format":"PDF","fromDate":"2026-12-01","toDate":"2026-12-16"}
```

Success 200
```json
[{"label":"OPEN","amount":1}]
```

Possible errors include 400, 401, 403, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":400,"error":"Bad Request","message":"Invalid request","path":"/api/reports/preview","code":"BAD_REQUEST","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/reports/preview' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"reportType":"TICKET_SUMMARY","format":"PDF","fromDate":"2026-12-01","toDate":"2026-12-16"}'
```

### POST reports/download

Download a binary attachment. See report rules. Access for **admin** with Authorization: Bearer <token>.

`POST http://localhost:8080/api/reports/download`

No path parameters. No query parameters.

Request body (application/json)
```json
{"reportType":"TICKET_SUMMARY","format":"PDF","fromDate":"2026-12-01","toDate":"2026-12-16"}
```

Success 200 with binary attachment TICKET_SUMMARY.pdf for this request.

Possible errors include 400, 401, 403, 409, 413, 415, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/reports/download","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/reports/download' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"reportType":"TICKET_SUMMARY","format":"PDF","fromDate":"2026-12-01","toDate":"2026-12-16"}' -o TICKET_SUMMARY.pdf
```

### GET reports/history

List generation and preview audit records. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/reports/history`

No path parameters. Query example `?page=0`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/reports/history","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/reports/history?page=0' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/overview

Retrieve overview. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/overview`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
{"metrics":{"total":0,"completed":0,"response_minutes":0,"resolution_minutes":0,"backlog":0,"at_risk":0,"measured":0,"compliant":0,"breached":0,"assets":0,"maintenance":0,"expiring":0,"engineers":0,"resolutionRate":0,"slaCompliance":0,"OPEN":0,"ASSIGNED":0,"IN_PROGRESS":0,"ON_HOLD":0,"RESOLVED":0,"REOPENED":0,"CLOSED":0,"CANCELLED":0},"sla":[{"label":"Met","amount":0},{"label":"Missed","amount":0}],"status":[],"priority":[],"category":[],"departments":[],"assetStatus":[],"trends":[{"label":"2026-12-16","created":0,"resolved":0,"breaches":0,"reopened":0,"minutes":0}],"engineers":[],"incidents":[]}
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/overview","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/overview?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/ticket-trends

Retrieve ticket trends. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/ticket-trends`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[{"label":"2026-12-16","created":0,"resolved":0}]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/ticket-trends","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/ticket-trends?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/status-distribution

Retrieve status distribution. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/status-distribution`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/status-distribution","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/status-distribution?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/priority-distribution

Retrieve priority distribution. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/priority-distribution`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/priority-distribution","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/priority-distribution?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/category-distribution

Retrieve category distribution. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/category-distribution`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/category-distribution","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/category-distribution?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/engineer-performance

Retrieve engineer performance. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/engineer-performance`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/engineer-performance","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/engineer-performance?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/engineer-workload

Retrieve engineer workload. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/engineer-workload`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/engineer-workload","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/engineer-workload?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/sla-compliance

Retrieve sla compliance. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/sla-compliance`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/sla-compliance","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/sla-compliance?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/sla-trends

Retrieve sla trends. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/sla-trends`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[{"label":"2026-12-16","breaches":0}]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/sla-trends","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/sla-trends?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/departments

Retrieve departments. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/departments`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/departments","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/departments?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/asset-incidents

Retrieve asset incidents. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/asset-incidents`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/asset-incidents","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/asset-incidents?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/asset-status

Retrieve asset status. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/asset-status`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/asset-status","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/asset-status?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/resolution-trends

Retrieve resolution trends. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/resolution-trends`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[{"label":"2026-12-16","minutes":0}]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/resolution-trends","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/resolution-trends?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```

### GET analytics/reopening-trends

Retrieve reopening trends. Supports the analytics filters. Access for **admin** with Authorization: Bearer <token>.

`GET http://localhost:8080/api/analytics/reopening-trends`

No path parameters. Query example `?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY`.

No request body required.

Success 200
```json
[{"label":"2026-12-16","reopened":0}]
```

Possible errors include 400, 401, 403, 500. Example

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/analytics/reopening-trends","code":"FORBIDDEN","correlationId":"882c5f40-c133-4742-9206-99a39b70fbd0","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/analytics/reopening-trends?fromDate=2026-12-16&toDate=2026-12-16&grouping=DAY' -H "Authorization: Bearer $TOKEN"
```
