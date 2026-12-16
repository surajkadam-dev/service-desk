# Backend 2.0 delivery record

Base commit 3a2c6f3. The restored first version passed all seven tests before adding backend revisions. Prior browser work was archived outside the active source tree under ignored .local. No frontend dependencies, services or build jobs are included in this delivery.

|Phase|Change and code locations|Storage and API effects|Verification|
|---|---|---|---|
|1 · Foundation|pom.xml, entity mappings, SchemaCompatibility, ReferenceData and application profiles|Hibernate local update, production validation, preserved reference settings.|Test databases only. Development records untouched.|
|2 · Security|AuthController, Accounts, Sessions, SecurityConfig, Tokens|Session and digest rows. Reuse revocation, logout, account controls and password change.|Concurrent rotation, expiry, malformed signature, cookie and header checks, owner-scoped revocation and deactivation.|
|3 · Workflow|Ticket, TicketData, TicketRepository, TicketService, DeskController, Management|Department membership, profiles, categories, expanded states, versioned transitions and scoped search.|MockMvc workflow, reopen, hold, close, ownership and role rules.|
|4 · Routing and SLA|Dispatch, Timeline, Journal|Capacity and historical performance, configurable policy minutes, unique escalation events.|Rank tests, simultaneous one-slot race, deadline assertion and repeat monitoring with fixed clock.|
|5 · Management|ManagementController and Management|Inventory, maintenance, audit, scoped inbox, visibility-filtered activity.|Asset ownership, maintenance history, private note isolation, admin audit and notifications.|
|6 · Analytics and exports|AnalyticsController, Analytics, ReportController and reports package|Aggregate SQL, 14 analytics endpoints, four reports endpoints, 11 types and three formats.|Every chart route, all report previews, export size and date range rejection, PDFBox and POI parsing, CSV protection and three downloads.|
|7 · Delivery|ApiDocs, DemoSeed, tests, docs, Docker and CI|65 method/path pairs aligned with generated OpenAPI. Separate opt-in demo profile.|Seed repeat tested. Compose syntax checked. Docker engine unavailable.|

## Prior backend verification before switching schema management

|Run|Result|
|---|---|
|Original clean test|7 passed|
|Final Windows wrapper clean test|18 passed, zero failed, errored or skipped|
|Isolated MySQL script|18 passed in total. The seven ServiceDeskApplicationTests methods used MySQL 8.4 on 127.0.0.1 port 13317. DemoTests used H2 and the other ten methods are domain and exporter tests.|
|Final Windows wrapper clean verify|18 passed, zero failed, errored or skipped. Packaged target/service-desk-0.0.1-SNAPSHOT.jar.|

These are repeated runs of the same suite, not additive test counts. Local evidence is in ignored test.log, verify.log and mysql-test.log. The database script stops its temporary server and leaves isolated data files in .local. See [limitations](KNOWN_LIMITATIONS.md) for unverified behavior and operational boundaries. See [README](../README.md) for every API and [demo](PROJECT_DEMO_SCRIPT.md) for the Postman workflow.

## File inventory


### Modified since 3a2c6f3

- .gitignore
- README.md
- docs/INTERVIEW_PREPARATION.md
- docs/LEARNING_GUIDE.md
- docs/REQUEST_FLOW.md
- docs/postman/Desk.postman_collection.json
- docs/postman/Local.postman_environment.json
- pom.xml
- src/main/java/com/servicedesk/config/SecurityConfig.java
- src/main/java/com/servicedesk/controller/AuthController.java
- src/main/java/com/servicedesk/controller/DeskController.java
- src/main/java/com/servicedesk/dto/ticket/TicketData.java
- src/main/java/com/servicedesk/entity/Ticket.java
- src/main/java/com/servicedesk/entity/User.java
- src/main/java/com/servicedesk/enums/TicketStatus.java
- src/main/java/com/servicedesk/exception/GlobalExceptionHandler.java
- src/main/java/com/servicedesk/repository/TicketRepository.java
- src/main/java/com/servicedesk/security/Tokens.java
- src/main/java/com/servicedesk/service/Accounts.java
- src/main/java/com/servicedesk/service/TicketService.java
- src/main/resources/application.properties
- src/test/java/com/servicedesk/DomainTests.java
- src/test/java/com/servicedesk/ServiceDeskApplicationTests.java

