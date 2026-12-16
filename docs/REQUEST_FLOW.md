# Following one request through the JVM

## Before traffic

ServiceDeskApplication.main delegates to SpringApplication.run. The ApplicationContext scans com.servicedesk, registers configuration and constructs singleton controllers and services using their constructors. Auto-configuration supplies an embedded servlet container, Jackson mapper, validator, Hikari pool, EntityManagerFactory and transaction manager. Spring Data creates proxies implementing the two repository interfaces. Method security and transaction advisors wrap services. Bootstrap.initialize optionally supplies an ApplicationRunner. Its transaction validates account availability and promotes only the row created by AuthService.register.

## Shared route

1. The servlet container passes the request through filters. SecurityFilterChain selects public POSTs, protected paths or the deny rule. AuthLimit counts auth POSTs by remote address before controller execution.
2. DispatcherServlet asks HandlerMapping for the handler. HandlerAdapter resolves path and query arguments. For a body, a Jackson HTTP message converter builds the request record. @Valid triggers Jakarta Validation.
3. A controller calls an injected service proxy. When transaction advice applies, it binds a persistence context to this unit of work. Hibernate obtains a connection through HikariCP as needed and uses JDBC to issue parameterized SQL.
4. The service returns a DTO. Flush and commit happen before the proxy returns to the controller. The response converter writes JSON. Spring clears request authentication. The servlet session is disabled. Authentication families live in the sessions table.

## Registration

AuthController.register → AuthService.register. Strip the name, normalize email using Locale.ROOT and count password bytes. UserRepository.existsByEmail catches ordinary duplicates. BCrypt generates a random salt and hashes the password. new User selects EMPLOYEE. saveAndFlush triggers @PrePersist, inserts the row and obtains the generated ID. The unique index handles concurrent duplicate attempts. RegisterResponse omits the hash. MVC sends 201.

## Login

AuthController.login → Sessions.login → Accounts.authenticate → ProviderManager.authenticate. DaoAuthenticationProvider asks SecurityConfig.details for UserDetails by normalized email. The security username is the database ID. BCryptPasswordEncoder.matches checks the candidate against the stored hash. On success Tokens.issue builds signed claims and returns the token and lifetime. Sessions.login now creates an expiring database session and a rotating cookie.

## Bearer request

BearerTokenAuthenticationFilter extracts the Authorization header. JwtAuthenticationProvider delegates to the Nimbus decoder from Tokens.decoder. Signature, dates, issuer, audience and subject must pass. SecurityConfig's converter checks the session ID, user ID, active flag and expiry, then looks up the subject and creates a JwtAuthenticationToken with a ROLE_ authority. SecurityContextHolder makes it available to Accounts.current. URL authorization runs before MVC and @PreAuthorize checks run at the service boundary. GET /api/auth/me maps the current account to a safe profile.

## Creation and reading

DeskController.create → TicketService.create → Accounts.current → new Ticket → saveAndFlush → Ticket.data. The creator comes from authentication. Initial status is OPEN. DeskController.mine passes MINE to list, which restricts the SQL by creator before pagination. A direct GET calls get and Ticket.checkRead so guessing another ID cannot bypass collection restrictions.

## Assignment and start

DeskController.assign → TicketService.assign. The ADMIN guard precedes business logic. lockUser takes a write lock shared with the role-change workflow. find loads the ticket. assignEngineer checks role and OPEN, records the assignee and advances to ASSIGNED. flush issues an update conditional on version. DeskController.start → TicketService.start → Ticket.startWork compares the principal ID to the assignee and requires ASSIGNED. It advances to IN_PROGRESS.

## Resolution

DeskController.resolve validates the note. TicketService.resolve loads the entity, obtains the actor ID and invokes Ticket.resolve. requireAssignee checks ownership. transition requires IN_PROGRESS, updates the clock and changes status. The stripped note and resolvedAt are persisted together. Explicit flush makes the new version visible in TicketData. A stale update rolls back and returns 409. Fetch again before deciding whether retrying makes sense.

## Failure paths

* Unknown JSON keys fail conversion. Blank resolution fails validation. Neither reaches the workflow. GlobalExceptionHandler.handle maps the former to 400 and collects field errors for the latter.
* An invalid bearer token triggers AuthenticationEntryPoint before MVC. A denied URL triggers AccessDeniedHandler. Both call SecurityConfig.error using the same Failure shape as the advice.
* A denied service invocation or ownership check raises AccessDeniedException inside MVC and the advice returns 403. A missing Optional value becomes 404. An unchecked conflict rolls back its transaction. Inspect status and path without returning exception details to clients.


## Session exchange and logout

