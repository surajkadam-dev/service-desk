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
|Accounts.login and Tokens.issue|A successful AuthenticationManager call provides the ID. Nimbus signs the issuer, subject, audience and time claims.|Asymmetric signing separates validation and issuance across services. Shared HS256 keys are simpler but every verifier can sign.|
|Tokens.decoder and SecurityConfig.securityFilterChain|Validate token, load role, create authorities and populate the request SecurityContext via Spring Resource Server. URL allowlists and service RBAC restrict access.|Embedding roles avoids a query but can preserve revoked privileges. Adding a second token filter can authenticate twice.|
|SecurityConfig.strictEnums and error|Jackson rejects numeric ordinals. Filter exceptions use the same response structure as MVC.|Default numeric mapping can interpret zero as ADMIN. MVC advice alone misses filter failures.|
|AuthLimit.allowed and doFilterInternal|A fixed minute window protects password operations. The map has a bounded key count.|Redis can coordinate replicas but adds availability concerns. Do not trust arbitrary forwarded IP headers.|
|Accounts.current, profile, me|Read the stable subject from SecurityContextHolder and map safe fields. The caller supplies no user ID.|A custom principal could save a lookup but storing a managed entity beyond its transaction is risky.|
|DeskController.users, engineers, role and Accounts.list, change|Filter engineers in the repository. Lock administrators in ID order, then the target, before checking last-admin and active work rules.|An unlocked count is simpler but two simultaneous demotions could remove all admins.|
|Listing.Options.pageable and Listing.of|Bound page size, allowlist sort properties and break ties by ID. Generic items plus total avoid exposing Page internals.|Cursor pagination scales to deep lists but requires stable cursors. Offset pages can shift after inserts.|
|DeskController.create, TicketService.create and Ticket.data|Construct OPEN with the current creator. Map association IDs inside the transaction.|Returning entities exposes persistence details and can traverse relationships recursively.|
|DeskController.all, mine, assigned and TicketService.list|A method-security expression restricts Scope. TicketRepository.search combines optional filters and owner IDs in parameterized JPQL.|Separate queries are easier to tune but duplicate conditions. Never accept an owner override from the client.|
|DeskController.get, TicketService.find, get and Ticket.checkRead|Load by ID and check creator, assigned engineer or administrator before mapping.|A scoped lookup can hide existence with 404. Here 403 reveals that a row exists.|
|DeskController.assign and TicketService.assign|UserRepository.lockUser serializes assignment with role changes. Ticket.assignEngineer checks the target role and OPEN state.|A plain lookup allows an intervening demotion. Excessive pessimistic locking can increase wait times.|
|DeskController.start, resolve and matching service methods|Ticket.startWork and resolve call requireAssignee, then transition verifies the previous state. Resolution updates note and time together.|A generic status PATCH makes invalid skips easy. Reassignment would need a separate explicit rule.|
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