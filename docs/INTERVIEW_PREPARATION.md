# Service desk interview practice

1. **Why use a modular monolith?** A single deployable unit keeps assignment and role invariants inside one database transaction.

2. **What is encapsulation here?** Ticket hides status and exposes legal actions.

3. **Why does User have a protected constructor?** Hibernate needs a no-argument construction path for hydration.

4. **Why choose records for DTOs?** They express data with generated accessors and value equality.

5. **Is a record deeply immutable?** No. A referenced list can still be mutable.

6. **Why override Login.toString?** The generated representation would include the password.

7. **Why use enums?** The compiler constrains workflow vocabulary.

8. **What if enum constants are reordered?** STRING persistence preserves names. Renaming requires a data migration.

9. **Why Locale.ROOT?** Lowercasing identifiers should be independent of host language.

10. **Why measure UTF-8 bytes?** A single character can occupy multiple bytes of BCrypt input.

11. **Why is Optional useful?** The caller must handle an absent user explicitly.

12. **Where does polymorphism help?** AuthService accepts any compatible PasswordEncoder implementation.

13. **Where do generics help?** Listing<T> keeps the item type consistent across page responses.

14. **What does Ticket::data do?** It supplies a mapping function from each entity to its DTO.

15. **What is a checked exception here?** IOException from servlet output must be caught or declared.

16. **Why use an unchecked workflow exception?** Spring rolls back on runtime failures by default.

17. **What does inversion of control mean?** The container constructs and wires the application graph.

18. **Why constructor injection?** Required dependencies are visible and easy to substitute in tests.

19. **What if a service stores the current user in a field?** Concurrent requests can leak another caller’s identity.

20. **What activates component scanning?** The application annotation includes scanning from the main package.

21. **Who chooses a controller?** DispatcherServlet consults HandlerMapping.

22. **What decodes JSON?** A message converter using Jackson builds a request record.

23. **When does validation happen?** MVC validates the bound body before invoking the controller.

24. **Why have two error paths?** Security filters can terminate a request before MVC advice runs.

25. **Why use a DAO provider?** It handles user lookup and password verification through established interfaces.

26. **How is the JWT subject chosen?** The authenticated UserDetails username contains the stable row ID.

27. **Does signing encrypt claims?** No. Anyone holding the token can decode its payload.

28. **Why validate audience?** It rejects a token intended for another service using the same issuer.

29. **What if an engineer loses the role?** The next request reloads authorities from users.

30. **What risk follows a promotion?** A previously stolen valid token gains the newly granted privileges too.

31. **How does logout work?** Sessions.logout revokes the family and clears its cookie. The resource server checks revocation on the next protected call.

32. **Why disable CSRF?** Most calls require explicit bearer credentials. The cookie refresh endpoint uses a mandatory custom header, restricted origins and SameSite.

33. **What if authentication moves to cookies?** Reassess CSRF protection before using automatically attached credentials.

34. **When does 401 differ from 403?** 401 requires valid authentication. 403 denies an authenticated caller.

35. **Can an employee send role ADMIN?** Unknown fields are rejected and the User constructor selects EMPLOYEE.

36. **What prevents registration races?** The unique email constraint is the final arbiter.

37. **Can bootstrap take over an employee account?** No. An existing non-admin email triggers failure.

38. **Can two admins demote each other concurrently?** Role changes lock ordered admin rows and recheck the remaining count.

39. **Why lock the engineer during assignment?** A concurrent demotion must observe the assignment or finish first.

40. **Why retain an assignee on resolved tickets?** The relationship preserves accountability after resolution.

41. **How is IDOR prevented?** Single reads check identity and writes require the assignee where applicable.

42. **Why restrict the SQL before pagination?** Filtering later can expose counts and produce incomplete pages.

43. **Why whitelist sort keys?** It confines queries to supported fields and avoids unintended joins.

44. **Where is the persistence context?** The transaction binds an EntityManager that tracks managed objects.

45. **What is dirty checking?** Hibernate detects changed managed state at flush.

46. **Why flush before mapping?** The DTO should carry the updated version and stale writes should fail immediately.

47. **Does flush commit?** No. The transaction can still roll back.

