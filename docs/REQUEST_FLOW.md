# Following one request through the JVM

## Before traffic

ServiceDeskApplication.main delegates to SpringApplication.run. The ApplicationContext scans com.servicedesk, registers configuration and constructs singleton controllers and services using their constructors. Auto-configuration supplies an embedded servlet container, Jackson mapper, validator, Hikari pool, EntityManagerFactory and transaction manager. Spring Data creates proxies implementing the two repository interfaces. Method security and transaction advisors wrap services. Bootstrap.initialize optionally supplies an ApplicationRunner. Its transaction validates account availability and promotes only the row created by AuthService.register.

## Shared route

1. The servlet container passes the request through filters. SecurityFilterChain selects public POSTs, protected paths or the deny rule. AuthLimit counts auth POSTs by remote address before controller execution.
2. DispatcherServlet asks HandlerMapping for the handler. HandlerAdapter resolves path and query arguments. For a body, a Jackson HTTP message converter builds the request record. @Valid triggers Jakarta Validation.
3. A controller calls an injected service proxy. When transaction advice applies, it binds a persistence context to this unit of work. Hibernate obtains a connection through HikariCP as needed and uses JDBC to issue parameterized SQL.
4. The service returns a DTO. Flush and commit happen before the proxy returns to the controller. The response converter writes JSON. Spring clears request authentication. No session is needed.

## Registration

AuthController.register → AuthService.register. Strip the name, normalize email using Locale.ROOT and count password bytes. UserRepository.existsByEmail catches ordinary duplicates. BCrypt generates a random salt and hashes the password. new User selects EMPLOYEE. saveAndFlush triggers @PrePersist, inserts the row and obtains the generated ID. The unique index handles concurrent duplicate attempts. RegisterResponse omits the hash. MVC sends 201.

## Login

AuthController.login → Accounts.login → ProviderManager.authenticate. DaoAuthenticationProvider asks SecurityConfig.details for UserDetails by normalized email. The security username is the database ID. BCryptPasswordEncoder.matches checks the candidate against the stored hash. On success Tokens.issue builds signed claims and returns the token and lifetime. This password exchange does not establish a session.

## Bearer request

BearerTokenAuthenticationFilter extracts the Authorization header. JwtAuthenticationProvider delegates to the Nimbus decoder from Tokens.decoder. Signature, dates, issuer, audience and subject must pass. SecurityConfig's converter looks up the subject and creates a JwtAuthenticationToken with a ROLE_ authority. SecurityContextHolder makes it available to Accounts.current. URL authorization runs before MVC and @PreAuthorize checks run at the service boundary. GET /api/auth/me maps the current account to a safe profile.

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

