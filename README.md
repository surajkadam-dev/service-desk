# Secure IT Service Desk

An internal support queue gives employees a traceable way to report incidents, lets administrators dispatch them and records who resolved each one. The service tracks work. Engineers perform the repairs.

## Architecture

Java 21 · Spring Boot 4.1.3 · MVC · Security OAuth2 Resource Server · Jakarta Validation · Spring Data JPA · Hibernate · MySQL · Maven

```text
Postman -> servlet filters -> DispatcherServlet -> controllers
                               | validation        |
                               v                   v
                            advice            services -> entities
                                                   |
                                              repositories -> MySQL
```

Under src/main/java/com/servicedesk, config wires security and startup, security handles tokens and throttling, controller maps URLs, dto/{auth,user,ticket,dashboard} defines JSON, service coordinates transactions, entity and enums define state, repository handles persistence and exception formats failures. Configuration lives in src/main/resources and tests in src/test/java.

* users has generated id PK, name, unique email, password_hash, role, created_at and updated_at.
* tickets has generated id PK, title, description, priority, status, created_by_id FK, nullable assigned_to_id FK, resolution, created_at, updated_at, resolved_at and version. Both FKs point to users.id. One user can create or receive many tickets. No cascade deletes.

|Capability|Employee|Engineer|Admin|
|---|---|---|---|
|Profile, create, read own|Yes|Yes|Yes|
|Read assignments, start and resolve|No|Own assignments|No|
|Read all, assign, list users, change roles, statistics|No|No|Yes|

```text
OPEN --admin assigns--> ASSIGNED --assignee starts--> IN_PROGRESS --assignee resolves--> RESOLVED
```

Login uses AuthenticationManager → DAO provider → email lookup → BCrypt comparison → HS256 access token. Resource Server checks signature, issuer, audience and expiry. The numeric subject identifies the user for a fresh role lookup. Method checks restrict actions and Ticket checks ownership. No role or email is issued in the JWT.

## Windows setup

Install JDK 21, MySQL listening on 3307 and optionally IntelliJ and Postman. Use the included wrapper. From a MySQL session with schema privileges run

```sql
CREATE DATABASE IF NOT EXISTS service_desk CHARACTER SET utf8mb4;
```

Use a dedicated account limited to this schema. Back up existing data before development startup. Development uses Hibernate update and requires DDL privileges. Production uses SPRING_PROFILES_ACTIVE=prod and validates an already provisioned schema. Review DDL and apply migrations separately.

In PowerShell 7 from D:\service-desk run

```powershell
$env:DB_USERNAME = Read-Host 'Database user'
$env:DB_PASSWORD = Read-Host 'Database password' -MaskInput
$env:JWT_SECRET = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:ADMIN_ENABLED = 'true'
$env:ADMIN_EMAIL = Read-Host 'New administrator email'
$env:ADMIN_PASSWORD = Read-Host 'New administrator password' -MaskInput
.\mvnw.cmd spring-boot:run
```

Use a unique strong admin password meeting registration rules. Stop with Ctrl+C after successful initialization. Existing admins are unchanged. An occupied ordinary email fails startup. Then run

```powershell
Remove-Item Env:ADMIN_ENABLED,Env:ADMIN_EMAIL,Env:ADMIN_PASSWORD
.\mvnw.cmd spring-boot:run
```

Keep the Base64 key private and stable across instances. Regenerating it invalidates tokens. Optional DB_URL defaults to jdbc:mysql://localhost:3307/service_desk, JWT_ISSUER to service-desk, JWT_AUDIENCE to desk-api and JWT_EXPIRATION to 900 seconds (1–3600). ADMIN_ENABLED defaults off. IntelliJ users can open pom.xml, select SDK 21 and the Maven wrapper, reload Maven and run ServiceDeskApplication with the same variables in an unshared run configuration.

## Tests and demonstration

```powershell
.\mvnw.cmd clean test
.\mvnw.cmd clean verify
```

JUnit Jupiter, Mockito and MockMvc exercise the service against H2 in MySQL mode. Inspect target/surefire-reports. Boot manages the Jupiter version. H2 cannot certify MySQL collation or locking.

Import both JSON files from docs/postman. Select Local Desk and fill the six local values with the bootstrap credentials and two fresh email/password pairs. Use JSON-safe values for raw variable substitution. Keep tokens local and clear them after testing. Run the collection in order.