### Added for the backend

- .dockerignore
- .env.example
- .github/workflows/backend.yml
- Dockerfile
- compose.yaml
- docs/ARCHITECTURE_DECISIONS.md
- docs/DATABASE_DESIGN.md
- docs/EXISTING_CODE_AUDIT.md
- docs/IMPLEMENTATION_PLAN.md
- docs/IMPLEMENTATION_PROGRESS.md
- docs/KNOWN_LIMITATIONS.md
- docs/PLACEMENT_REVISION_PLAN.md
- docs/PROJECT_DEMO_SCRIPT.md
- scripts/mysql-test.ps1
- src/main/java/com/servicedesk/analytics/Analytics.java
- src/main/java/com/servicedesk/config/ApiDocs.java
- src/main/java/com/servicedesk/config/DemoSeed.java
- src/main/java/com/servicedesk/config/Operations.java
- src/main/java/com/servicedesk/controller/AnalyticsController.java
- src/main/java/com/servicedesk/controller/ManagementController.java
- src/main/java/com/servicedesk/controller/ReportController.java
- src/main/java/com/servicedesk/enums/Category.java
- src/main/java/com/servicedesk/reports/CsvReportExporter.java
- src/main/java/com/servicedesk/reports/ExcelReportExporter.java
- src/main/java/com/servicedesk/reports/PdfReportExporter.java
- src/main/java/com/servicedesk/reports/ReportExporter.java
- src/main/java/com/servicedesk/reports/ReportService.java
- src/main/java/com/servicedesk/security/RequestContext.java
- src/main/java/com/servicedesk/service/Dispatch.java
- src/main/java/com/servicedesk/service/Journal.java
- src/main/java/com/servicedesk/service/Management.java
- src/main/java/com/servicedesk/service/Sessions.java
- src/main/java/com/servicedesk/service/Timeline.java
- src/test/java/com/servicedesk/DemoTests.java
- src/test/java/com/servicedesk/OperationsTests.java

## Hibernate local schema management

The original 18-test runs above are historical. The current backend uses Hibernate update for development and validate for production. No SQL migration files or migration framework dependency remain in the application. All 65 method/path pairs are preserved.

* Updated pom.xml, application.properties, User, Ticket and DemoSeed. Kept the prod profile validation setting. Added SchemaCompatibility and ReferenceData. See [the database inventory](DATABASE_DESIGN.md) for the 11 additional entity mappings, legacy enum safeguard, seven secondary indexes and reference rows.
* Updated DemoTests, ServiceDeskApplicationTests and scripts/mysql-test.ps1. Added SchemaStartupTests with an isolated populated first-release fixture, an HTTP server on a random loopback port, a second update startup and a production validation startup. The test checks all 18 foreign-key columns, seven named indexes, retained ticket contents and version, password hash, custom skill, disabled category and edited SLA target.
* Analytics and Timeline now use the same ten-minute warning interval. GET /api/analytics/overview exposes metrics.at_risk. The workflow test verifies a pending deadline, a late deadline and one warning and breach after repeated scans.
* Updated the README, database runbook, demo script, study and interview guides, implementation plan and limitations. No frontend work, live database updates or external deployment.
* Windows clean test and the native MySQL test script each passed 19 tests. In the native run, the seven MockMvc test methods used desk_isolated_test and the startup test used desk_upgrade_test on 127.0.0.1:13317. DemoTests used H2. Ten methods are isolated unit and file tests. Neither test database is the developer's service_desk database.
* Windows clean verify passed 19 tests, zero failures, errors or skipped tests. The packaged JAR contains no Flyway libraries or migration scripts.
