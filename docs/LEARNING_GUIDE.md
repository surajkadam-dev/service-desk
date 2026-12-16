# Learn the service desk by tracing decisions

Start with a breakpoint in AuthController.register, then AuthService.register and User.onCreate. Step over the repository call. Compare the generated ID and timestamps before and after. Repeat with a duplicate email. Next trace TicketService.resolve and watch the version change at flush. Use the [request walkthrough](REQUEST_FLOW.md) for the framework calls between breakpoints.

## From Express to Spring

An Express router and middleware chain correspond loosely to MVC mappings and servlet filters. Instead of importing a singleton database module, declare a constructor dependency. Spring's IoC container (ApplicationContext) supplies a bean. Java request processing can involve simultaneous threads using one singleton. Keep request data in local variables. A Node event loop also interleaves requests across awaits, so shared mutable identity is hazardous in both designs.

ServiceDeskApplication.main starts component scanning and conditional auto-configuration. Classpath libraries and properties determine which defaults apply. The container registers definitions, invokes constructors, injects dependencies, runs initialization callbacks, wraps eligible beans with proxies and eventually closes resources such as HikariCP. Annotations are metadata. Frameworks use reflection and generated code to discover methods and fields. Moving a controller outside the scan root can silently remove its routes.

DispatcherServlet coordinates MVC. HandlerMapping selects the endpoint and HandlerAdapter resolves arguments. Jackson HTTP message converters transform JSON. Jakarta Validation checks @Valid records. This separates malformed input from business conflicts. A custom servlet could parse JSON manually but would duplicate binding and error logic.

## Core Java in the source

* OOP couples state with behavior in User and Ticket. Encapsulation limits changes to named operations. Private fields protect invariants, protected constructors support JPA and public methods form the callable API. Package access limits Accounts.current to service code.
* Abstraction lets AuthService depend on PasswordEncoder. BCryptPasswordEncoder supplies polymorphic behavior. UserRepository and TicketRepository inherit operations through interface inheritance from JpaRepository. AuthLimit uses class inheritance and overrides doFilterInternal. Composition keeps domain classes independent of servlet behavior.
* Static methods such as Listing.of belong to a class. A final dependency cannot be reassigned. It may still reference mutable state. String and Instant are immutable objects. strip and toLowerCase return values that must be captured. LocalDateTime represents a wall clock without an offset, so existing profile dates need a known server zone for cross-region use.
* Records generate constructors, accessors and equality. They are shallowly immutable. Never assume a List inside a record is frozen. Avoid logging request or token records. Enums make roles, priorities and statuses finite. @Enumerated(STRING) avoids accidental database changes if the declaration order changes.
* Collections serve distinct jobs. A List preserves page order. A TreeMap orders field error keys. A HashMap counts addresses. Synchronization makes checking the time window and incrementing a single critical section. Generics such as Page<Ticket> provide compile-time type checking. Optional.orElseThrow converts absence to a controlled failure.
* The lambda in SecurityConfig.details implements a single-method interface. Ticket::data is a method reference passed to Page.map, which retains pagination metadata. A Stream pipeline like items.stream().map(Ticket::data).toList() transforms items but loses page totals. Avoid streaming every row into Java merely to filter by ownership.
* Checked IOException appears in servlet output signatures. Unchecked DuplicateEmailException extends RuntimeException. Spring rolls back unchecked failures by default. Catching a persistence exception and returning success inside a transaction can leave it rollback-only.

## Reading the implementation

Each row pairs a code path with a design decision and a failure to investigate.