```mermaid
sequenceDiagram
    participant C as Client
    participant F as Security filters
    participant A as AuthController
    participant S as Sessions
    participant DB as MySQL
    C->>F: POST login
    F->>A: Validated JSON
    A->>S: login
    S->>DB: Lock user, DAO authentication, create session and digest
    S-->>A: Grant after commit
    A-->>C: JWT body and HttpOnly cookie
    C->>A: POST refresh with X-Desk and cookie
    A->>S: rotate
    S->>DB: Lock digest and active family
    alt Already consumed
        S->>DB: Revoke and record security event
        S-->>A: BadCredentialsException with revocation committed
        A-->>C: Advice returns 401
    else Fresh
        S->>DB: Consume old digest and insert replacement
        A-->>C: New access token and cookie
    end
    C->>F: POST logout with bearer
    F->>A: Jwt principal
    A->>S: logout using current ID and sid
    S->>DB: Revoke family or every family for this user
    A-->>C: 204 and expired cookie
```

RequestContext adds the response correlation header before Spring Security. The cookie alone never authenticates a ticket action. A refresh requires the exact non-simple header and the CORS allowlist controls browser preflight. Sessions.password verifies the current password under lock, updates the BCrypt hash and revokes all families. AuthController.revoke uses the authenticated ID in the SQL predicate so another user's UUID cannot revoke their session.

## Ticket creation, recommendation and concurrent assignment

```mermaid
sequenceDiagram
    participant MVC as DeskController
    participant S as TicketService proxy
    participant D as Dispatch
    participant R as Repositories and JDBC
    participant E as Timeline and Journal
    MVC->>S: create
    S->>R: Validate category and optional asset ownership
    S->>D: deadlines using policy and clock
    S->>R: saveAndFlush generates identity
    S->>E: Record creation and publish Notice
    MVC->>S: recommendations as ADMIN
    S->>D: recommend
    D->>R: Aggregate work and completion history
    D-->>MVC: Eligible candidates ordered by score and ID
    MVC->>S: assign
    S->>R: Lock target user and read ticket
    S->>D: Recheck available capacity
    S->>R: Flush update conditional on version
    S->>E: Record state and audit
    E->>R: BEFORE_COMMIT persists notices
    S-->>MVC: TicketData
```

With automatic dispatch enabled the creation transaction also tries ranked candidates, rechecking after locking. A second assignment to the same engineer waits. Once it resumes the capacity query includes the first commit. Different engineers competing for one OPEN ticket can both read it. Only one update can match its previous version. The other transaction rolls back, including activity and notices. A resolved ticket can be accepted or reopened by its creator, with a new eligibility check on reopening.

## SLA monitor and notifications

```mermaid
sequenceDiagram
    participant Scheduler
    participant T as Timeline
    participant DB as Database
    participant J as Journal
    Scheduler->>T: monitor through transactional proxy
    T->>DB: Lock outstanding tickets near a deadline
    T->>T: check response and resolution independently
    T->>DB: Check event key
    opt First occurrence
        T->>DB: Insert immutable activity
        T->>J: Publish notices for admins and assignee
        J->>DB: Transaction synchronization saves inbox rows
    end
    T->>DB: Commit
```

A failed insert prevents the transaction from committing. Management.notifications scopes the inbox by authenticated ID. Management.read binds the same owner when marking one or all read. No WebSocket connection is opened.

## Analytics and downloads

```mermaid
sequenceDiagram
    participant C as Admin
    participant API as AnalyticsController or ReportController
    participant S as ReportService
    participant Q as Analytics.Query
    participant DB as JDBC
    participant E as ReportExporter
    C->>API: GET analytics with filters
    API->>Q: overview or chart
    Q->>DB: Aggregate bound creation cohort
    Q-->>API: Ordered and zero-filled series
    C->>API: POST reports/download
    API->>S: Validated Request
    S->>Q: report using shared filters
    Q->>DB: Bounded projection
    S->>E: render Data with selected strategy
    E-->>S: File bytes
    S->>DB: Record success or failure in audit
    API-->>C: Attachment and MIME headers
```

Analytics.report and overview use a read-only repeatable-read transaction. The ticket cohort is filtered before grouping. The preview path rejects excessive result sets and returns at most 25 rows. Download chooses the injected exporter by format.

* PDFBox wraps row values into fixed-width lines, emits page headers and creates a JFreeChart distribution page for nonempty reports.
* POI writes the summary, detailed cells, dates and analysis through a sliding row window. Closing the workbook releases its temporary resources.
* Commons CSV normalizes potentially dangerous text cells before quoting and writing UTF-8 bytes. The response contains the file directly.

Service exceptions propagate to GlobalExceptionHandler while invalid bearer credentials terminate in the filter chain. Both paths include the correlation ID. RequestContext logs method and response status without request bodies.
