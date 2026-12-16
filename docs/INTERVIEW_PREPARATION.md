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

31. **How does logout work?** The client discards its copy. Other copies remain valid until expiry.

32. **Why disable CSRF?** Authentication relies on manually supplied bearer credentials.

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