|Class and methods|Use and mechanism|Alternative and common mistake|
|---|---|---|
|AuthController.register, login, me|Bind RegisterRequest or Login and delegate. Registration selects 201. Profile uses authenticated identity.|Manual JSON gives control but risks accepting role or serializing credentials.|
|AuthService.register and User constructor|Normalize email, check bytes and duplicates, hash, insert and construct RegisterResponse. New accounts begin as employees.|A database-only check saves one query but still needs duplicate handling. A preliminary lookup alone races.|
|User.onCreate, onUpdate, changeRole|JPA callbacks stamp local times. The role method rejects null. Authorization belongs in Accounts.change.|Database triggers cover outside writes but complicate portable tests. Calling changeRole from an unguarded endpoint would bypass policy.|
|Bootstrap.initialize|An optional ApplicationRunner validates configuration and uses TransactionTemplate for creation and promotion in one commit.|An offline provisioning tool reduces runtime secrets but adds an operational step. Never promote an account just because its email matches.|
|SecurityConfig.passwordEncoder, details, manager|The provider obtains UserDetails and granted authorities, compares BCrypt hashes and returns an Authentication object. A random salt makes repeated encodings different.|A custom password check must also handle missing users and timing. Comparing encoded strings directly fails.|
|Sessions.login, Accounts.authenticate and Tokens.issue|A successful AuthenticationManager call provides the ID. Nimbus signs the issuer, subject, audience and time claims.|Asymmetric signing separates validation and issuance across services. Shared HS256 keys are simpler but every verifier can sign.|
|Tokens.decoder and SecurityConfig.securityFilterChain|Validate token, load role, create authorities and populate the request SecurityContext via Spring Resource Server. URL allowlists and service RBAC restrict access.|Embedding roles avoids a query but can preserve revoked privileges. Adding a second token filter can authenticate twice.|
|SecurityConfig.strictEnums and error|Jackson rejects numeric ordinals. Filter exceptions use the same response structure as MVC.|Default numeric mapping can interpret zero as ADMIN. MVC advice alone misses filter failures.|
|AuthLimit.allowed and doFilterInternal|A fixed minute window protects password operations. The map has a bounded key count.|Redis can coordinate replicas but adds availability concerns. Do not trust arbitrary forwarded IP headers.|
|Accounts.current, profile, me|Read the stable subject from SecurityContextHolder and map safe fields. The caller supplies no user ID.|A custom principal could save a lookup but storing a managed entity beyond its transaction is risky.|
|DeskController.users, engineers, role and Accounts.list, change|Filter engineers in the repository. Lock administrators in ID order, then the target, before checking last-admin and active work rules.|An unlocked count is simpler but two simultaneous demotions could remove all admins.|
|Listing.Options.pageable and Listing.of|Bound page size, allowlist sort properties and break ties by ID. Generic items plus total avoid exposing Page internals.|Cursor pagination scales to deep lists but requires stable cursors. Offset pages can shift after inserts.|
|DeskController.create, TicketService.create and Ticket.data|Construct OPEN with the current creator. Map association IDs inside the transaction.|Returning entities exposes persistence details and can traverse relationships recursively.|
|DeskController.all, mine, assigned and TicketService.list|A method-security expression restricts Scope. TicketRepository.search combines optional filters and owner IDs in a JPA Specification.|Separate queries are easier to tune but duplicate conditions. Never accept an owner override from the client.|
|DeskController.get, TicketService.find, get and Ticket.checkRead|Load by ID and check creator, assigned engineer or administrator before mapping.|A scoped lookup can hide existence with 404. Here 403 reveals that a row exists.|
|DeskController.assign and TicketService.assign|UserRepository.lockUser serializes assignment with role changes. Ticket.assignEngineer checks the target role and OPEN state.|A plain lookup allows an intervening demotion. Excessive pessimistic locking can increase wait times.|
|DeskController.start, resolve and matching service methods|Ticket.startWork and resolve call requireAssignee, then transition verifies the previous state. Resolution updates note and time together.|A generic status PATCH makes invalid skips easy. Ticket.reassign has separate eligibility rules.|
|DeskController.stats and TicketService.stats|Four countByStatus calls compute dashboard totals without loading entities.|A grouped query saves round trips but must fill missing groups with zeros.|
|GlobalExceptionHandler.handle and failure|Map exceptions to status and safe fields. SecurityConfig.error writes matching JSON outside MVC.|Specific domain exceptions would distinguish unexpected IllegalStateException bugs from expected conflicts. Broad mapping can mask defects.|

## Persistence lab

MongoDB often embeds documents. MySQL stores one user row referenced by two foreign keys on tickets. This avoids duplicating account data but requires joins for display names. Spring Data repository proxies derive queries from method names or use explicit JPQL. Hibernate translates to SQL and binds parameters through JDBC prepared statements. HikariCP loans a connection and reuses it after transaction completion. Raw JDBC gives SQL control at the cost of mapping and resource handling.

A new Ticket is transient. Saving attaches it to the persistence context. Managed objects participate in dirty checking. Flush synchronizes changes, commit finalizes the transaction, and closing the context detaches the objects. Removing a managed object schedules deletion, which the workflow never exposes. Lazy references avoid unnecessary user loads. Accessing each name separately could cause N+1 queries. Use projections for a future joined report.