1. Bootstrap once and disable bootstrap.
2. Register the employee.
3. Register the future engineer and capture engineerId.
4. Log in as admin.
5. Promote the second user to ENGINEER.
6. Log in as employee.
7. Create a ticket and capture ticketId.
8. Log in as admin again.
9. Assign to engineerId.
10. Log in as engineer and inspect assignments.
11. Start work.
12. Resolve with a note.
13. Log in again as employee.
14. Verify RESOLVED.
15. Expect 403 listing users as employee and 401 reading a profile without a token. Inspect the remaining lists and statistics.

## Operational limits and next steps

Use HTTPS outside localhost. Explicit bearer headers allow stateless operation with CSRF disabled. No cross-origin frontend is configured. BCrypt cost 12. No refresh, forced logout, MFA, password recovery or audit trail. Discard tokens on logout. A stolen token follows subsequent promotions until expiry. Duplicate registration reveals email availability. Login and registration share 30 requests per remote address per fixed minute per process. A reverse proxy may combine clients. Add trusted edge throttling and distributed counters before scaling. Add reviewed Flyway migrations, MySQL concurrency tests, audit history and revocation before production. No reassignment or reopening.

## API contract

Examples are independent snapshots. Replace IDs and set TOKEN in a Bash shell for curl. Public calls omit authentication. Any means all three roles. All shown body fields are required, unknown fields are rejected. Send application/json for bodies. IDs are positive integers. Dates on profiles are server-local and ticket times are UTC. Nullable ticket fields are assignedTo, resolution and resolvedAt.

* name is a nonblank string up to 100 characters. email is a valid nonblank email string up to 255 characters. Passwords are nonblank strings up to 72 UTF-8 bytes, minimum eight characters on registration.
* role is ADMIN, ENGINEER or EMPLOYEE. engineerId is a positive integer. title, description and resolution are nonblank strings limited to 150, 4000 and 4000 characters respectively. priority is LOW, MEDIUM, HIGH or CRITICAL.
* List options are optional query parameters page (integer 0–100000, default 0), size (1–100, default 20), sort (id by default, also createdAt and either name for users or title and updatedAt for tickets), direction (asc or default desc). Ticket lists also accept priority and status from the lifecycle. Example `?page=0&size=10&sort=createdAt&direction=desc&priority=HIGH&status=OPEN`.
* Shared errors include 400 for invalid input, 401 for missing or rejected credentials, 403 for denied access, 404 for missing resources, 409 for uniqueness, workflow and concurrency conflicts, 415 for unsupported body media, 429 for throttling and 500 for unexpected errors. Validation can populate fieldErrors with field-to-message pairs.

### POST auth/register

Create an employee. Supplying role fails. Access requires no authentication. 

`POST http://localhost:8080/api/auth/register`

No path parameters. No query parameters.

Request body
```json
{"name":"Sam","email":"sam@example.org","password":"example-only"}
```

Success 201
```json
{"id":2,"name":"Sam","email":"sam@example.org","role":"EMPLOYEE","createdAt":"2026-12-16T10:00:00"}
```

Possible responses include 201, 400, 401, 429, 409, 415, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/auth/register","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/auth/register' -H 'Content-Type: application/json' -d '{"name":"Sam","email":"sam@example.org","password":"example-only"}'
```

### POST auth/login

Exchange credentials for a bearer token. Access requires no authentication. 

`POST http://localhost:8080/api/auth/login`

No path parameters. No query parameters.

Request body
```json
{"email":"sam@example.org","password":"example-only"}
```

Success 200
```json
{"accessToken":"REDACTED","expiresIn":900}
```

Possible responses include 200, 400, 401, 429, 409, 415, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/auth/login","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/auth/login' -H 'Content-Type: application/json' -d '{"email":"sam@example.org","password":"example-only"}'
```

### GET auth/me

Read your profile. Access requires any authenticated account. Use Authorization: Bearer <token>.

`GET http://localhost:8080/api/auth/me`

No path parameters. No query parameters.

No request body is required.

Success 200
```json
{"id":2,"name":"Sam","email":"sam@example.org","role":"EMPLOYEE","createdAt":"2026-12-16T10:00:00"}
```

Possible responses include 200, 400, 401, 403, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/auth/me","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/auth/me' -H "Authorization: Bearer $TOKEN"
```

### GET users

List accounts. Access requires the ADMIN role. Use Authorization: Bearer <token>.

`GET http://localhost:8080/api/users`