48. **What if two admins assign different engineers?** A stale version fails or the later reader sees an already assigned ticket.

49. **How do lazy associations avoid extra reads here?** Mapping needs foreign key IDs, which Hibernate proxies normally know.

50. **What changes if the UI needs engineer names?** Use a projection or a fetch join and measure SQL counts.

51. **Why avoid cascade remove?** Deleting a ticket must never delete shared user accounts.

52. **Why disable open-in-view?** Services finish database work before response rendering.

53. **Where is JDBC used?** Hibernate uses the driver and pooled connections to execute SQL.

54. **Why test with H2?** It gives repeatable isolated tests. Verify database-specific behavior on MySQL separately.

55. **Why MockMvc over direct method calls?** It covers conversion, filters, routing and exception mapping.

56. **Why Mockito as well?** Mocks isolate domain and service decisions without starting Spring.

57. **How does throttling behave across replicas?** Each process counts independently, so total capacity rises with replicas.

58. **What would you improve first for deployment?** Add controlled migrations, TLS, audit events and production database tests.

## Backend 2.0 scenarios

59. **How does rotation work?** Sessions.rotate locks the digest row and family, marks the digest consumed, issues a fresh random secret and stores its digest in the same transaction.

60. **Why store SHA-256 for refresh tokens but BCrypt for passwords?** Random 256-bit tokens resist guessing. Human passwords need an expensive salted verifier to slow guessing.

61. **Why keep used digests?** A previously valid secret can be linked to its family on replay. Deleting the digest would lose this signal.

62. **Why noRollbackFor on bad credentials?** The replay branch revokes the family before throwing. Default rollback would undo that revocation. Keep this exception policy narrow.

63. **What if two tabs refresh simultaneously?** One succeeds and a replay can invalidate both. Serialize and share the refresh operation across tabs.

64. **What does HttpOnly protect?** It blocks script reads of the cookie. A compromised same-origin script can still cause requests.

65. **How is refresh protected against CSRF?** The refresh endpoint requires a non-simple X-Desk header, exact CORS rules and a strict same-site cookie. Bearer-only calls require explicit credentials.

66. **Why use subject and sid together?** The stable user ID identifies the principal. The session ID lets one device be revoked without ending all sessions.

67. **Why check authorization twice?** A role grants permission to attempt an action. The domain object still has to verify that this actor owns this particular resource.

68. **How do you prevent a last-admin race?** Lock the admin set before counting active administrators and changing the target. Recheck invariants in the same transaction.

69. **Why have a catalogue for category codes?** Administrators can add or disable labels while older tickets preserve their original strings.

70. **How does recommendation work?** Aggregate workload, remove inactive, full and unavailable candidates, weight skill, specialty, free fraction, experience and sufficient delivery history, then order by score and ID.

71. **What is the cost of ranking?** Given n profiles with bounded skill strings, filtering and scoring are linear. Sorting eligible candidates costs O(n log n) in the worst case.

72. **Why not use a priority queue?** For only the top k choices a bounded heap costs O(n log k). The API returns all eligible candidates, making a sorted list simpler.

73. **Why use a tie-breaker?** SQL iteration order is unspecified. Ascending engineer ID makes equal scores reproducible across runs.

74. **Why use a row lock for capacity?** Two different ticket versions cannot protect one shared capacity limit. Both transactions must serialize against the same user row before counting.

75. **Why use READ_COMMITTED for reopening?** The ticket may be read before the engineer lock. A fresh committed view after acquiring the lock helps avoid a stale capacity snapshot.

76. **Can optimistic locking detect all stale screens?** No. It detects overlapping managed updates. A client version or If-Match would additionally guard edits submitted from an old screen.

77. **Why record a hold reason separately?** The latest reason is convenient for reads. The chronological activity preserves previous decisions.

78. **What does first response mean?** The first start of work in a cycle. Assignment alone records routing, not actual work.

79. **What does reopening reset?** It clears current resolution, response and completion, recalculates deadlines and rechecks engineer eligibility.

80. **How are duplicate escalations prevented?** The monitor locks candidate tickets and checks a unique key derived from ticket, deadline type, timestamp and severity. A duplicate database write cannot commit.