Spring AOP intercepts calls entering a service through its proxy. A self-call typically bypasses new advice. @Transactional therefore belongs on externally invoked operations. Optimistic locking adds the old version to the update predicate. A zero-row update means someone else won. This protects overlapping transactions. A client that holds an old screen does not submit its version here. Add If-Match for client-side preconditions if needed.

## Practice scenarios

**A second engineer knows the ID. Can they resolve it?** No. The method guard checks role and requireAssignee checks the authenticated ID. Remove either in a disposable branch and observe which security test fails.

**Why does a user see a new role without logging in?** The token identifies a row and the converter reconstructs authorities each time. Consider what that implies for stolen tokens.

**Why does the service flush before returning a DTO?** The version increments during flush. Reading it earlier can return yesterday's state even when the transaction later commits successfully.

Continue with [interview practice](INTERVIEW_PREPARATION.md).
## Backend 2.0 laboratory

Follow these exercises with a debugger on an isolated test database. The earlier sections explain language fundamentals. Here the same concepts must hold when several requests execute at once.

### Security state and atomic rotation

The OAuth2 Resource Server verifies access tokens. The application issues them locally. There is no external authorization server. A signed JWT includes a subject and session identifier. It proves the issuer signed those claims. A row lookup checks whether the grant still exists. Compare this to an Express JWT middleware followed by a sessions query. A servlet request still uses a temporary SecurityContext even though a database family persists across requests.

Open Sessions.issue and rotate. SecureRandom produces 32 bytes and URL-safe Base64 transports them. A digest is a one-way lookup key. Password hashing intentionally costs time because people choose guessable passwords. A uniformly random token does not need BCrypt. Inspect the digest field only. Never watch or print real credentials.

**Interview exercise.** Why can a replay rejection change the database? Spring typically marks a transaction for rollback when a runtime exception escapes. Sessions excludes BadCredentialsException from this policy so a replay revocation commits. Removing this exclusion would make replay look rejected while keeping the family usable. An alternative is a separate transaction for revocation with careful locking. A single-family transaction is easier to reason about.

### Collections and dispatch

Set a breakpoint in Dispatch.rank. Candidate is a record, so two instances compare by values. The list is filtered before scoring. A stream evaluates each matching candidate through map. The skill test uses anyMatch, which short-circuits after a match. Comparator.comparingLong extracts a primitive score. reversed applies to score and thenComparingLong adds ascending IDs. Reversing the entire composed comparator would also reverse the ID tie-breaker. The resulting list is unmodifiable.

Work a VPN example by hand. Two years of experience, VPN skill, VPN specialty and five free slots out of five produce 40 + 15 + 25 + 2 = 82. Five measured jobs with four timely outcomes add eight points. For CRITICAL the experience component doubles. A generalist can still be assigned. The application makes a ranking decision with rules. Training data and model inference are absent.

**Interview exercise.** Why avoid parallelStream? Database access must stay inside the transaction on its bound thread. Ranking already receives an aggregated list, so parallel execution would add coordination overhead without demonstrated benefit. SQL ranking would reduce transport for very large directories but makes the scoring rules harder to unit test.

### Multithreading, isolation and persistence

Every HTTP worker can use the same singleton service concurrently. Thread safety comes from local values and database rules. Java synchronized protects AuthLimit inside one process. It cannot enforce capacity across servers. In the integration test a CyclicBarrier aligns two ExecutorService tasks. Future.get returns each status or propagates the worker failure. The test requires one success and one conflict.

Trace assign and reassign. lockUser uses PESSIMISTIC_WRITE. The lock lives until commit or rollback. Counting without the shared lock lets two tickets observe the same empty slot. Ticket.version separately protects simultaneous edits to one ticket. This is analogous to a MongoDB update whose predicate includes a revision number. A failed match requires reloading state.

At READ_COMMITTED, a later query can observe another committed transaction. At REPEATABLE_READ, a prior consistent read can establish a snapshot that outlives a lock wait. The reopen and automatic assignment paths deliberately use READ_COMMITTED. SERIALIZABLE can reduce concurrency and require retries. Deadlocks remain possible, so clients should refresh before retrying an operation with side effects.

**Interview exercise.** Why can a managed object appear stale after a JDBC update? JDBC bypasses the persistence context. Reload it or clear the context before relying on the same managed instance. In Management.account the command returns no entity and the next request reloads it.

### Events, scheduling and clocks