No path parameters. Supports the list options above.

No request body is required.

Success 200
```json
{"items":[{"id":2,"name":"Sam","email":"sam@example.org","role":"EMPLOYEE","createdAt":"2026-12-16T10:00:00"}],"total":1,"page":0,"size":20}
```

Possible responses include 200, 400, 401, 403, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/users","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/users' -H "Authorization: Bearer $TOKEN"
```

### GET users/engineers

List engineers including busy ones. Access requires the ADMIN role. Use Authorization: Bearer <token>.

`GET http://localhost:8080/api/users/engineers`

No path parameters. Supports the list options above.

No request body is required.

Success 200
```json
{"items":[{"id":3,"name":"Lee","email":"lee@example.org","role":"ENGINEER","createdAt":"2026-12-16T10:00:00"}],"total":1,"page":0,"size":20}
```

Possible responses include 200, 400, 401, 403, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/users/engineers","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/users/engineers' -H "Authorization: Bearer $TOKEN"
```

### PATCH users/{id}/role

Change role. Preserve the last admin and active assignments. Access requires the ADMIN role. Use Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/users/{id}/role`

Path parameter id is the user ID. No query parameters.

Request body
```json
{"role":"ENGINEER"}
```

Success 200
```json
{"id":3,"name":"Lee","email":"lee@example.org","role":"ENGINEER","createdAt":"2026-12-16T10:00:00"}
```

Possible responses include 200, 400, 401, 403, 404, 409, 415, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/users/3/role","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/users/3/role' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"role":"ENGINEER"}'
```

### POST tickets

Report an issue as yourself. Access requires any authenticated account. Use Authorization: Bearer <token>.

`POST http://localhost:8080/api/tickets`

No path parameters. No query parameters.

Request body
```json
{"title":"VPN","description":"Connection times out","priority":"HIGH"}
```

Success 201
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"OPEN","createdBy":2,"assignedTo":null,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":0}
```

Possible responses include 201, 400, 401, 403, 409, 415, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":400,"error":"Bad Request","message":"Invalid request","path":"/api/tickets","fieldErrors":{}}
```

```bash
curl -X POST 'http://localhost:8080/api/tickets' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"title":"VPN","description":"Connection times out","priority":"HIGH"}'
```

### GET tickets