81. **What if the scheduler is offline?** It catches overdue active work on the next scan. A ticket completed meanwhile can appear as late in analytics without a scan event.

82. **Why use Clock?** A fixed instant makes deadline-boundary tests deterministic and removes the need to sleep until a breach.

83. **What happens if a notification insert fails?** The BEFORE_COMMIT listener runs in the same transaction. Failure can roll back the business operation, keeping the inbox consistent.

84. **When would an outbox help?** A transaction can insert an outbox row and a separate worker can retry external delivery without publishing a rolled-back change.

85. **How would WebSocket authorization work?** Authenticate the handshake or CONNECT, bind a principal and restrict subscriptions to its user destination. The current API uses polling.

86. **How do you avoid duplicate monetary rounding?** Use BigDecimal and DECIMAL columns with explicit scale. Reject excessive fractional digits before persistence.

87. **What is the difference between an asset transfer and a return?** Transfer changes the owner while keeping ASSIGNED. Return clears the owner and makes the device AVAILABLE.

88. **Why distinguish audit from activity?** Activity supports collaboration under ticket permissions. Audit tracks security and administrative decisions under stricter access.

89. **Why use correlation IDs?** The client can give support an opaque request identifier. Logs and audit rows can be joined without exposing tokens.

90. **How do specifications help?** They build predicates only for supplied filters and combine them with mandatory ownership conditions before paging.

91. **What is a composite index?** An ordered key over several columns. The assigned_to_id and status prefix helps lookup of an engineer's active workload.

92. **Why avoid functions on indexed dates in WHERE?** A half-open raw timestamp interval allows range scans. Apply grouping functions after filtering.

93. **Why use a half-open interval?** An exclusive next midnight includes all fractional seconds of the last requested day without double counting adjacent periods.

94. **How do you handle an empty denominator?** Return zero and expose the measured count so consumers can distinguish no observations from poor compliance.

95. **Why can SLA breaches and compliance disagree?** Breaches include currently overdue open tickets. Compliance measures completed tickets with deadlines.

96. **How do reports stay consistent with charts?** Both use Analytics.Query and its bound cohort predicates. Compare the same time range, dimensions and snapshot before expecting matching totals.

97. **How does exporter Strategy work?** Spring injects implementations of ReportExporter. ReportService selects by format and invokes render through the interface.

98. **How do you write a large workbook?** SXSSFWorkbook keeps a sliding row window and uses temporary files. Close it even on errors. The current service also caps results before rendering.

99. **Why use try-with-resources?** The compiler arranges close calls on exit and preserves suppressed errors, including when rendering fails.

100. **Why does CSV quoting alone fail to protect users?** A spreadsheet may still interpret the decoded cell as a formula. Prefix risky string cells and use text cells in XLSX.

101. **How do you test a report beyond its MIME type?** Open the bytes with PDFBox or POI and assert extracted text, sheet names, cell types and representative data.

102. **How do Hibernate update and validate differ?** Update compares mappings with JDBC metadata and issues DDL. Validate checks compatibility and fails on mismatches. Neither can infer correct business backfills or guarantee all indexes exist.

103. **What is the risk of MySQL DDL rollback assumptions?** DDL can commit implicitly. A failed migration can leave partial changes and requires inspection before retry.

104. **Why use multi-stage Docker builds?** Compile with the JDK, then ship the JRE and artifact with runtime dependencies and a non-root user.

105. **What does a named volume preserve?** MySQL data survives container replacement. A volume alone is not a tested backup.

106. **Why run both H2 and MySQL in CI?** H2 gives fast isolated feedback. Real MySQL exercises dialect behavior, collation and row locks.

107. **How would you review a change before committing?** Read git status, inspect tracked diffs and untracked files, run verification, and stage only intended paths.

108. **What is a pull request check?** An automated result attached to a proposed change. Repository rules may require it before merge.

109. **How would you deploy to a cloud provider?** Place the app behind TLS ingress, keep the database private, inject managed secrets and validate readiness before switching traffic.

110. **How would you scale to multiple instances?** Share signing keys and database state, coordinate throttling and scheduled work, cap pool sizes and move heavy reports to bounded workers.