Journal.notify publishes a Notice through ApplicationEventPublisher. The transaction-aware persist listener runs BEFORE_COMMIT. If a notification must be saved with the ticket, this ensures both succeed together. A plain async callback could run before commit and notify about a failed operation. AFTER_COMMIT suits external delivery only with retry and durability design. Compare Node EventEmitter, whose callbacks alone provide no transaction guarantee.

Timeline.monitor is invoked by a Spring scheduler through a transaction proxy. It reads Clock.instant, locks due work and computes severity. Duration stores elapsed seconds and nanoseconds. Instant represents a point on the UTC timeline. LocalDate is the right granularity for maintenance and warranty. Use Clock.fixed to exercise overdue cases without timing your test around real delays. A unique key backs the duplicate check. A memory-only set would disappear on restart.

**Interview exercise.** Could the UI receive updates over WebSocket? A future STOMP implementation could authenticate CONNECT and verify each subscription against the principal. A client-provided user ID is insufficient. Polling the persistent inbox is the implemented path and also supports reconnect recovery.

### Money, queries and analytics

Use BigDecimal for cost. It represents a decimal unscaled integer and scale. Construct from a decimal string in Java. The decimal value 0.1 is not exactly representable as a binary double. Use compareTo for monetary equivalence when 1.0 and 1.00 must compare as equal. Specify RoundingMode before nonterminating divisions. DECIMAL(14,2) and @Digits keep storage and input aligned. Converting to a spreadsheet number is a presentation step.

Analytics.Query builds a trusted SQL skeleton and binds filter values using NamedParameterJdbcTemplate. JDBC sends parameters separately. GROUP BY reduces ticket records to counts. A TreeMap orders LocalDate buckets. Fill empty periods before merging database results. A missing point otherwise makes a quiet week vanish from the chart. Compare MongoDB aggregation pipelines that use match before group. Compare the same creation cohort, time zone and denominator when reconciling an export.

**Interview exercise.** Which index helps an engineer queue? The assigned user and status index helps a filtered workload. Inspect EXPLAIN on representative data before adding more indexes. Each new index increases write cost. A leading wildcard title search may still scan many rows.

### Report strategies and Java I/O

ReportExporter is the interface. Spring injects a List of implementations. ReportService selects a format at runtime and calls render polymorphically. A switch inside a single large renderer would couple spreadsheet cell styles to PDF layout and CSV quoting. The strategy approach adds classes and makes isolated format tests simpler.

Follow PdfReportExporter from text lines to PDPageContentStream and JFreeChart. Each content stream must close before saving the document. ExcelReportExporter uses SXSSFWorkbook with a rolling window and temporary files. Avoid revisiting evicted rows. CSVPrinter handles delimiters and quoting. Formula protection runs before quoting. A ByteArrayOutputStream gathers the final binary. The service limits result size because the final bytes still consume heap. A servlet StreamingResponseBody could reduce memory, but an exception after headers are sent cannot cleanly become a JSON error.

**Interview exercise.** How do you know a file works? Parse the PDF and extract its title. Reopen XLSX and read a cell as text. Verify formula-like strings stay inert in CSV. A 200 status alone cannot establish file validity.

### Hibernate schema management and operational safety

Hibernate reads entity metadata and inspects the database when creating the EntityManagerFactory. Local update lets Hibernate add missing structures. This resembles ORM schema sync at Node startup. It cannot infer that a property was renamed or what an old ticket response deadline should have been. Production validate checks a pre-provisioned schema without asking Hibernate to change it.

Compare Ticket with TicketActivity. Ticket changes through domain methods and Hibernate dirty checking. TicketActivity is an immutable mapping describing the activity table, foreign keys and timeline index. Timeline writes its rows using transactional JDBC. A database default such as CURRENT_TIMESTAMP(6) also applies to direct SQL inserts, whereas Java field initializers only run when constructing objects.

ReferenceData is an ordered ApplicationRunner. It fills missing keys locally and keeps customized settings. The catalogue has a composite identity, so a category and skill may share a code. Production checks mandatory defaults without inserting them. SchemaCompatibility handles the original narrow MySQL status enum before Hibernate update. See SchemaStartupTests for a populated upgrade rehearsal.

**Interview exercise.** How would you add a required column to live data? Introduce it as nullable or with a safe default, deploy compatible code, verify a bounded backfill and only then enforce the stricter constraint. Rehearse rollback from a restored copy.