List all tickets. Access requires the ADMIN role. Use Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets`

No path parameters. Supports the list options above.

No request body is required.

Success 200
```json
{"items":[{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"OPEN","createdBy":2,"assignedTo":null,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":0}],"total":1,"page":0,"size":20}
```

Possible responses include 200, 400, 401, 403, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/tickets","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets' -H "Authorization: Bearer $TOKEN"
```

### GET tickets/me

List tickets you created. Access requires any authenticated account. Use Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets/me`

No path parameters. Supports the list options above.

No request body is required.

Success 200
```json
{"items":[{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"OPEN","createdBy":2,"assignedTo":null,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":0}],"total":1,"page":0,"size":20}
```

Possible responses include 200, 400, 401, 403, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":401,"error":"Unauthorized","message":"Authentication required or invalid","path":"/api/tickets/me","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets/me' -H "Authorization: Bearer $TOKEN"
```

### GET tickets/assigned

List your assignments including resolved work. Access requires the ENGINEER role. Use Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets/assigned`

No path parameters. Supports the list options above.

No request body is required.

Success 200
```json
{"items":[{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"ASSIGNED","createdBy":2,"assignedTo":3,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":1}],"total":1,"page":0,"size":20}
```

Possible responses include 200, 400, 401, 403, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/tickets/assigned","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets/assigned' -H "Authorization: Bearer $TOKEN"
```

### GET tickets/{id}

Read as creator, assigned engineer or admin. Access requires any authenticated account. Use Authorization: Bearer <token>.

`GET http://localhost:8080/api/tickets/{id}`

Path parameter id is the ticket ID. No query parameters.

No request body is required.

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"RESOLVED","createdBy":2,"assignedTo":3,"resolution":"Renewed certificate","createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":"2026-12-16T10:01:00Z","version":3}
```

Possible responses include 200, 400, 401, 403, 404, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/tickets/1","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/tickets/1' -H "Authorization: Bearer $TOKEN"
```

### PATCH tickets/{id}/assign

Assign an OPEN ticket to an engineer. Access requires the ADMIN role. Use Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/tickets/{id}/assign`

Path parameter id is the ticket ID. No query parameters.

Request body
```json
{"engineerId":3}
```

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"ASSIGNED","createdBy":2,"assignedTo":3,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":1}
```

Possible responses include 200, 400, 401, 403, 404, 409, 415, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/tickets/1/assign","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/tickets/1/assign' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"engineerId":3}'
```

### PATCH tickets/{id}/start

Start your ASSIGNED ticket. Access requires the ENGINEER role. Use Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/tickets/{id}/start`

Path parameter id is the ticket ID. No query parameters.

No request body is required.

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"IN_PROGRESS","createdBy":2,"assignedTo":3,"resolution":null,"createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":null,"version":2}
```

Possible responses include 200, 400, 401, 403, 404, 409, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/tickets/1/start","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/tickets/1/start' -H "Authorization: Bearer $TOKEN"
```

### PATCH tickets/{id}/resolve

Resolve your IN_PROGRESS ticket. Access requires the ENGINEER role. Use Authorization: Bearer <token>.

`PATCH http://localhost:8080/api/tickets/{id}/resolve`

Path parameter id is the ticket ID. No query parameters.

Request body
```json
{"resolution":"Renewed certificate"}
```

Success 200
```json
{"id":1,"title":"VPN","description":"Connection times out","priority":"HIGH","status":"RESOLVED","createdBy":2,"assignedTo":3,"resolution":"Renewed certificate","createdAt":"2026-12-16T10:01:00Z","updatedAt":"2026-12-16T10:01:00Z","resolvedAt":"2026-12-16T10:01:00Z","version":3}
```

Possible responses include 200, 400, 401, 403, 404, 409, 415, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":409,"error":"Conflict","message":"Data or workflow conflict","path":"/api/tickets/1/resolve","fieldErrors":{}}
```

```bash
curl -X PATCH 'http://localhost:8080/api/tickets/1/resolve' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"resolution":"Renewed certificate"}'
```

### GET dashboard/stats

Count tickets per state. Access requires the ADMIN role. Use Authorization: Bearer <token>.

`GET http://localhost:8080/api/dashboard/stats`

No path parameters. No query parameters.

No request body is required.

Success 200
```json
{"open":0,"assigned":0,"inProgress":0,"resolved":1}
```

Possible responses include 200, 400, 401, 403, 500. Example failure

```json
{"timestamp":"2026-12-16T11:00:00Z","status":403,"error":"Forbidden","message":"Access denied","path":"/api/dashboard/stats","fieldErrors":{}}
```

```bash
curl -X GET 'http://localhost:8080/api/dashboard/stats' -H "Authorization: Bearer $TOKEN"
```

## Study materials

Read [the learning guide](docs/LEARNING_GUIDE.md), follow [request execution](docs/REQUEST_FLOW.md) and practice [58 interview questions](docs/INTERVIEW_PREPARATION.md).

Spring Boot 4.1.3 manages JUnit Jupiter 6.0.3. Pinning 5.14.3 produced a NoSuchMethodError for ExtensionContext.Store.computeIfAbsent in the Spring test extension. The project therefore retains the managed version and uses the Jupiter programming model.

## Review inventory

Paths below are relative to com/servicedesk for Java sources. The workspace started without Git metadata.

**Added**

* config/Bootstrap.java, controller/DeskController.java
* dto/Listing.java, dto/auth/Login.java, dto/dashboard/Stats.java, dto/ticket/TicketData.java, dto/user/RoleRequest.java
* entity/Ticket.java, enums/TicketPriority.java, enums/TicketStatus.java, repository/TicketRepository.java
* security/AuthLimit.java, security/Tokens.java, service/Accounts.java, service/TicketService.java
* src/main/resources/application-prod.properties and test class DomainTests.java
* README.md, docs/LEARNING_GUIDE.md, docs/REQUEST_FLOW.md, docs/INTERVIEW_PREPARATION.md, docs/postman/Desk.postman_collection.json and docs/postman/Local.postman_environment.json

**Modified**

* .gitignore, pom.xml, src/main/resources/application.properties
* ServiceDeskApplication.java, config/SecurityConfig.java, controller/AuthController.java, entity/User.java, exception/GlobalExceptionHandler.java, repository/UserRepository.java
* Test class ServiceDeskApplicationTests.java
